package com.itsvks.saaya.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.itsvks.saaya.ui.theme.SaayaColors
import com.itsvks.saaya.ui.theme.SaayaTypography

@Composable
fun SaayaDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissLabel: String = "Cancel",
    content: @Composable () -> Unit,
) {
    val colors = SaayaColors.current
    val typography = SaayaTypography.current
    val shape = RectangleShape

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .background(colors.surfaceVariant, shape)
                .border(BorderStroke(1.dp, colors.border), shape)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SaayaText(text = title, style = typography.title)
            content()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                SaayaButton(
                    onClick = onDismiss,
                    variant = SaayaButtonVariant.Ghost,
                    bracketed = true,
                    borderColor = colors.textMuted,
                ) {
                    SaayaText(dismissLabel, style = typography.label, color = colors.textMuted)
                }
                SaayaButton(
                    onClick = onConfirm,
                    bracketed = true,
                ) {
                    SaayaText(confirmLabel, style = typography.label, color = colors.onAccent)
                }
            }
        }
    }
}
