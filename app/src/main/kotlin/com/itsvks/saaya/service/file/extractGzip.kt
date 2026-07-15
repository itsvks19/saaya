package com.itsvks.saaya.service.file

import android.system.Os
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Wraps a stream to track cumulative bytes read, used to approximate extraction progress. */
private class CountingInputStream(private val delegate: InputStream) : InputStream() {
    var bytesRead: Long = 0
        private set

    override fun read(): Int {
        val b = delegate.read()
        if (b >= 0) bytesRead++
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val n = delegate.read(b, off, len)
        if (n > 0) bytesRead += n
        return n
    }

    override fun available(): Int = delegate.available()
    override fun close() = delegate.close()
}

private fun extractGzipTarFromInputStream(
    input: InputStream,
    destination: File,
    counting: CountingInputStream?,
    onEntry: (entryName: String, bytesReadSoFar: Long, entriesExtracted: Int) -> Unit,
) {
    val canonicalOutputDir = destination.canonicalFile
    var entriesExtracted = 0

    GzipCompressorInputStream(input).use { gzIn ->
        TarArchiveInputStream(gzIn).use { tarIn ->
            generateSequence { tarIn.nextEntry }.forEach { entry ->
                val outputFile = File(destination, entry.name).canonicalFile

                if (!outputFile.toPath().startsWith(canonicalOutputDir.toPath())) {
                    throw SecurityException("Zip Slip vulnerability detected! Malicious entry: ${entry.name}")
                }

                when {
                    entry.isDirectory -> {
                        outputFile.mkdirs()
                        applyMode(outputFile, entry.mode)
                    }

                    entry.isSymbolicLink -> {
                        extractSymlink(
                            destination,
                            outputFile,
                            entry.linkName
                        )
                    }

                    entry.isLink -> {
                        extractHardLink(
                            destination,
                            outputFile,
                            entry.linkName
                        )
                    }

                    else -> {
                        outputFile.parentFile?.mkdirs()
                        outputFile.outputStream().use { fos ->
                            tarIn.copyTo(fos)
                        }

                        applyMode(outputFile, entry.mode)
                    }
                }

                entriesExtracted++
                onEntry(entry.name, counting?.bytesRead ?: 0L, entriesExtracted)
            }
        }
    }
}


private fun extractSymlink(destination: File, linkFile: File, target: String) {
    linkFile.parentFile?.mkdirs()

    try {
        val targetFile = File(linkFile.parentFile, target).canonicalFile

        if (!targetFile.toPath().startsWith(destination.canonicalFile.toPath())) {
            throw SecurityException("Symlink escapes destination: $target")
        }

        Os.symlink(target, linkFile.absolutePath)
    } catch (e: Exception) {
        throw IOException("Failed to create symlink ${linkFile.path} -> $target", e)
    }
}

private fun extractHardLink(destination: File, linkFile: File, target: String) {
    linkFile.parentFile?.mkdirs()

    val targetFile = File(destination, target).canonicalFile
    if (!targetFile.toPath().startsWith(destination.canonicalFile.toPath())) {
        throw SecurityException("Hardlink escapes destination: $target")
    }

    try {
        Files.createLink(
            linkFile.toPath(),
            targetFile.toPath()
        )
    } catch (_: Exception) {
        Files.copy(
            targetFile.toPath(),
            linkFile.toPath(),
            StandardCopyOption.REPLACE_EXISTING
        )
    }
}

private fun applyMode(file: File, mode: Int) {
    try {
        Os.chmod(file.absolutePath, mode)
    } catch (t: Throwable) {
        // chmod can fail on some filesystems
        Log.w(
            "extract",
            "chmod(${file.absolutePath}, ${Integer.toOctalString(mode)}) failed, using File.setX fallback",
            t
        )

        file.setReadable(
            mode and 0b100_000_000 != 0,
            true
        )

        file.setWritable(
            mode and 0b010_000_000 != 0,
            true
        )

        file.setExecutable(
            mode and 0b001_000_000 != 0,
            true
        )
    }
}

/**
 * @param onProgress called after each extracted entry with (compressed bytes consumed so far,
 * total compressed size, entry name just extracted, total entries extracted so far). Compressed
 * bytes vs. total is an approximation of extraction progress (gzip ratio isn't perfectly linear)
 * but tracks closely enough for a progress bar. Defaults to a no-op.
 */
suspend fun extractGzip(
    path: File,
    destination: File,
    onProgress: (bytesRead: Long, totalBytes: Long, entryName: String, entriesExtracted: Int) -> Unit = { _, _, _, _ -> },
) {
    withContext(Dispatchers.IO) {
        destination.mkdirs()
        val totalBytes = path.length()

        val counting = CountingInputStream(path.inputStream().buffered())
        counting.use { inputStream ->
            extractGzipTarFromInputStream(
                inputStream,
                destination,
                counting
            ) { entryName, bytesRead, entriesExtracted ->
                onProgress(bytesRead, totalBytes, entryName, entriesExtracted)
            }
        }
    }
}
