package com.itsvks.saaya.service.file

import io.ktor.client.HttpClient
import io.ktor.client.content.ProgressListener
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.onDownload
import io.ktor.client.plugins.timeout
import io.ktor.client.request.head
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.utils.io.copyTo
import io.ktor.utils.io.streams.asByteWriteChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.minutes

val httpClient by lazy {
    HttpClient(CIO) {
        val timeout = 10.minutes.inWholeMilliseconds

        engine {
            requestTimeout = timeout
        }

        install(HttpTimeout) {
            requestTimeoutMillis = timeout
            connectTimeoutMillis = 1.minutes.inWholeMilliseconds
            socketTimeoutMillis = timeout
        }
    }
}

suspend inline fun downloadFile(
    url: String,
    outputPath: String,
    onDownload: ProgressListener? = null,
    noinline onComplete: suspend () -> Unit = {}
) {
    val file = File(outputPath)

    httpClient.prepareGet(urlString = url) {
        val timeout = 10.minutes.inWholeMilliseconds

        timeout {
            requestTimeoutMillis = timeout
            connectTimeoutMillis = timeout
            socketTimeoutMillis = timeout
        }

        onDownload(onDownload)
    }.execute { response ->
        if (response.status.value in 200..299) {
            val channel = response.bodyAsChannel()
            channel.copyTo(file.outputStream().asByteWriteChannel())
            onComplete()
        } else {
            throw RuntimeException("Failed to download file. HTTP Status: ${response.status}")
        }
    }
}

data class DownloadableFile(val url: String, val outputPath: String) {
    suspend inline fun download(
        noinline onComplete: suspend () -> Unit = {},
        onDownload: ProgressListener? = null
    ) = withContext(Dispatchers.IO) {
        downloadFile(url, outputPath, onDownload, onComplete)
    }
}

private fun DownloadableFile.asFile() = File(outputPath)

suspend fun Collection<DownloadableFile>.downloadAll(
    concurrency: Int = 4,
    onFileProgress: suspend (file: File, sent: Long, total: Long?) -> Unit = { _, _, _ -> },
    onTotalProgress: suspend (bytesDownloaded: Long, totalBytes: Long?) -> Unit = { _, _ -> },
    onComplete: suspend (File) -> Unit = {},
    onError: suspend (file: File, exception: Throwable) -> Unit = { _, _ -> },
    onAllComplete: suspend () -> Unit = {}
) = supervisorScope {
    val semaphore = Semaphore(concurrency)
    val totalBytes = mapNotNull { getContentLength(it.url) }.sum()
    val downloaded = AtomicLong(0L)

    map { file ->
        launch {
            semaphore.withPermit {
                try {
                    file.download(
                        onDownload = { sent, total ->
                            onFileProgress(file.asFile(), sent, total)
                            downloaded.addAndGet(sent)
                            onTotalProgress(downloaded.get(), totalBytes.takeIf { it > 0 })
                        },
                        onComplete = { onComplete(file.asFile()) }
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    onError(file.asFile(), e)
                }
            }
        }
    }.joinAll()

    onAllComplete()
}

suspend fun getContentLength(url: String) =
    runCatching { httpClient.head(url).contentLength() }.getOrNull()
