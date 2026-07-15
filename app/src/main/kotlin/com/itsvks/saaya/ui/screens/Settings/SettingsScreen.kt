package com.itsvks.saaya.ui.screens.Settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.itsvks.saaya.ui.components.SaayaButton
import com.itsvks.saaya.ui.components.SaayaButtonVariant
import com.itsvks.saaya.ui.components.SaayaSwitch
import com.itsvks.saaya.ui.components.SaayaText
import com.itsvks.saaya.ui.screens.Terminal.TerminalTabMode
import com.itsvks.saaya.ui.terminal.TerminalCustomKeyGroup
import com.itsvks.saaya.ui.theme.SaayaColors
import com.itsvks.saaya.ui.theme.SaayaTypography
import com.itsvks.saaya.ui.theme.ThemeMode

enum class SettingsCategory(val label: String) {
    General("general"),
    Terminal("terminal"),
}

@Composable
fun SettingsScreen(
    currentTheme: String,
    currentFont: String,
    appLockEnabled: Boolean,
    currentAccessoryLayoutIds: List<String>,
    accessoryBarSingleRow: Boolean,
    currentTerminalCustomKeyGroups: List<TerminalCustomKeyGroup>,
    currentTabMode: TerminalTabMode = TerminalTabMode.Classic,
    onTabModeChanged: (TerminalTabMode) -> Unit = {},
    themeMode: ThemeMode,
    lightThemeName: String,
    onThemeSelected: (String) -> Unit,
    onThemeModeChanged: (ThemeMode) -> Unit,
    onLightThemeSelected: (String) -> Unit,
    onFontSelected: (String) -> Unit,
    onAppLockEnabledChanged: (Boolean) -> Unit,
    onAccessoryLayoutChanged: (List<String>) -> Unit,
    onAccessoryBarSingleRowChanged: (Boolean) -> Unit,
    currentTerminalFontSize: Float = 14f,
    onTerminalFontSizeChanged: (Float) -> Unit = {},
    onTerminalCustomActionsChanged: (List<TerminalCustomKeyGroup>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SaayaColors.current
    val typography = SaayaTypography.current
    var selectedCategory by remember { mutableStateOf(SettingsCategory.General) }
    var showAccessoryEditor by remember { mutableStateOf(false) }
    var showCustomActionEditor by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        when {
            showCustomActionEditor -> showCustomActionEditor = false
            showAccessoryEditor -> showAccessoryEditor = false
            else -> onBack()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SaayaText("$ ", style = typography.headline, color = colors.textMuted)
                        SaayaText("settings", style = typography.headline)
                    }
                    SaayaButton(
                        onClick = onBack,
                        variant = SaayaButtonVariant.Ghost,
                        bracketed = true,
                        borderColor = colors.textMuted,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        SaayaText("x", style = typography.label, color = colors.textMuted)
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SettingsCategory.entries.forEach { category ->
                        val isSelected = category == selectedCategory
                        SaayaButton(
                            onClick = { selectedCategory = category },
                            variant = SaayaButtonVariant.Outlined,
                            borderColor = if (isSelected) colors.accent else colors.border,
                            backgroundColor = if (isSelected) colors.accent.copy(alpha = 0.12f) else null,
                            modifier = Modifier.weight(1f),
                        ) {
                            SaayaText(
                                category.label,
                                style = typography.label,
                                color = if (isSelected) colors.accent else colors.textSecondary,
                            )
                        }
                    }
                }
            }

            item {
                when (selectedCategory) {
                    SettingsCategory.General -> GeneralSettings(
                        currentTheme = currentTheme,
                        currentFont = currentFont,
                        onThemeSelected = onThemeSelected,
                        onThemeModeChanged = onThemeModeChanged,
                        themeMode = themeMode,
                        lightThemeName = lightThemeName,
                        onLightThemeSelected = onLightThemeSelected,
                        onFontSelected = onFontSelected,
                        appLockEnabled = appLockEnabled,
                        onAppLockEnabledChanged = onAppLockEnabledChanged,
                    )
                    SettingsCategory.Terminal -> TerminalSettings(
                        currentAccessoryLayoutIds = currentAccessoryLayoutIds,
                        onEditAccessoryLayout = { showAccessoryEditor = true },
                        accessoryBarSingleRow = accessoryBarSingleRow,
                        onAccessoryBarSingleRowChanged = onAccessoryBarSingleRowChanged,
                        currentTerminalFontSize = currentTerminalFontSize,
                        onTerminalFontSizeChanged = onTerminalFontSizeChanged,
                        currentTerminalCustomKeyGroups = currentTerminalCustomKeyGroups,
                        onEditCustomActions = { showCustomActionEditor = true },
                        currentTabMode = currentTabMode,
                        onTabModeChanged = onTabModeChanged,
                    )
                }
            }
        }

        AccessoryLayoutEditorSheet(
            visible = showAccessoryEditor,
            selectedIds = currentAccessoryLayoutIds,
            onSave = {
                onAccessoryLayoutChanged(it)
                showAccessoryEditor = false
            },
            onDismiss = { showAccessoryEditor = false },
        )

        TerminalCustomActionsEditorSheet(
            visible = showCustomActionEditor,
            initialGroups = currentTerminalCustomKeyGroups,
            onSave = onTerminalCustomActionsChanged,
            onDismiss = { showCustomActionEditor = false },
        )
    }
}

@Composable
private fun GeneralSettings(
    currentTheme: String,
    currentFont: String,
    onThemeSelected: (String) -> Unit,
    onThemeModeChanged: (ThemeMode) -> Unit,
    themeMode: ThemeMode,
    lightThemeName: String,
    onLightThemeSelected: (String) -> Unit,
    onFontSelected: (String) -> Unit,
    appLockEnabled: Boolean,
    onAppLockEnabledChanged: (Boolean) -> Unit,
) {
    val typography = SaayaTypography.current
    val colors = SaayaColors.current
    ThemeSelectorSection(
        darkThemeName = currentTheme,
        onDarkThemeSelected = onThemeSelected,
        lightThemeName = lightThemeName,
        onLightThemeSelected = onLightThemeSelected,
        themeMode = themeMode,
        onThemeModeChanged = onThemeModeChanged,
    )
    Spacer(modifier = Modifier.height(16.dp))
    FontSelectorSection(
        currentFont = currentFont,
        onFontSelected = onFontSelected,
    )
    Spacer(modifier = Modifier.height(16.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        SaayaText("── ", style = typography.labelSmall, color = colors.textMuted)
        SaayaText("SECURITY", style = typography.labelSmall, color = colors.textMuted)
        SaayaText(" ", style = typography.labelSmall, color = colors.textMuted)
        Box(modifier = Modifier.height(1.dp).background(colors.textMuted).fillMaxWidth())
    }
    Spacer(modifier = Modifier.height(12.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SaayaText("lock app on open", style = typography.label)
        SaayaSwitch(checked = appLockEnabled, onCheckedChange = onAppLockEnabledChanged)
    }
    Spacer(modifier = Modifier.height(4.dp))
    SaayaText("use biometrics or device PIN/pattern.", style = typography.bodySmall, color = colors.textMuted)
}
