package com.itsvks.saaya.ui.screens.sessions

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itsvks.saaya.R
import com.itsvks.saaya.service.terminal.SessionStatus
import com.itsvks.saaya.ui.components.SaayaButton
import com.itsvks.saaya.ui.components.SaayaButtonVariant
import com.itsvks.saaya.ui.components.SaayaCard
import com.itsvks.saaya.ui.components.SaayaText
import com.itsvks.saaya.ui.components.TuiBadge
import com.itsvks.saaya.ui.theme.SaayaColors
import com.itsvks.saaya.ui.theme.SaayaTypography

@Composable
fun TerminalSessionsScreen(
    sessions: List<TerminalSessionItem>,
    onOpenSession: (tabId: String) -> Unit,
    onCloseSession: (tabId: String) -> Unit,
    onNewSession: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SaayaColors.current
    val typography = SaayaTypography.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SaayaText("$ ", style = typography.headline, color = colors.textMuted)
                    SaayaText(stringResource(R.string.app_name), style = typography.headline)
                }

                SaayaButton(
                    onClick = onOpenSettings,
                    variant = SaayaButtonVariant.Outlined,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    SaayaText("settings", style = typography.label, color = colors.textSecondary)
                }
            }

            SectionHeader("SESSIONS")

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (sessions.isEmpty()) {
                    item(key = "empty") { EmptySessionsState() }
                } else {
                    items(sessions, key = { it.tabId }) { session ->
                        SessionCard(
                            session = session,
                            onOpen = { onOpenSession(session.tabId) },
                            onClose = { onCloseSession(session.tabId) },
                        )
                    }
                }
            }

            SaayaButton(
                onClick = onNewSession,
                modifier = Modifier.fillMaxWidth(),
                variant = SaayaButtonVariant.Filled,
                bracketed = true,
            ) {
                SaayaText("+ new session", style = typography.label, color = colors.onAccent)
            }
        }
    }
}

@Composable
private fun SectionHeader(label: String) {
    val colors = SaayaColors.current
    val typography = SaayaTypography.current
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.border),
        )
        SaayaText(
            "── $label",
            style = typography.labelSmall,
            color = colors.textSecondary,
            modifier = Modifier.background(colors.background),
        )
    }
}

@Composable
private fun EmptySessionsState() {
    val colors = SaayaColors.current
    val typography = SaayaTypography.current
    SaayaCard(background = colors.surfaceVariant) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            SaayaText("# no active sessions", style = typography.body, color = colors.textMuted)
            Spacer(modifier = Modifier.height(8.dp))
            SaayaText(
                "start a new local shell below.",
                style = typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun statusBadge(status: SessionStatus): Pair<String, Color> {
    val colors = SaayaColors.current
    return when (status) {
        SessionStatus.Connected -> "connected" to colors.success
        SessionStatus.Connecting -> "connecting" to colors.accentSecondary
        SessionStatus.Reconnecting -> "reconnecting" to colors.warning
        SessionStatus.Disconnected -> "disconnected" to colors.textMuted
        SessionStatus.Error -> "error" to colors.error
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionCard(
    session: TerminalSessionItem,
    onOpen: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = SaayaColors.current
    val typography = SaayaTypography.current
    val (statusLabel, statusColor) = statusBadge(session.status)
    val isLive = session.status == SessionStatus.Connected ||
        session.status == SessionStatus.Connecting ||
        session.status == SessionStatus.Reconnecting

    SaayaCard(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onOpen),
        background = colors.surfaceVariant,
        border = if (isLive) colors.success else colors.border,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SaayaText(
                        if (isLive) "● " else "○ ",
                        style = typography.title,
                        color = if (isLive) colors.success else colors.textMuted,
                    )
                    SaayaText(
                        session.label,
                        style = typography.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TuiBadge(text = statusLabel, color = statusColor)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SaayaButton(
                    onClick = onOpen,
                    variant = SaayaButtonVariant.Outlined,
                    bracketed = true,
                    borderColor = colors.accentSecondary,
                    testTag = "session_open_${session.tabId}",
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    SaayaText("open", style = typography.label, color = colors.accentSecondary)
                }
                SaayaButton(
                    onClick = onClose,
                    variant = SaayaButtonVariant.Outlined,
                    bracketed = true,
                    borderColor = colors.error,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    SaayaText("close", style = typography.label, color = colors.error)
                }
            }
        }
    }
}
