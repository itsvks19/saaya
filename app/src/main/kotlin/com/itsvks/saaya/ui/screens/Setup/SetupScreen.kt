package com.itsvks.saaya.ui.screens.Setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itsvks.saaya.ui.components.SaayaButton
import com.itsvks.saaya.ui.components.SaayaButtonVariant
import com.itsvks.saaya.ui.components.SaayaCard
import com.itsvks.saaya.ui.components.SaayaProgressIndicator
import com.itsvks.saaya.ui.components.SaayaText
import com.itsvks.saaya.ui.components.TuiBadge
import com.itsvks.saaya.ui.theme.SaayaColors
import com.itsvks.saaya.ui.theme.SaayaTypography
import kotlin.math.roundToInt

@Composable
fun SetupScreen(vm: SetupViewModel) {
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val colors = SaayaColors.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        SaayaCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SetupHeader(uiState)

                when (uiState.stage) {
                    SetupStage.Idle -> SetupIdleContent(uiState, onStart = vm::startSetup)
                    SetupStage.Downloading -> SetupDownloadContent(uiState)
                    SetupStage.Extracting -> SetupExtractContent(uiState)
                    SetupStage.Completed -> SetupCompletedContent()
                    SetupStage.Error -> SetupErrorContent(uiState, onRetry = vm::retry)
                }
            }
        }
    }
}

@Composable
private fun SetupHeader(uiState: SetupUiState) {
    val typography = SaayaTypography.current
    val colors = SaayaColors.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SaayaText("Linux Environment Setup", style = typography.title)

        val (label, color) = when (uiState.stage) {
            SetupStage.Idle -> if (uiState.isSetupBroken) "BROKEN" to colors.error else "READY" to colors.textMuted
            SetupStage.Downloading -> "DOWNLOADING" to colors.accent
            SetupStage.Extracting -> "EXTRACTING" to colors.accent
            SetupStage.Completed -> "DONE" to colors.success
            SetupStage.Error -> "ERROR" to colors.error
        }
        TuiBadge(text = label, color = color)
    }
}

@Composable
private fun SetupIdleContent(uiState: SetupUiState, onStart: () -> Unit) {
    val colors = SaayaColors.current
    val typography = SaayaTypography.current

    SaayaText(
        text = if (uiState.isSetupBroken) {
            "Your Linux environment looks incomplete or corrupted. Repairing will re-download and re-extract the base system."
        } else {
            "Saaya needs to download and set up a small Linux base system before the terminal can run."
        },
        style = typography.body,
        color = colors.textSecondary,
    )
    SaayaButton(onClick = onStart, bracketed = true) {
        SaayaText(if (uiState.isSetupBroken) "Repair setup" else "Start setup", color = colors.onAccent)
    }
}

@Composable
private fun SetupDownloadContent(uiState: SetupUiState) {
    val colors = SaayaColors.current
    val typography = SaayaTypography.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SaayaText(
            text = "Downloading Ubuntu base rootfs\u2026",
            style = typography.body,
            color = colors.textSecondary,
        )
        SaayaProgressIndicator(
            progress = uiState.downloadProgress,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SaayaText(
                text = "${formatBytes(uiState.downloadedBytes)} / ${formatBytes(uiState.totalBytes)}",
                style = typography.labelSmall,
                color = colors.textMuted,
            )
            uiState.downloadProgress?.let { p ->
                SaayaText(
                    text = "${(p * 100).roundToInt()}%",
                    style = typography.labelSmall,
                    color = colors.textMuted,
                )
            }
        }
    }
}

@Composable
private fun SetupExtractContent(uiState: SetupUiState) {
    val colors = SaayaColors.current
    val typography = SaayaTypography.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SaayaText(
            text = "Extracting archive\u2026",
            style = typography.body,
            color = colors.textSecondary,
        )
        SaayaProgressIndicator(
            progress = uiState.extractProgress,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SaayaText(
                text = "${uiState.extractedEntries} files",
                style = typography.labelSmall,
                color = colors.textMuted,
            )
            uiState.extractProgress?.let { p ->
                SaayaText(
                    text = "${(p * 100).roundToInt()}%",
                    style = typography.labelSmall,
                    color = colors.textMuted,
                )
            }
        }
        uiState.currentEntryName?.let { name ->
            SaayaText(
                text = "> $name",
                style = typography.labelSmall,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SetupCompletedContent() {
    val colors = SaayaColors.current
    val typography = SaayaTypography.current
    SaayaText("Setup complete. You're ready to go.", style = typography.body, color = colors.textSecondary)
}

@Composable
private fun SetupErrorContent(uiState: SetupUiState, onRetry: () -> Unit) {
    val typography = SaayaTypography.current
    val colors = SaayaColors.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SaayaText(
            text = uiState.errorMessage ?: "Setup failed for an unknown reason.",
            style = typography.body,
            color = colors.error,
        )
        SaayaButton(
            onClick = onRetry,
            bracketed = true,
            variant = SaayaButtonVariant.Outlined,
            borderColor = colors.error,
        ) {
            SaayaText("Retry", color = colors.error)
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) "%.2f GB".format(mb / 1024.0) else "%.1f MB".format(mb)
}
