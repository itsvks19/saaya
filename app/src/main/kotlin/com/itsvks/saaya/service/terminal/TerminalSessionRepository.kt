package com.itsvks.saaya.service.terminal

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import com.itsvks.saaya.sandboxDirectory
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Owns every open local proot terminal tab. Pure local-shell app now -- no SSH/Mosh/multiplexer
 * remoting, no host-key verification, no SFTP. Each tab is just a proot shell process feeding a
 * Ghostty terminal emulator instance.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TerminalSessionRepository private constructor(application: Application) {
    private enum class Osc52ClipboardPolicy {
        Deny,
        AllowActiveForegroundSession,
    }

    private val appContext = application.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val clipboard = appContext.getSystemService(ClipboardManager::class.java)
    private val osc52ClipboardPolicy = Osc52ClipboardPolicy.Deny

    private fun publishTerminalClipboard(tabId: String, text: String) {
        if (!canPublishTerminalClipboard(tabId)) return
        clipboard?.setPrimaryClip(ClipData.newPlainText("terminal clipboard", text))
    }

    private fun canPublishTerminalClipboard(tabId: String): Boolean {
        if (osc52ClipboardPolicy != Osc52ClipboardPolicy.AllowActiveForegroundSession) return false
        return attachedClients > 0 && _activeTabId.value == tabId
    }

    private val _tabs = MutableStateFlow<List<TabSession>>(emptyList())
    val tabs: StateFlow<List<TabSession>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow<String?>(null)
    val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()

    val activeTab: StateFlow<TabSession?> =
        combine(_tabs, _activeTabId) { tabs, id -> tabs.firstOrNull { it.id == id } }
            .stateIn(scope, SharingStarted.Eagerly, null)

    val sessionState: StateFlow<SessionState> =
        activeTab
            .flatMapLatest { tab -> tab?.sessionState ?: flowOf(SessionState()) }
            .stateIn(scope, SharingStarted.Eagerly, SessionState())

    private var attachedClients = 0
    private var foregroundServiceRunning = false
    private var foregroundNotificationLabel: String? = null

    init {
        scope.launch {
            combine(_tabs, _activeTabId) { tabs, _ -> tabs }
                .flatMapLatest { tabs ->
                    if (tabs.isEmpty()) {
                        flowOf(emptyList())
                    } else {
                        combine(tabs.map { tab -> tab.sessionState.map { tab to it } }) {
                            it.toList()
                        }
                    }
                }
                .collect { pairs ->
                    val anyAlive =
                        pairs.any { (_, state) ->
                            state.status == SessionStatus.Connecting ||
                                state.status == SessionStatus.Connected ||
                                state.status == SessionStatus.Reconnecting
                        }
                    val label = if (anyAlive) currentNotificationLabel() else null
                    if (anyAlive && (!foregroundServiceRunning || foregroundNotificationLabel != label)) {
                        SessionForegroundService.start(appContext, label ?: "Active session")
                        foregroundServiceRunning = true
                        foregroundNotificationLabel = label
                    } else if (!anyAlive && foregroundServiceRunning) {
                        SessionForegroundService.stop(appContext)
                        foregroundServiceRunning = false
                        foregroundNotificationLabel = null
                    }
                }
        }

        // Auto-close a tab when its shell process finishes on its own (e.g. the user typed
        // `exit`): that shows up as a transition from an active status *into* Disconnected.
        // Tracked with a per-tab "was it ever active" flag rather than the raw previous status,
        // since a freshly-opened tab starts at the default SessionState (status=Disconnected)
        // for a brief moment before connect() flips it to Connecting -- reacting to that would
        // instantly close every new tab. Error is deliberately excluded so a failed connection
        // still shows recovery UI (Retry) instead of vanishing silently.
        scope.launch {
            _tabs
                .flatMapLatest { tabs ->
                    if (tabs.isEmpty()) {
                        flowOf(emptyList())
                    } else {
                        combine(tabs.map { tab -> tab.sessionState.map { tab to it } }) {
                            it.toList()
                        }
                    }
                }
                .scan(emptySet<String>()) { everActive, pairs ->
                    val stillPresent = pairs.map { (tab, _) -> tab.id }.toSet()
                    var nextEverActive = everActive.intersect(stillPresent)
                    for ((tab, state) in pairs) {
                        val wasActive = tab.id in everActive
                        when (state.status) {
                            SessionStatus.Connecting, SessionStatus.Connected, SessionStatus.Reconnecting ->
                                nextEverActive = nextEverActive + tab.id
                            SessionStatus.Disconnected ->
                                if (wasActive) closeTab(tab.id)
                            SessionStatus.Error -> Unit
                        }
                    }
                    nextEverActive
                }
                .collect {}
        }
    }

    fun attachClient() {
        attachedClients += 1
    }

    fun detachClient() {
        attachedClients = (attachedClients - 1).coerceAtLeast(0)
    }

    private fun currentNotificationLabel(): String {
        val tabs = _tabs.value
        if (tabs.isEmpty()) return "Active session"
        val active = tabs.firstOrNull { it.id == _activeTabId.value } ?: tabs.first()
        if (tabs.size == 1) return active.spec.notificationLabel
        return "${tabs.size} sessions  ·  ${active.spec.notificationLabel}"
    }

    fun openTab(spec: TabSpec = TabSpec(displayName = "local shell")): TabSession {
        val id = UUID.randomUUID().toString()
        val engine =
            TerminalSessionEngine(
                { text -> publishTerminalClipboard(id, text) },
                scope,
                newLocalShellService(),
            )
        val tab = TabSession(id, spec, engine)
        _tabs.value += tab
        _activeTabId.value = id
        engine.connect(sessionKey = "local-shell:$id")
        return tab
    }

    fun selectTab(id: String) {
        if (_tabs.value.any { it.id == id }) {
            _activeTabId.value = id
        }
    }

    fun closeTab(id: String) {
        val remaining = _tabs.value.filterNot { it.id == id }
        val closed = _tabs.value.firstOrNull { it.id == id } ?: return
        _tabs.value = remaining
        if (_activeTabId.value == id) {
            _activeTabId.value = remaining.firstOrNull()?.id
        }
        closed.engine.dispose()
    }

    fun reconnectActive() {
        val tab = activeTab.value ?: return
        reconnectTab(tab)
    }

    fun reconnectTab(tab: TabSession) {
        tab.engine.connect(sessionKey = "local-shell:${tab.id}")
    }

    fun disconnect() {
        val tabs = _tabs.value
        _tabs.value = emptyList()
        _activeTabId.value = null
        tabs.forEach { it.engine.dispose() }
    }

    private fun activeEngine(): TerminalSessionEngine? = activeTab.value?.engine

    private fun newLocalShellService(): NativeLocalShellService =
        NativeLocalShellService(
            homeDir = appContext.filesDir,
            tempDir = appContext.cacheDir,
            sandboxDir = appContext.sandboxDirectory,
            nativeLibDir = appContext.applicationInfo.nativeLibraryDir,
        )

    fun resize(
        cols: Int,
        rows: Int,
        cellWidth: Int,
        cellHeight: Int,
        screenWidth: Int,
        screenHeight: Int,
    ) {
        activeEngine()?.resize(cols, rows, cellWidth, cellHeight, screenWidth, screenHeight)
    }

    fun scroll(delta: Int, x: Float, y: Float) {
        activeEngine()?.scroll(delta, x, y)
    }

    fun scrollToActive() {
        activeEngine()?.scrollToActive()
    }

    fun writeKey(key: Int, codepoint: Int, mods: Int, action: Int, utf8: String? = null) {
        activeEngine()?.writeKey(key, codepoint, mods, action, utf8)
    }

    fun writeText(text: String) {
        activeEngine()?.writeText(text)
    }

    fun writePaste(text: String) {
        activeEngine()?.writePaste(text)
    }

    fun sendFocusEvent(focused: Boolean) {
        activeEngine()?.sendFocusEvent(focused)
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
        activeEngine()?.sendMouseEvent(action, button, mods, x, y, anyButtonPressed, trackLastCell)
    }

    fun setColorScheme(isDark: Boolean) {
        _tabs.value.forEach { it.engine.setColorScheme(isDark) }
    }

    fun setDefaultColors(fg: IntArray?, bg: IntArray?, cursor: IntArray?, palette: ByteArray?) {
        _tabs.value.forEach { it.engine.setDefaultColors(fg, bg, cursor, palette) }
    }

    companion object {
        @Volatile private var instance: TerminalSessionRepository? = null

        fun getInstance(application: Application): TerminalSessionRepository {
            return instance
                ?: synchronized(this) {
                    instance
                        ?: TerminalSessionRepository(application).also { created ->
                            instance = created
                        }
                }
        }
    }
}
