package com.itsvks.saaya.service.terminal

import android.util.Log
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class SessionStatus {
    Disconnected,
    Connecting,
    // No longer emitted by the engine (that was SSH/Mosh auto-retry machinery), but kept in the
    // enum so UI code that pattern-matches on all SessionStatus values doesn't need touching.
    Reconnecting,
    Connected,
    Error,
}

data class SessionState(
    val status: SessionStatus = SessionStatus.Disconnected,
    val sessionKey: String? = null,
    val snapshot: TerminalSnapshot? = null,
    val title: String? = null,
    val pwd: String? = null,
    val bellCount: Int = 0,
    val nativeVersion: String? = null,
    val reconnectAttempt: Int = 0,
    val error: String? = null,
    val handle: Long = 0,
)

/**
 * Drives a single local proot terminal session: spawns/reads the local shell process, feeds
 * its output through the native Ghostty terminal emulator, and exposes snapshots + status as a
 * StateFlow. Everything SSH/Mosh/multiplexer-specific (remote connect, host-key verification,
 * SFTP, tmux/zellij session resolution) has been removed -- this app now only ever runs a local
 * shell inside the proot sandbox.
 */
class TerminalSessionEngine(
    private val publishClipboardText: (String) -> Unit,
    private val scope: CoroutineScope,
    private val localShellService: NativeLocalShellService,
) {
    private val dispatcher: ExecutorCoroutineDispatcher =
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "terminal-session").apply { isDaemon = true }
        }.asCoroutineDispatcher()
    @Volatile private var disposed = false

    private val bridge = GhosttyBridge()

    private var handle: Long = 0L
    private var readJob: Job? = null
    private var cols = 80
    private var rows = 24
    private var screenWidth = 0
    private var screenHeight = 0
    private var cellWidth = 1
    private var cellHeight = 1
    private var lastSnapshotAtMs = 0L
    private var snapshotScheduled = false
    private val snapshotIntervalMs = 16L
    private var title: String? = null
    private var pwd: String? = null
    private var images: List<ImagePlacement> = emptyList()
    private var pendingColorScheme: Int? = null
    private var pendingDefaultColors: DefaultColors? = null
    private var currentSessionKey: String? = null
    private var disconnectRequested = false

    private val nativeVersion =
        if (bridge.isLoaded()) {
            runCatching { bridge.nativeVersion() }.getOrNull()
        } else {
            null
        }

    private val _state = MutableStateFlow(SessionState(nativeVersion = nativeVersion))
    val state: StateFlow<SessionState> = _state.asStateFlow()

    data class DefaultColors(
        val fg: IntArray?,
        val bg: IntArray?,
        val cursor: IntArray?,
        val palette: ByteArray?,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as DefaultColors

            if (!fg.contentEquals(other.fg)) return false
            if (!bg.contentEquals(other.bg)) return false
            if (!cursor.contentEquals(other.cursor)) return false
            if (!palette.contentEquals(other.palette)) return false

            return true
        }

        override fun hashCode(): Int {
            var result = fg?.contentHashCode() ?: 0
            result = 31 * result + (bg?.contentHashCode() ?: 0)
            result = 31 * result + (cursor?.contentHashCode() ?: 0)
            result = 31 * result + (palette?.contentHashCode() ?: 0)
            return result
        }
    }

    fun connect(sessionKey: String) {
        disconnectRequested = false
        currentSessionKey = sessionKey
        scope.launch(dispatcher) {
            _state.value =
                _state.value.copy(
                    status = SessionStatus.Connecting,
                    error = null,
                    reconnectAttempt = 0,
                    sessionKey = sessionKey,
                )
            if (!bridge.isLoaded()) {
                _state.value =
                    SessionState(
                        status = SessionStatus.Error,
                        sessionKey = sessionKey,
                        error =
                            "Native terminal library ${bridge.nativeStatus()}. Check ABI/NDK build.",
                    )
                return@launch
            }
            try {
                establishConnection()
                _state.value =
                    _state.value.copy(
                        status = SessionStatus.Connected,
                        error = null,
                        reconnectAttempt = 0,
                        sessionKey = sessionKey,
                    )
                requestSnapshot(force = true)
                startReadLoop()
            } catch (e: LinkageError) {
                Log.e("TerminalSession", "Connect failed", e)
                _state.value =
                    SessionState(
                        status = SessionStatus.Error,
                        sessionKey = sessionKey,
                        error = "Native terminal backend unavailable: ${e.message}",
                    )
            } catch (e: Exception) {
                Log.e("TerminalSession", "Connect failed", e)
                _state.value =
                    SessionState(
                        status = SessionStatus.Error,
                        sessionKey = sessionKey,
                        error = "${e::class.simpleName}: ${e.message}",
                    )
            }
        }
    }

    fun writeKey(key: Int, codepoint: Int, mods: Int, action: Int, utf8: String? = null) {
        scope.launch(dispatcher) {
            if (handle == 0L) return@launch
            val encoded =
                bridge.nativeEncodeKey(handle, key, codepoint, mods, action, utf8) ?: return@launch
            if (encoded.isEmpty()) return@launch
            try {
                writeRemote(encoded)
            } catch (_: Exception) {}
        }
    }

    fun writeText(text: String) {
        scope.launch(dispatcher) {
            if (handle == 0L) return@launch
            if (text.isEmpty()) return@launch
            try {
                writeRemote(text.toByteArray(Charsets.UTF_8))
            } catch (_: Exception) {}
        }
    }

    fun writePaste(text: String) {
        scope.launch(dispatcher) {
            if (handle == 0L) return@launch
            if (text.isEmpty()) return@launch
            val encoded = bridge.nativeEncodePaste(handle, text) ?: return@launch
            if (encoded.isEmpty()) return@launch
            try {
                writeRemote(encoded)
            } catch (_: Exception) {}
        }
    }

    fun setColorScheme(isDark: Boolean) {
        val scheme = if (isDark) 1 else 0
        pendingColorScheme = scheme
        scope.launch(dispatcher) {
            if (handle == 0L) return@launch
            bridge.nativeSetColorScheme(handle, scheme)
        }
    }

    fun setDefaultColors(fg: IntArray?, bg: IntArray?, cursor: IntArray?, palette: ByteArray?) {
        pendingDefaultColors = DefaultColors(fg, bg, cursor, palette)
        scope.launch(dispatcher) {
            if (handle == 0L) return@launch
            bridge.nativeSetDefaultColors(handle, fg, bg, cursor, palette)
            requestSnapshot(force = true)
        }
    }

    fun sendFocusEvent(focused: Boolean) {
        scope.launch(dispatcher) {
            if (handle == 0L) return@launch
            val encoded = bridge.nativeEncodeFocus(handle, focused) ?: return@launch
            if (encoded.isEmpty()) return@launch
            try {
                writeRemote(encoded)
            } catch (_: Exception) {}
        }
    }

    fun sendMouseEvent(
        action: Int,
        button: Int,
        mods: Int,
        x: Float,
        y: Float,
        anyButtonPressed: Boolean,
        trackLastCell: Boolean,
    ) {
        scope.launch(dispatcher) {
            if (handle == 0L) return@launch
            val encoded =
                bridge.nativeEncodeMouse(
                    handle,
                    action,
                    button,
                    mods,
                    x,
                    y,
                    anyButtonPressed,
                    trackLastCell,
                ) ?: return@launch
            if (encoded.isEmpty()) return@launch
            try {
                writeRemote(encoded)
            } catch (_: Exception) {}
        }
    }

    fun resize(
        newCols: Int,
        newRows: Int,
        newCellWidth: Int,
        newCellHeight: Int,
        newScreenWidth: Int,
        newScreenHeight: Int,
    ) {
        scope.launch(dispatcher) {
            try {
                if (newCols <= 0 || newRows <= 0) return@launch
                if (newCellWidth <= 0 || newCellHeight <= 0) return@launch
                cols = newCols
                rows = newRows
                cellWidth = newCellWidth
                cellHeight = newCellHeight
                screenWidth = newScreenWidth
                screenHeight = newScreenHeight
                if (handle != 0L) {
                    bridge.nativeResize(handle, cols, rows, cellWidth, cellHeight)
                    // Flush pty output from the resize (e.g. the DEC 2048 in-band
                    // size report) so Textual-based TUIs detect the resize.
                    flushPtyWrites()
                    bridge.nativeSetMouseEncodingSize(
                        handle,
                        screenWidth,
                        screenHeight,
                        cellWidth,
                        cellHeight,
                        0,
                        0,
                        0,
                        0,
                    )
                    resizeRemote(cols, rows, ptyWidthPx(), ptyHeightPx())
                    requestSnapshot(force = true)
                }
            } catch (e: Exception) {
                Log.e("TerminalSession", "Resize failed", e)
                _state.value =
                    _state.value.copy(
                        status = SessionStatus.Error,
                        error = "Resize failed: ${e.message}",
                    )
            }
        }
    }

    fun scroll(delta: Int, x: Float, y: Float) {
        scope.launch(dispatcher) {
            if (handle == 0L || delta == 0) {
                return@launch
            }
            bridge.nativeScroll(handle, delta, x, y)
            flushPtyWrites()
            requestSnapshot(force = true)
        }
    }

    fun scrollToActive() {
        scope.launch(dispatcher) {
            if (handle == 0L) return@launch
            bridge.nativeScrollToActive(handle)
            requestSnapshot(force = true)
        }
    }

    fun disconnect() {
        disconnectRequested = true
        scope.launch(dispatcher) {
            readJob?.cancel()
            readJob = null
            localShellService.close()
            if (handle != 0L) {
                bridge.nativeDestroy(handle)
                handle = 0L
            }
            snapshotScheduled = false
            title = null
            pwd = null
            images = emptyList()
            _state.value =
                SessionState(
                    status = SessionStatus.Disconnected,
                    nativeVersion = nativeVersion,
                    sessionKey = _state.value.sessionKey,
                )
        }
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        disconnect()
        dispatcher.close()
    }

    private fun startReadLoop() {
        readJob =
            scope.launch(dispatcher) {
                var failed = false
                try {
                    startLocalShellReadLoop()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed = true
                    Log.e("TerminalSession", "Read loop failed", e)
                    if (!disconnectRequested) {
                        _state.value =
                            _state.value.copy(
                                status = SessionStatus.Error,
                                error = "Local shell failed: ${e.message}",
                            )
                    }
                }
                localShellService.close()
                if (!disconnectRequested && !failed) {
                    _state.value = _state.value.copy(status = SessionStatus.Disconnected)
                }
            }
    }

    private suspend fun startLocalShellReadLoop() {
        val buf = ByteArray(65536)
        var lastActivityMs = System.currentTimeMillis()
        while (currentCoroutineContext().isActive) {
            val chunk = localShellService.read(buf.size) ?: break
            if (chunk.isEmpty()) {
                // Adaptive poll: stay snappy while data is flowing, back off when
                // idle so a quiet session doesn't spin at 500 wakeups/sec.
                delay(idleReadDelayMs(System.currentTimeMillis() - lastActivityMs))
                continue
            }
            lastActivityMs = System.currentTimeMillis()
            feedRemoteChunk(chunk)
        }
    }

    private fun feedRemoteChunk(chunk: ByteArray) {
        if (handle == 0L) return
        val wasImageLoading = bridge.nativeIsImageLoading(handle)
        flushPtyWrites()
        bridge.nativeWriteRemote(handle, chunk)
        flushPtyWrites()
        val isImageLoading = bridge.nativeIsImageLoading(handle)
        when {
            wasImageLoading && !isImageLoading -> {
                requestSnapshot(force = true)
            }
            !isImageLoading -> requestSnapshot()
        }
    }

    private fun establishConnection() {
        if (handle != 0L) {
            bridge.nativeDestroy(handle)
            handle = 0L
        }
        localShellService.close()
        handle = bridge.nativeCreate(cols, rows, 1000)
        applyTerminalOptions()
        localShellService.start(cols, rows, screenWidth, screenHeight)
    }

    private fun applyTerminalOptions() {
        val localHandle = handle
        if (localHandle == 0L) return
        pendingColorScheme?.let { scheme -> bridge.nativeSetColorScheme(localHandle, scheme) }
        pendingDefaultColors?.let { colors ->
            bridge.nativeSetDefaultColors(
                localHandle,
                colors.fg,
                colors.bg,
                colors.cursor,
                colors.palette,
            )
        }
        if (screenWidth > 0 && screenHeight > 0) {
            bridge.nativeSetMouseEncodingSize(
                localHandle,
                screenWidth,
                screenHeight,
                cellWidth,
                cellHeight,
                0,
                0,
                0,
                0,
            )
        }
    }

    private fun writeRemote(data: ByteArray) {
        localShellService.write(data)
    }

    private fun publishClipboard(text: String) {
        scope.launch(Dispatchers.Main.immediate) {
            runCatching {
                publishClipboardText(text)
            }.onFailure { error ->
                Log.w("TerminalSession", "OSC 52 clipboard update failed", error)
            }
        }
    }

    private fun flushPtyWrites() {
        if (handle == 0L) return
        repeat(8) {
            val ptyWrites = bridge.nativeDrainPtyWrites(handle)
            if (ptyWrites.isEmpty()) return
            try {
                writeRemote(ptyWrites)
            } catch (e: Exception) {
                Log.e("TerminalSession", "flushPtyWrites failed: ${e.message}")
                scope.launch(dispatcher) {
                    _state.value =
                        _state.value.copy(
                            status = SessionStatus.Error,
                            error = "Connection lost: ${e.message}",
                        )
                }
                return
            }
        }
    }

    // Pixel size reported to the remote pty (ws_xpixel/ypixel): the integer grid
    // extent (cols*cellW x rows*cellH), not the full canvas — apps derive
    // px-per-cell as ws_xpixel/cols, so the canvas would misplace Kitty graphics.
    // Falls back to the canvas before the first real cell size.
    private fun ptyWidthPx(): Int = if (cellWidth > 0) cols * cellWidth else screenWidth
    private fun ptyHeightPx(): Int = if (cellHeight > 0) rows * cellHeight else screenHeight

    private fun resizeRemote(cols: Int, rows: Int, widthPx: Int, heightPx: Int) {
        localShellService.resize(cols, rows, widthPx, heightPx)
    }

    private companion object {
        // Idle thresholds and the poll delay for each tier.
        private const val ACTIVE_WINDOW_MS = 50L
        private const val NEAR_IDLE_WINDOW_MS = 500L
        private const val IDLE_WINDOW_MS = 3_000L
        private const val MIN_READ_DELAY_MS = 2L
        private const val NEAR_IDLE_DELAY_MS = 8L
        private const val IDLE_DELAY_MS = 24L
        private const val MAX_READ_DELAY_MS = 64L
    }

    // Read-loop poll interval as a function of how long the session has been idle:
    // MIN while data is flowing (snappy echo), ramping to MAX once quiet so an idle
    // terminal stops spinning. The first byte after idle restores MIN within one
    // MAX interval.
    private fun idleReadDelayMs(idleForMs: Long): Long =
        when {
            idleForMs < ACTIVE_WINDOW_MS -> MIN_READ_DELAY_MS
            idleForMs < NEAR_IDLE_WINDOW_MS -> NEAR_IDLE_DELAY_MS
            idleForMs < IDLE_WINDOW_MS -> IDLE_DELAY_MS
            else -> MAX_READ_DELAY_MS
        }

    private fun requestSnapshot(force: Boolean = false) {
        if (handle == 0L) return
        val now = System.currentTimeMillis()
        val elapsed = now - lastSnapshotAtMs
        if (force || elapsed >= snapshotIntervalMs) {
            snapshotScheduled = false
            emitSnapshot()
            lastSnapshotAtMs = now
            return
        }
        if (snapshotScheduled) return
        snapshotScheduled = true
        val waitMs = (snapshotIntervalMs - elapsed).coerceAtLeast(1L)
        scope.launch(dispatcher) {
            delay(waitMs)
            snapshotScheduled = false
            if (handle == 0L) return@launch
            emitSnapshot()
            lastSnapshotAtMs = System.currentTimeMillis()
        }
    }

    private fun emitSnapshot() {
        if (handle == 0L) return
        try {
            val raw = bridge.nativeSnapshot(handle)
            val rawImages = bridge.nativeSnapshotImages(handle)
            images = TerminalSnapshot.parseImages(rawImages)
            val snap = TerminalSnapshot.fromByteBuffer(raw, images)
            val nextTitle = bridge.nativePollTitle(handle)
            val nextPwd = bridge.nativePollPwd(handle)
            val nextClipboard = bridge.nativePollClipboard(handle)
            val bellCount = bridge.nativeDrainBellCount(handle)
            if (nextTitle != null) {
                title = nextTitle
            }
            if (nextPwd != null) {
                pwd = nextPwd
            }
            if (nextClipboard != null) {
                publishClipboard(nextClipboard.toString(Charsets.UTF_8))
            }
            _state.value =
                _state.value.copy(
                    snapshot = snap,
                    title = title,
                    pwd = pwd,
                    bellCount = bellCount,
                    nativeVersion = nativeVersion,
                    handle = handle,
                )
        } catch (e: Exception) {
            Log.e("TerminalSession", "emitSnapshot failed", e)
        }
    }
}
