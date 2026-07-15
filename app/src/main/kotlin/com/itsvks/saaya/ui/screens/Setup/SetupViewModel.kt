package com.itsvks.saaya.ui.screens.Setup

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.itsvks.saaya.sandboxDirectory
import com.itsvks.saaya.service.file.downloadFile
import com.itsvks.saaya.service.file.extractGzip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel
import java.io.File

const val UBUNTU_ARM64 =
    "https://cdimage.ubuntu.com/ubuntu-base/releases/resolute/release/ubuntu-base-26.04-base-arm64.tar.gz"
const val UBUNTU_X86_64 =
    "https://cdimage.ubuntu.com/ubuntu-base/releases/resolute/release/ubuntu-base-26.04-base-amd64.tar.gz"

val UBUNTU_BASE_URL = when (val abi = Build.SUPPORTED_ABIS[0]) {
    "arm64-v8a" -> UBUNTU_ARM64
    "x86_64" -> UBUNTU_X86_64
    else -> error("unsupported ABI: $abi")
}

enum class SetupStage {
    Idle,
    Downloading,
    Extracting,
    Completed,
    Error,
}

data class SetupUiState(
    val isSetupRequired: Boolean = false,
    val isSetupBroken: Boolean = false,
    // False until the async sandbox check in init{} has reported back at least once.
    // Lets callers distinguish "not yet determined" from "determined false".
    val sandboxChecked: Boolean = false,
    val stage: SetupStage = SetupStage.Idle,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    // null progress means "unknown total" -> UI renders the indeterminate comet-wave bar.
    val downloadProgress: Float? = null,
    val extractedEntries: Int = 0,
    val extractProgress: Float? = null,
    val currentEntryName: String? = null,
    val errorMessage: String? = null,
)

@KoinViewModel
class SetupViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(SetupUiState())
    val uiState: StateFlow<SetupUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            checkSandboxState()
        }
    }

    private fun checkSandboxState() {
        val sandbox = getApplication<Application>().sandboxDirectory
        val bin = sandbox.resolve("usr/bin")
        val broken = sandbox.exists() &&
                (sandbox.list()?.isEmpty() == true ||
                        !bin.exists() ||
                        bin.list()?.isEmpty() == true ||
                        !bin.resolve("bash").exists())

        _uiState.update {
            it.copy(
                isSetupRequired = !sandbox.exists(),
                isSetupBroken = broken,
                sandboxChecked = true,
            )
        }
    }

    /** Starts (or restarts) the download + extract pipeline. Safe to call again after an error. */
    fun startSetup() {
        val busy = _uiState.value.stage == SetupStage.Downloading || _uiState.value.stage == SetupStage.Extracting
        if (busy) return

        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(stage = SetupStage.Idle, errorMessage = null) }

            val sandbox = getApplication<Application>().sandboxDirectory
            val archiveFile = File(sandbox.parentFile ?: sandbox, "rootfs.tar.gz")

            try {
                sandbox.mkdirs()
                downloadArchive(UBUNTU_BASE_URL, archiveFile)
                extractArchive(archiveFile, sandbox)
                checkSandboxState()
                _uiState.update { it.copy(stage = SetupStage.Completed) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(stage = SetupStage.Error, errorMessage = e.message ?: "Setup failed")
                }
            } finally {
                archiveFile.delete()
            }
        }
    }

    fun retry() = startSetup()

    private suspend fun downloadArchive(url: String, destination: File) {
        _uiState.update {
            it.copy(
                stage = SetupStage.Downloading,
                downloadedBytes = 0L,
                totalBytes = 0L,
                downloadProgress = null,
            )
        }

        downloadFile(
            url = url,
            outputPath = destination.absolutePath,
            onDownload = { sent, total ->
                _uiState.update {
                    it.copy(
                        downloadedBytes = sent,
                        totalBytes = total ?: it.totalBytes,
                        downloadProgress = total?.takeIf { t -> t > 0 }?.let { t -> sent.toFloat() / t },
                    )
                }
            },
        )
    }

    private suspend fun extractArchive(archiveFile: File, destination: File) {
        _uiState.update {
            it.copy(
                stage = SetupStage.Extracting,
                extractedEntries = 0,
                extractProgress = null,
                currentEntryName = null,
            )
        }

        extractGzip(
            path = archiveFile,
            destination = destination,
            onProgress = { bytesRead, totalBytes, entryName, entriesExtracted ->
                _uiState.update {
                    it.copy(
                        extractedEntries = entriesExtracted,
                        extractProgress = if (totalBytes > 0) {
                            (bytesRead.toFloat() / totalBytes).coerceIn(0f, 1f)
                        } else {
                            null
                        },
                        currentEntryName = entryName,
                    )
                }
            },
        )
    }
}
