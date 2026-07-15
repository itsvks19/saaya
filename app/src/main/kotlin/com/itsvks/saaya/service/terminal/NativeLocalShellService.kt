package com.itsvks.saaya.service.terminal

import java.io.Closeable
import java.io.File

/**
 * Spawns a proot session rooted at [sandboxDir] (the extracted Ubuntu base) instead of a bare
 * Android shell.
 *
 * Both `proot` and its `loader` companion are packaged as `libproot.so`/`libloader.so` under
 * jniLibs so the installer extracts them into [nativeLibDir] -- `sandboxDir`/filesDir are
 * noexec-mounted on modern Android, so they can't live (or be invoked via a wrapper script)
 * there. proot itself is launched through `/system/bin/linker64` rather than executed directly:
 * some Android builds refuse to execve() a file from nativeLibraryDir as a standalone process
 * (as opposed to dlopen()'ing it as a JNI library), even though the file is perfectly readable --
 * linker64 sidesteps that by loading/running the ELF itself instead of asking the kernel to
 * treat the file as directly executable.
 */
class NativeLocalShellService(
    private val homeDir: File,
    private val tempDir: File,
    private val sandboxDir: File,
    private val nativeLibDir: String,
    private val bridge: NativeLocalShellBridge = NativeLocalShellBridge(),
) : Closeable {
    private var handle: Long = 0L

    private val prootPath: String
        get() = "$nativeLibDir/libproot.so"

    private val loaderPath: String
        get() = "$nativeLibDir/libloader.so"

    // abiFilters (build.gradle.kts) are arm64-v8a + x86_64 only -- both 64-bit, so linker64 is
    // always correct here. If 32-bit ABIs are ever added, this needs to branch on
    // Build.SUPPORTED_ABIS[0] and use "/system/bin/linker" (+ PROOT_LOADER_32 instead of
    // PROOT_LOADER) for those.
    private val linkerPath: String
        get() = "/system/bin/linker64"

    // NOTE: TERM here is deliberately NOT "xterm-ghostty" -- the guest rootfs is a vanilla
    // Ubuntu base with no custom terminfo entries, so ncurses apps (vim/tmux/htop) would fail
    // with "unknown terminal type" if TERM pointed at an entry that doesn't exist inside the
    // sandbox. xterm-256color is universally present and close enough capability-wise.
    private fun buildArgv(): Array<String> = arrayOf(
        linkerPath,
        prootPath,
        "--link2symlink",
        "--kill-on-exit",
        "-0",
        "-r", sandboxDir.absolutePath,
        "-b", "/dev",
        "-b", "/proc",
        "-b", "/sys",
        "-w", "/root",
        "/usr/bin/env", "-i",
        "HOME=/root",
        "TERM=xterm-ghostty", // xterm-256color ?
        "LANG=C.UTF-8",
        "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
        "/bin/bash", "--login",
    )

    fun start(cols: Int, rows: Int, widthPx: Int, heightPx: Int) {
        require(bridge.isLoaded()) { "Native local shell unavailable: ${bridge.nativeStatus()}" }
        // Not `.canExecute()` -- proot/loader are launched via linker64, which opens+mmaps them
        // itself rather than asking the kernel to exec the file directly, so only read access
        // actually matters here. This is just a friendlier pre-check than letting linker64 fail.
        require(File(prootPath).canRead()) {
            "proot binary missing at $prootPath -- check it's packaged as libproot.so under " +
                "jniLibs/<abi>/"
        }
        require(File(loaderPath).canRead()) {
            "proot loader missing at $loaderPath -- check it's packaged as libloader.so under " +
                "jniLibs/<abi>/ (built from proot's own src/loader, PROOT_UNBUNDLE_LOADER build)"
        }
        require(sandboxDir.resolve("usr/bin").exists()) {
            "Sandbox at ${sandboxDir.absolutePath} looks incomplete -- run setup again"
        }
        homeDir.mkdirs()
        tempDir.mkdirs()
        close()
        handle = bridge.nativeCreateSession()
        check(handle != 0L) { "Failed to create native local shell session" }
        val ok =
            bridge.nativeStart(
                handle = handle,
                argv = buildArgv(),
                homeDir = homeDir.absolutePath,
                tempDir = tempDir.absolutePath,
                nativeLibDir = nativeLibDir,
                loaderPath = loaderPath,
                cols = cols,
                rows = rows,
                widthPx = widthPx,
                heightPx = heightPx,
                term = "xterm-ghostty",
            )
        if (!ok) {
            val message = bridge.nativeGetLastError(handle) ?: "Native local shell start failed"
            close()
            throw IllegalStateException(message)
        }
    }

    fun read(maxBytes: Int): ByteArray? {
        if (handle == 0L) return null
        return bridge.nativeRead(handle, maxBytes.coerceAtLeast(1))
    }

    fun write(data: ByteArray) {
        check(handle != 0L) { "Local shell not open" }
        if (data.isEmpty()) return
        val written = bridge.nativeWrite(handle, data)
        if (written < 0) {
            throw IllegalStateException(bridge.nativeGetLastError(handle) ?: "Local shell write failed")
        }
        check(written == data.size) { "Local shell write incomplete" }
    }

    fun resize(cols: Int, rows: Int, widthPx: Int, heightPx: Int) {
        if (handle == 0L) return
        if (!bridge.nativeResize(handle, cols, rows, widthPx, heightPx)) {
            throw IllegalStateException(bridge.nativeGetLastError(handle) ?: "Local shell resize failed")
        }
    }

    override fun close() {
        val localHandle = handle
        handle = 0L
        if (localHandle != 0L) {
            bridge.nativeDestroySession(localHandle)
        }
    }
}
