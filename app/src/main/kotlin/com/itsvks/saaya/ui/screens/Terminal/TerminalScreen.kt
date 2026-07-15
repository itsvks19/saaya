package com.itsvks.saaya.ui.screens.Terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itsvks.saaya.data.repository.SettingsRepository
import com.itsvks.saaya.service.terminal.SessionStatus
import com.itsvks.saaya.ui.components.SaayaButton
import com.itsvks.saaya.ui.components.SaayaButtonVariant
import com.itsvks.saaya.ui.components.SaayaText
import com.itsvks.saaya.ui.terminal.AccessoryAction
import com.itsvks.saaya.ui.terminal.SaayaHint
import com.itsvks.saaya.ui.terminal.SaayaKeyBindings
import com.itsvks.saaya.ui.terminal.CustomActionModifier
import com.itsvks.saaya.ui.terminal.GhosttyKey
import com.itsvks.saaya.ui.terminal.GhosttyKeyAction
import com.itsvks.saaya.ui.terminal.KeyboardAccessoryBar
import com.itsvks.saaya.ui.terminal.ModifierState
import com.itsvks.saaya.ui.terminal.TerminalAccessoryDispatcher
import com.itsvks.saaya.ui.terminal.TerminalAccessoryLayoutStore
import com.itsvks.saaya.ui.terminal.TerminalCanvas
import com.itsvks.saaya.ui.terminal.TerminalCustomAction
import com.itsvks.saaya.ui.terminal.TerminalCustomKeyGroup
import com.itsvks.saaya.ui.terminal.TerminalInputView
import com.itsvks.saaya.ui.terminal.TerminalSelection
import com.itsvks.saaya.ui.terminal.TerminalSelectionHandle
import com.itsvks.saaya.ui.terminal.TerminalSelectionState
import com.itsvks.saaya.ui.terminal.TerminalSpecialKey
import com.itsvks.saaya.ui.terminal.decodeCustomActionValue
import com.itsvks.saaya.ui.terminal.modifierStateForCustomAction
import com.itsvks.saaya.ui.terminal.toGhosttyKey
import com.itsvks.saaya.ui.theme.SaayaColors
import com.itsvks.saaya.ui.theme.SaayaTypography
import com.itsvks.saaya.ui.theme.GhosttyThemeRegistry
import com.itsvks.saaya.ui.theme.resolveActiveThemeName
import com.itsvks.saaya.ui.theme.toRgbIntArray
import com.itsvks.saaya.ui.theme.toTerminalPaletteBytes
import kotlinx.coroutines.awaitCancellation

private fun TerminalViewModel.dispatchTextWithModifierState(
    text: String,
    modifierState: ModifierState,
) {
    val mods = modifierState.terminalMods()
    for (char in text) {
        val ghosttyKey =
            when (char) {
                '\r',
                '\n' -> GhosttyKey.enter
                '\t' -> GhosttyKey.tab
                else -> char.toGhosttyKey()
            }
        if (ghosttyKey != null) {
            val codepoint =
                when (char) {
                    '\r',
                    '\n',
                    '\t' -> 0
                    else -> char.code
                }
            onHardwareKey(ghosttyKey, codepoint, mods, GhosttyKeyAction.Press)
            onHardwareKey(ghosttyKey, codepoint, mods, GhosttyKeyAction.Release)
        } else {
            onTextInput(modifierState.applyToText(char.toString()))
        }
    }
}

@Composable
private fun TerminalCustomActionsFab(
    groups: List<TerminalCustomKeyGroup>,
    onActionClick: (TerminalCustomAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SaayaColors.current
    val typography = SaayaTypography.current
    var expanded by remember { mutableStateOf(false) }
    var selectedGroupKey by remember { mutableStateOf<String?>(null) }
    val selectedGroup =
        remember(selectedGroupKey, groups) {
            groups.firstOrNull { it.keyLabel == selectedGroupKey }
        }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedVisibility(visible = expanded, enter = fadeIn(), exit = fadeOut()) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (selectedGroup == null) {
                    groups.forEach { group ->
                        SaayaButton(
                            onClick = {
                                if (group.actions.size == 1) {
                                    onActionClick(group.actions.first())
                                    expanded = false
                                    selectedGroupKey = null
                                } else {
                                    selectedGroupKey = group.keyLabel
                                }
                            },
                            variant = SaayaButtonVariant.Outlined,
                            bracketed = true,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            SaayaText(group.keyLabel, style = typography.label)
                        }
                    }
                } else {
                    selectedGroup.actions.forEach { action ->
                        SaayaButton(
                            onClick = {
                                onActionClick(action)
                                expanded = false
                                selectedGroupKey = null
                            },
                            variant = SaayaButtonVariant.Outlined,
                            bracketed = true,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            SaayaText(action.label, style = typography.label)
                        }
                    }
                    SaayaButton(
                        onClick = { selectedGroupKey = null },
                        variant = SaayaButtonVariant.Ghost,
                        bracketed = true,
                        borderColor = colors.textMuted,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        SaayaText("<", style = typography.label, color = colors.textMuted)
                    }
                }
            }
        }

        // TUI-style action toggle — square bracketed button instead of a
        // circular Material FAB. Reads like a macro/quick-key trigger.
        SaayaButton(
            onClick = {
                expanded = !expanded
                if (!expanded) {
                    selectedGroupKey = null
                }
            },
            variant = if (expanded) SaayaButtonVariant.Ghost else SaayaButtonVariant.Filled,
            bracketed = true,
            borderColor = if (expanded) colors.textMuted else null,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            SaayaText(
                if (expanded) "x" else "+",
                style = typography.label,
                color = if (expanded) colors.textMuted else colors.onAccent,
            )
        }
    }
}

/**
 * @param initialTabId when navigated to for a *specific* already-open tab (e.g. tapped from a
 * sessions list), pre-selects that tab instead of falling back to "last active / open a new one".
 */
@Composable
fun TerminalScreen(
    vm: TerminalViewModel,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialTabId: String? = null,
) {
    val sessionState by vm.sessionState.collectAsStateWithLifecycle()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val activeTabId by vm.activeTabId.collectAsStateWithLifecycle()
    val activeTab by vm.activeTab.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val colors = SaayaColors.current
    val typography = SaayaTypography.current
    val screenInsetsModifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing)
    var lastSessionStatus by remember { mutableStateOf<SessionStatus?>(null) }
    val settingsRepo = remember(context) { SettingsRepository.getInstance(context) }
    val currentTheme by settingsRepo.themeName.collectAsStateWithLifecycle()
    val themeMode by settingsRepo.themeMode.collectAsStateWithLifecycle()
    val lightThemeName by settingsRepo.lightThemeName.collectAsStateWithLifecycle()
    val resolvedThemeName = resolveActiveThemeName(
        themeMode = themeMode,
        darkThemeName = currentTheme,
        lightThemeName = lightThemeName,
    )
    val tabMode by settingsRepo.terminalTabMode.collectAsStateWithLifecycle()
    val currentAccessoryLayoutIds by settingsRepo.accessoryLayoutIds.collectAsStateWithLifecycle()
    val useSingleRowAccessoryBar by settingsRepo.accessoryBarSingleRow.collectAsStateWithLifecycle()
    val currentTerminalCustomKeyGroups by
        settingsRepo.terminalCustomKeyGroups.collectAsStateWithLifecycle()
    val settingsFontSize by settingsRepo.terminalFontSize.collectAsStateWithLifecycle()

    val accessoryLayout =
        remember(currentAccessoryLayoutIds) {
            TerminalAccessoryLayoutStore.resolveSelectedLayout(currentAccessoryLayoutIds)
        }
    val ghosttyTheme =
        remember(context, resolvedThemeName) { GhosttyThemeRegistry.getTheme(context, resolvedThemeName) }
    val isDarkTheme = (ghosttyTheme?.background ?: colors.background).luminance() < 0.5f
    var selection by remember { mutableStateOf<TerminalSelection?>(null) }
    var selectionState by remember { mutableStateOf<TerminalSelectionState?>(null) }
    var showTabSheet by remember { mutableStateOf(false) }
    var showGlobalTabManager by remember { mutableStateOf(false) }
    var hasSeenTabs by remember { mutableStateOf(false) }
    var focusedTabIndex by remember { mutableStateOf(0) }
    var terminalFontSizeSp by remember {
        mutableStateOf(
            settingsFontSize.coerceIn(
                SettingsRepository.MIN_TERMINAL_FONT_SIZE,
                SettingsRepository.MAX_TERMINAL_FONT_SIZE,
            ),
        )
    }
    LaunchedEffect(settingsFontSize) {
        terminalFontSizeSp =
            settingsFontSize.coerceIn(
                SettingsRepository.MIN_TERMINAL_FONT_SIZE,
                SettingsRepository.MAX_TERMINAL_FONT_SIZE,
            )
    }
    val chuchuKeys =
        remember(vm, tabMode) {
            val isStrip = tabMode == TerminalTabMode.Strip
            SaayaKeyBindings(
                hints =
                    listOf(
                        SaayaHint(key = "t", description = if (isStrip) "tab manager" else "tabs"),
                        SaayaHint(key = "n", description = "new tab"),
                    ),
                handlers =
                    mapOf(
                        't' to {
                            if (isStrip) {
                                showGlobalTabManager = true
                            } else {
                                showTabSheet = true
                            }
                        },
                        'n' to
                            {
                                vm.duplicateActiveTab()
                                showTabSheet = false
                            },
                    ),
            )
        }

    LaunchedEffect(terminalFontSizeSp) {
        settingsRepo.setTerminalFontSize(terminalFontSizeSp)
    }

    // Pre-select a specific already-open tab if navigated here for one (e.g. tapped from a
    // sessions list). Otherwise fall back to whatever's active, or open a fresh local shell tab.
    LaunchedEffect(initialTabId) {
        if (initialTabId != null) {
            vm.selectTab(initialTabId)
            return@LaunchedEffect
        }
        if (vm.selectAnyExistingTab() == null) {
            vm.openTab()
        }
    }

    val openNewTab: () -> Unit = { vm.duplicateActiveTab() ?: vm.openTab() }

    LaunchedEffect(tabs.isNotEmpty()) {
        if (tabs.isNotEmpty()) {
            hasSeenTabs = true
        } else if (hasSeenTabs) {
            onBack()
        }
    }

    LaunchedEffect(showTabSheet, tabs, activeTabId) {
        if (!showTabSheet || tabs.isEmpty()) return@LaunchedEffect
        val activeIndex = tabs.indexOfFirst { it.id == activeTabId }
        focusedTabIndex =
            if (activeIndex >= 0) activeIndex else focusedTabIndex.coerceIn(0, tabs.lastIndex)
    }

    LaunchedEffect(sessionState.status, sessionState.error) {
        val previous = lastSessionStatus
        lastSessionStatus = sessionState.status
        if (sessionState.status == SessionStatus.Error && previous != SessionStatus.Error) {
            val message = sessionState.error ?: "Connection failed"
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    when (sessionState.status) {
        SessionStatus.Disconnected,
        SessionStatus.Error -> {
            if (tabMode == TerminalTabMode.Strip) {
                Column(modifier = screenInsetsModifier.fillMaxSize()) {
                    TerminalTabStrip(
                        tabs = tabs,
                        activeTabId = activeTabId,
                        onTabSelected = { id -> vm.selectTab(id) },
                        onAddTab = openNewTab,
                        onOpenManager = { showGlobalTabManager = true },
                    )
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val errorMessage = sessionState.error
                        if (errorMessage != null) {
                            TerminalRecoveryActions(
                                message = errorMessage,
                                onReconnect = vm::reconnect,
                            )
                        } else if (tabs.isEmpty()) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                SaayaText(
                                    "no terminal sessions",
                                    style = typography.body,
                                    color = colors.textMuted,
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                SaayaButton(
                                    onClick = openNewTab,
                                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                    variant = SaayaButtonVariant.Outlined,
                                    bracketed = true,
                                ) {
                                    SaayaText(
                                        "+ new tab",
                                        style = typography.label,
                                        color = colors.accent,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = screenInsetsModifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val errorMessage = sessionState.error
                    if (errorMessage != null) {
                        TerminalRecoveryActions(
                            message = errorMessage,
                            onReconnect = vm::reconnect,
                        )
                    }
                }
            }
        }

        SessionStatus.Connecting -> {
            val label = activeTab?.spec?.tabLabel?.let { "$it..." } ?: "..."
            if (tabMode == TerminalTabMode.Strip) {
                Column(modifier = screenInsetsModifier.fillMaxSize()) {
                    TerminalTabStrip(
                        tabs = tabs,
                        activeTabId = activeTabId,
                        onTabSelected = { id -> vm.selectTab(id) },
                        onAddTab = openNewTab,
                        onOpenManager = { showGlobalTabManager = true },
                    )
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        SaayaText("Connecting to $label", style = typography.body)
                    }
                }
            } else {
                Column(
                    modifier = screenInsetsModifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    SaayaText("Connecting to $label", style = typography.body)
                }
            }
        }

        SessionStatus.Connected,
        SessionStatus.Reconnecting -> {
            val isReconnecting = sessionState.status == SessionStatus.Reconnecting
            val snapshot = sessionState.snapshot
            if (snapshot != null) {
                var modifierState by remember { mutableStateOf(ModifierState()) }
                val inputViewRef = remember { mutableStateOf<TerminalInputView?>(null) }
                var menuSize by remember { mutableStateOf(IntSize.Zero) }
                val clipboard = remember {
                    context.getSystemService(ClipboardManager::class.java)
                }
                LaunchedEffect(sessionState.handle, activeTabId) {
                    selection = null
                    selectionState = null
                    menuSize = IntSize.Zero
                }

                fun pasteClipboard(): Boolean {
                    val clip = clipboard?.primaryClip
                    if (clip == null || clip.itemCount == 0) {
                        return false
                    }
                    val text = clip.getItemAt(0).coerceToText(context).toString()
                    if (text.isNotEmpty()) {
                        vm.onPasteText(modifierState.applyToText(text))
                        selection = null
                        selectionState = null
                        return true
                    }
                    return false
                }

                Box(modifier = screenInsetsModifier.fillMaxSize()) {
                    LaunchedEffect(ghosttyTheme, colors, isDarkTheme) {
                        vm.onColorSchemeChanged(isDarkTheme)
                        vm.onDefaultColorsChanged(
                            fg =
                                ghosttyTheme?.foreground?.toRgbIntArray()
                                    ?: colors.textPrimary.toRgbIntArray(),
                            bg =
                                ghosttyTheme?.background?.toRgbIntArray()
                                    ?: colors.background.toRgbIntArray(),
                            cursor =
                                ghosttyTheme?.cursorColor?.toRgbIntArray()
                                    ?: colors.accent.toRgbIntArray(),
                            palette = ghosttyTheme?.toTerminalPaletteBytes(),
                        )
                    }

                    LaunchedEffect(sessionState.bellCount) {
                        if (sessionState.bellCount > 0) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }

                    val pwdText = sessionState.pwd?.takeIf { it.isNotBlank() }
                    val inputMethodManager = remember {
                        context.getSystemService(InputMethodManager::class.java)
                    }
                    val requestInputFocus: () -> Unit = {
                        inputViewRef.value?.let { view -> view.showKeyboard(inputMethodManager) }
                    }
                    var hasClipboardText by remember { mutableStateOf(false) }
                    LaunchedEffect(clipboard) {
                        fun check() {
                            hasClipboardText =
                                try {
                                    clipboard?.hasPrimaryClip() == true &&
                                        clipboard!!.primaryClip?.getItemAt(0)?.text?.isNotEmpty() ==
                                            true
                                } catch (_: SecurityException) {
                                    false
                                }
                        }
                        check()
                        val listener = ClipboardManager.OnPrimaryClipChangedListener { check() }
                        clipboard?.addPrimaryClipChangedListener(listener)
                        try {
                            awaitCancellation()
                        } finally {
                            clipboard?.removePrimaryClipChangedListener(listener)
                        }
                    }

                    fun dispatchAccessoryAction(action: AccessoryAction) {
                        if (
                            action is AccessoryAction.SendText && chuchuKeys.handleText(action.text)
                        ) {
                            return
                        }
                        if (chuchuKeys.isPrefixActive) {
                            chuchuKeys.reset()
                        }
                        val currentModifierState = modifierState
                        val result =
                            TerminalAccessoryDispatcher.dispatch(action, currentModifierState)
                        modifierState = result.modifierState

                        if (result.suppressImeInput) {
                            inputViewRef.value?.armInputSuppression(action.toString())
                        }

                        result.specialKey?.let { key ->
                            vm.onSpecialKeyInput(key, currentModifierState.terminalMods())
                        }

                        result.text?.let { text -> vm.onTextInput(text) }

                        if (result.shouldPaste) {
                            pasteClipboard()
                        }
                    }

                    fun copySelection() {
                        val text = selectionState?.text ?: return
                        clipboard?.setPrimaryClip(ClipData.newPlainText("terminal selection", text))
                        Toast.makeText(context, "Copied selection", Toast.LENGTH_SHORT).show()
                        selection = null
                        selectionState = null
                    }

                    LaunchedEffect(Unit) {
                        requestInputFocus()
                        vm.onFocusChanged(true)
                    }
                    Column(
                        modifier =
                            Modifier.fillMaxSize()
                                .blur(
                                    if (showTabSheet || showGlobalTabManager) 10.dp
                                    else 0.dp
                                )
                                .imePadding()
                    ) {
                        // Tab strip (strip mode only — always visible even with zero tabs)
                        if (tabMode == TerminalTabMode.Strip) {
                            TerminalTabStrip(
                                tabs = tabs,
                                activeTabId = activeTabId,
                                onTabSelected = { id ->
                                    vm.selectTab(id)
                                },
                                onAddTab = openNewTab,
                                onOpenManager = {
                                    showGlobalTabManager = true
                                },
                            )
                        }

                        // Empty state in strip mode when all tabs are closed
                        if (tabMode == TerminalTabMode.Strip && tabs.isEmpty()) {
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    SaayaText(
                                        "no terminal sessions",
                                        style = typography.body,
                                        color = colors.textMuted,
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    SaayaButton(
                                        onClick = openNewTab,
                                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                        variant = SaayaButtonVariant.Outlined,
                                        bracketed = true,
                                    ) {
                                        SaayaText(
                                            "+ new tab",
                                            style = typography.label,
                                            color = colors.accent,
                                        )
                                    }
                                }
                            }
                        } else {
                            Box(modifier = Modifier.weight(1f)) {
                                TerminalCanvas(
                                    snapshot = snapshot,
                                    fontSizeSp = terminalFontSizeSp,
                                    cursorColor =
                                        ghosttyTheme?.cursorColor
                                            ?: Color.White.copy(alpha = 0.28f),
                                    cursorTextColor = ghosttyTheme?.cursorText,
                                    selectionBackgroundColor =
                                        ghosttyTheme?.selectionBackground
                                            ?: colors.accent.copy(alpha = 0.45f),
                                    selectionForegroundColor =
                                        ghosttyTheme?.selectionForeground ?: colors.onAccent,
                                    selection = selection,
                                    onSelectionChange = { selection = it },
                                    terminalHandle = sessionState.handle,
                                    modifier = Modifier.fillMaxSize(),
                                    onResize = vm::onCanvasSizeChanged,
                                    onTap = requestInputFocus,
                                    onPrimaryClick = vm::onPrimaryMouseClick,
                                    onAppSelectionDrag = vm::onAppSelectionDrag,
                                    onScroll = vm::onScroll,
                                    onZoom = { zoomFactor ->
                                        terminalFontSizeSp =
                                            (terminalFontSizeSp * zoomFactor)
                                                .coerceIn(
                                                    SettingsRepository.MIN_TERMINAL_FONT_SIZE,
                                                    SettingsRepository.MAX_TERMINAL_FONT_SIZE,
                                                )
                                    },
                                    onSelectionChanged = { state -> selectionState = state },
                                )

                                Row(
                                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (isReconnecting) {
                                        SaayaText(
                                            text =
                                                "Reconnecting${sessionState.reconnectAttempt.takeIf { it > 0 }?.let { " ($it)" } ?: ""}",
                                            style = typography.labelSmall,
                                            color = colors.error,
                                        )
                                    }
                                    if (pwdText != null) {
                                        SaayaText(
                                            text = pwdText,
                                            style = typography.labelSmall,
                                            color = colors.textPrimary.copy(alpha = 0.7f),
                                        )
                                    }
                                }

                                val selState = selectionState
                                if (selState != null) {
                                    val sel = selection
                                    val isAnchorStart = sel != null && sel.anchorIndex <= sel.focusIndex
                                    TerminalSelectionHandle(
                                        tipX = selState.startOffset.x,
                                        tipY = selState.startOffset.y + selState.cellHeightPx / 2f,
                                        color = colors.accent,
                                        borderColor = colors.background,
                                        cellWidthPx = selState.cellWidthPx,
                                        cellHeightPx = selState.cellHeightPx,
                                        cols = selState.cols,
                                        startCellProvider = {
                                            val s = selection
                                            if (s != null) minOf(s.anchorIndex, s.focusIndex) else 0
                                        },
                                        onDragToCell = { newCell ->
                                            selection = selection?.withStart(newCell, updateAnchor = isAnchorStart)
                                        },
                                    )
                                    TerminalSelectionHandle(
                                        tipX = selState.endOffset.x,
                                        tipY = selState.endOffset.y - selState.cellHeightPx / 2f,
                                        color = colors.accent,
                                        borderColor = colors.background,
                                        cellWidthPx = selState.cellWidthPx,
                                        cellHeightPx = selState.cellHeightPx,
                                        cols = selState.cols,
                                        startCellProvider = {
                                            val s = selection
                                            if (s != null) maxOf(s.anchorIndex, s.focusIndex) else 0
                                        },
                                        onDragToCell = { newCell ->
                                            selection = selection?.withEnd(newCell, updateAnchor = !isAnchorStart)
                                        },
                                    )

                                    val menuGapPx = with(density) { 8.dp.toPx() }
                                    val selLeft = selState.boundsLeft
                                    val selRight = selState.boundsRight
                                    val selTop = selState.boundsTop
                                    val selBottom = selState.boundsBottom
                                    val centerX = (selLeft + selRight) / 2f
                                    val menuWidth = menuSize.width.coerceAtLeast(1)
                                    val menuHeight = menuSize.height.coerceAtLeast(1)
                                    val maxMenuX = (selState.canvasWidthPx - menuWidth).coerceAtLeast(0)
                                    val menuX = (centerX - menuWidth / 2f).toInt().coerceIn(0, maxMenuX)
                                    val aboveY = (selTop - menuHeight - menuGapPx).toInt()
                                    val belowY = (selBottom + menuGapPx).toInt()
                                    val maxMenuY = (selState.canvasHeightPx - menuHeight).coerceAtLeast(0)
                                    val menuY = if (aboveY >= 0) aboveY else belowY.coerceIn(0, maxMenuY)
                                    Row(
                                        modifier =
                                            Modifier.offset { IntOffset(menuX, menuY) }
                                                .onGloballyPositioned { menuSize = it.size }
                                                .background(colors.background)
                                                .border(1.dp, colors.border)
                                                .padding(horizontal = 4.dp, vertical = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (!selState.text.isNullOrEmpty()) {
                                            SaayaButton(
                                                onClick = ::copySelection,
                                                variant = SaayaButtonVariant.Ghost,
                                                bracketed = true,
                                                borderColor = colors.textMuted,
                                                contentPadding =
                                                    PaddingValues(
                                                        horizontal = 12.dp,
                                                        vertical = 6.dp,
                                                    ),
                                            ) {
                                                SaayaText(
                                                    "copy",
                                                    style = typography.label,
                                                    color = colors.textMuted,
                                                )
                                            }
                                        }
                                        if (hasClipboardText) {
                                            SaayaButton(
                                                onClick = { pasteClipboard() },
                                                variant = SaayaButtonVariant.Ghost,
                                                bracketed = true,
                                                borderColor = colors.textMuted,
                                                contentPadding =
                                                    PaddingValues(
                                                        horizontal = 12.dp,
                                                        vertical = 6.dp,
                                                    ),
                                            ) {
                                                SaayaText(
                                                    "paste",
                                                    style = typography.label,
                                                    color = colors.textMuted,
                                                )
                                            }
                                        }
                                    }
                                }

                                AndroidView(
                                    modifier =
                                        Modifier.align(Alignment.BottomStart).size(1.dp).alpha(0f),
                                    factory = { viewContext ->
                                        TerminalInputView(viewContext)
                                            .apply {
                                                onTerminalText = { text ->
                                                    if (!chuchuKeys.handleText(text)) {
                                                        vm.dispatchTextWithModifierState(
                                                            text,
                                                            modifierState,
                                                        )
                                                    }
                                                }
                                                onTerminalKey = { key, codepoint, mods, action, charCode ->
                                                    var shouldForwardToTerminal = true
                                                    val overlayOpen = showTabSheet || showGlobalTabManager
                                                    val overlayTabs = tabs
                                                    if (
                                                        overlayOpen &&
                                                            overlayTabs.isEmpty() &&
                                                            action == GhosttyKeyAction.Press &&
                                                            key == TerminalSpecialKey.Escape.engineKey
                                                    ) {
                                                        showTabSheet = false
                                                        showGlobalTabManager = false
                                                        shouldForwardToTerminal = false
                                                    } else if (overlayOpen && overlayTabs.isNotEmpty()) {
                                                        var consumedByTabSwitcher = true
                                                        val isPress =
                                                            action == GhosttyKeyAction.Press
                                                        if (isPress && chuchuKeys.isPrefixActive) {
                                                            when (
                                                                codepoint.toChar().lowercaseChar()
                                                            ) {
                                                                'n' -> {
                                                                    vm.duplicateActiveTab()
                                                                    showTabSheet = false
                                                                    showGlobalTabManager = false
                                                                }
                                                                't' -> {
                                                                    if (tabMode == TerminalTabMode.Strip) {
                                                                        showGlobalTabManager = true
                                                                    } else {
                                                                        showTabSheet = true
                                                                    }
                                                                }
                                                                else -> {}
                                                            }
                                                            chuchuKeys.reset()
                                                            shouldForwardToTerminal = false
                                                            consumedByTabSwitcher = true
                                                        }
                                                        if (isPress) {
                                                            when (key) {
                                                                TerminalSpecialKey.Left.engineKey,
                                                                TerminalSpecialKey.Up.engineKey ->
                                                                    focusedTabIndex =
                                                                        (focusedTabIndex - 1).mod(
                                                                            overlayTabs.size
                                                                        )

                                                                TerminalSpecialKey.Right.engineKey,
                                                                TerminalSpecialKey.Down.engineKey ->
                                                                    focusedTabIndex =
                                                                        (focusedTabIndex + 1).mod(
                                                                            overlayTabs.size
                                                                        )

                                                                TerminalSpecialKey.Enter
                                                                    .engineKey -> {
                                                                    overlayTabs
                                                                        .getOrNull(focusedTabIndex)
                                                                        ?.let {
                                                                            vm.selectTab(it.id)
                                                                            showTabSheet = false
                                                                            showGlobalTabManager = false
                                                                        }
                                                                }

                                                                TerminalSpecialKey.Escape
                                                                    .engineKey -> {
                                                                    showTabSheet = false
                                                                    showGlobalTabManager = false
                                                                }

                                                                else ->
                                                                    consumedByTabSwitcher = false
                                                            }
                                                        }
                                                        if (consumedByTabSwitcher) {
                                                            shouldForwardToTerminal = false
                                                        }
                                                    }
                                                    if (shouldForwardToTerminal) {
                                                        val mergedMods =
                                                            mods or modifierState.terminalMods()
                                                        vm.onHardwareKey(
                                                            key,
                                                            codepoint,
                                                            mergedMods,
                                                            action,
                                                            charCode,
                                                        )
                                                    }
                                                }
                                                setOnFocusChangeListener { _, hasFocus ->
                                                    vm.onFocusChanged(hasFocus)
                                                    if (hasFocus) {
                                                        showKeyboard(inputMethodManager)
                                                    }
                                                }
                                            }
                                            .also { view -> inputViewRef.value = view }
                                    },
                                    update = { view ->
                                        if (inputViewRef.value == null) {
                                            inputViewRef.value = view
                                        }
                                    },
                                )

                                if (currentTerminalCustomKeyGroups.isNotEmpty()) {
                                    TerminalCustomActionsFab(
                                        groups = currentTerminalCustomKeyGroups,
                                        onActionClick = { action ->
                                            val decoded = decodeCustomActionValue(action.payload)
                                            val rawText =
                                                decoded.text +
                                                    if (
                                                        CustomActionModifier.Enter in
                                                            decoded.modifiers
                                                    )
                                                        "\n"
                                                    else ""
                                            val actionModifierState =
                                                modifierStateForCustomAction(decoded.modifiers)
                                            vm.dispatchTextWithModifierState(
                                                rawText,
                                                actionModifierState,
                                            )
                                            requestInputFocus()
                                        },
                                        modifier =
                                            Modifier.align(Alignment.BottomEnd)
                                                .padding(end = 14.dp, bottom = 12.dp),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        AnimatedVisibility(
                            visible = chuchuKeys.isPrefixActive,
                            enter = fadeIn(),
                            exit = fadeOut(),
                        ) {
                            Row(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                        .background(colors.surface)
                                        .border(1.dp, colors.border)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SaayaText(
                                    "⌘ key",
                                    style = typography.label,
                                    color = colors.accent,
                                )
                                chuchuKeys.hints().forEach { hint ->
                                    SaayaText(
                                        "${hint.key}: ${hint.description}",
                                        style = typography.labelSmall,
                                        color = colors.textSecondary,
                                    )
                                }
                            }
                        }
                        KeyboardAccessoryBar(
                            entries = accessoryLayout,
                            modifierState = modifierState,
                            onAction = ::dispatchAccessoryAction,
                            onSettings = onOpenSettings,
                            onChuchuKey = {
                                chuchuKeys.togglePrefix()
                                requestInputFocus()
                            },
                            chuchuKeyActive = chuchuKeys.isPrefixActive,
                            onOpenFiles = null,
                            useSingleRow = useSingleRowAccessoryBar,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                }

                if (showTabSheet) {
                    val paletteAccessoryAction: (AccessoryAction) -> Unit = { action ->
                        if (
                            !(action is AccessoryAction.SendText &&
                                chuchuKeys.handleText(action.text))
                        ) {
                            if (chuchuKeys.isPrefixActive) {
                                chuchuKeys.reset()
                            }
                            val preDispatchModifierState = modifierState
                            val result =
                                TerminalAccessoryDispatcher.dispatch(action, preDispatchModifierState)
                            modifierState = result.modifierState

                            // Mirror main-handler IME suppression
                            if (result.suppressImeInput) {
                                inputViewRef.value?.armInputSuppression(action.toString())
                            }

                            when (result.specialKey) {
                                TerminalSpecialKey.Left,
                                TerminalSpecialKey.Up -> {
                                    if (tabs.isNotEmpty())
                                        focusedTabIndex =
                                            (focusedTabIndex - 1).mod(tabs.size)
                                }
                                TerminalSpecialKey.Right,
                                TerminalSpecialKey.Down -> {
                                    if (tabs.isNotEmpty())
                                        focusedTabIndex =
                                            (focusedTabIndex + 1).mod(tabs.size)
                                }
                                TerminalSpecialKey.Enter -> {
                                    tabs.getOrNull(focusedTabIndex)?.let {
                                        vm.selectTab(it.id)
                                        showTabSheet = false
                                    }
                                }
                                TerminalSpecialKey.Escape -> {
                                    showTabSheet = false
                                }
                                else -> {
                                    result.specialKey?.let { key ->
                                        vm.onSpecialKeyInput(
                                            key,
                                            preDispatchModifierState.terminalMods(),
                                        )
                                    }
                                    result.text?.let { text ->
                                        if (!chuchuKeys.handleText(text)) {
                                            vm.onTextInput(text)
                                        }
                                    }
                                }
                            }

                            // Preserve sticky modifiers: paste applies active modifiers
                            // but does not clear them.
                            if (result.shouldPaste) {
                                pasteClipboard()
                            }
                        }
                    }
                    CommandPalette(
                        tabs = tabs,
                        activeTabId = activeTabId,
                        focusedTabIndex = focusedTabIndex,
                        onFocusedTabIndexChange = { focusedTabIndex = it },
                        accessoryEntries = accessoryLayout,
                        accessoryModifierState = modifierState,
                        onAccessoryAction = paletteAccessoryAction,
                        onChuchuKey = { chuchuKeys.togglePrefix() },
                        chuchuKeyActive = chuchuKeys.isPrefixActive,
                        onOpenSettings = onOpenSettings,
                        useSingleRowAccessoryBar = useSingleRowAccessoryBar,
                        onSelectTab = {
                            vm.selectTab(it)
                            showTabSheet = false
                        },
                        onCloseTab = vm::closeTab,
                        onAddTab = {
                            vm.duplicateActiveTab()
                            showTabSheet = false
                        },
                        onDismiss = { showTabSheet = false },
                    )
                }

            } else {
                if (tabMode == TerminalTabMode.Strip) {
                    Column(modifier = screenInsetsModifier.fillMaxSize()) {
                        TerminalTabStrip(
                            tabs = tabs,
                            activeTabId = activeTabId,
                            onTabSelected = { id -> vm.selectTab(id) },
                            onAddTab = openNewTab,
                            onOpenManager = { showGlobalTabManager = true },
                        )
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            val tabForMessage = activeTab?.spec?.tabLabel?.let { " $it" } ?: ""
                            val message =
                                if (isReconnecting) {
                                    "Reconnecting to${tabForMessage}..."
                                } else {
                                    "Preparing terminal..."
                                }
                            SaayaText(message, style = typography.body)
                        }
                    }
                } else {
                    Column(
                        modifier = screenInsetsModifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val tabForMessage = activeTab?.spec?.tabLabel?.let { " $it" } ?: ""
                        val message =
                            if (isReconnecting) {
                                "Reconnecting to${tabForMessage}..."
                            } else {
                                "Preparing terminal..."
                            }
                        SaayaText(message, style = typography.body)
                    }
                }
            }
        }
    }

    BackHandler(enabled = showGlobalTabManager) { showGlobalTabManager = false }

    // Strip mode overlays — hoisted outside the when block so they are
    // available from disconnected, error, connecting, and connected states.
    if (tabMode == TerminalTabMode.Strip) {
        TerminalTabManager(
            visible = showGlobalTabManager,
            tabs = tabs,
            activeTabId = activeTabId,
            focusedTabIndex = focusedTabIndex,
            onFocusedTabIndexChange = { focusedTabIndex = it },
            onSelectTab = { id ->
                vm.selectTab(id)
                showGlobalTabManager = false
            },
            onCloseTab = { id ->
                vm.closeTab(id)
            },
            onDuplicateTab = { id ->
                vm.duplicateTab(id)
            },
            onAddTab = openNewTab,
            onDismiss = { showGlobalTabManager = false },
        )
    }
}

@Composable
private fun TerminalRecoveryActions(
    message: String,
    onReconnect: () -> Unit,
) {
    val colors = SaayaColors.current
    val typography = SaayaTypography.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        SaayaText(message, color = colors.error, style = typography.body)
        Spacer(modifier = Modifier.height(16.dp))
        SaayaButton(
            onClick = onReconnect,
            modifier = Modifier.fillMaxWidth(),
            variant = SaayaButtonVariant.Filled,
        ) {
            SaayaText("Retry", style = typography.label, color = colors.onAccent)
        }
    }
}
