package com.itsvks.saaya.service.terminal

class NativeLocalShellBridge {
    companion object {
        private val loadError: Throwable? =
            runCatching { System.loadLibrary("saaya") }.exceptionOrNull()
    }

    fun isLoaded(): Boolean = loadError == null

    fun nativeStatus(): String {
        return if (loadError == null) {
            "loaded"
        } else {
            val message = loadError.message?.takeIf { it.isNotBlank() } ?: "unknown"
            "not loaded (${loadError::class.simpleName}: $message)"
        }
    }

    external fun nativeCreateSession(): Long

    external fun nativeDestroySession(handle: Long)

    external fun nativeStart(
        handle: Long,
        argv: Array<String>,
        homeDir: String,
        tempDir: String,
        nativeLibDir: String,
        loaderPath: String,
        cols: Int,
        rows: Int,
        widthPx: Int,
        heightPx: Int,
        term: String,
    ): Boolean

    external fun nativeRead(handle: Long, maxBytes: Int): ByteArray?

    external fun nativeWrite(handle: Long, data: ByteArray): Int

    external fun nativeResize(
        handle: Long,
        cols: Int,
        rows: Int,
        widthPx: Int,
        heightPx: Int,
    ): Boolean

    external fun nativeGetLastError(handle: Long): String?
}
