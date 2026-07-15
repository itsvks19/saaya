package com.itsvks.saaya.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.itsvks.saaya.data.repository.SettingsRepository
import com.itsvks.saaya.ui.components.SaayaProgressIndicator
import com.itsvks.saaya.ui.components.SaayaText
import com.itsvks.saaya.ui.screens.Settings.SettingsScreen
import com.itsvks.saaya.ui.screens.Setup.SetupScreen
import com.itsvks.saaya.ui.screens.Setup.SetupViewModel
import com.itsvks.saaya.ui.screens.Terminal.TerminalScreen
import com.itsvks.saaya.ui.screens.Terminal.TerminalViewModel
import com.itsvks.saaya.ui.screens.sessions.TerminalSessionsScreen
import com.itsvks.saaya.ui.screens.sessions.TerminalSessionsViewModel
import com.itsvks.saaya.ui.security.VerificationResult
import com.itsvks.saaya.ui.security.requireUserVerification
import com.itsvks.saaya.ui.theme.SaayaColors
import org.koin.compose.viewmodel.koinViewModel

// Pure local-shell terminal app. Sessions is the home screen (list of open local proot tabs);
// Terminal is reached by opening one of them, or starting a new one. Terminal also closes
// itself when its last tab disappears (see TerminalScreen's own LaunchedEffect for that), which
// is exactly why Sessions needs to exist as a real "underneath" route -- Terminal alone as the
// sole destination would leave the back stack empty with nothing to fall back to.
private data object Sessions
private data object Settings
private data class Terminal(val tabId: String? = null)
private data object Setup

@Composable
fun AppNavDisplay() {
    val setupVM: SetupViewModel = koinViewModel()
    val setupUiState by setupVM.uiState.collectAsStateWithLifecycle()

    // Plain `remember` (not saveable) so this stays in sync with `backStack`, which also
    // can't survive process death without a custom Saver for the nav keys above.
    val backStack = remember { mutableStateListOf<Any>() }
    var initialRouteResolved by remember { mutableStateOf(false) }

    // Resolve the very first screen only once the async sandbox check in the ViewModel has
    // actually reported back (avoids a race where the default `isSetupRequired = false` briefly
    // routes to Sessions before the real check finishes). After that, react to setup completing
    // later by swapping the Setup entry for Sessions in place -- NOT by rebuilding the whole
    // back stack.
    LaunchedEffect(setupUiState.sandboxChecked, setupUiState.isSetupRequired) {
        if (!setupUiState.sandboxChecked) return@LaunchedEffect

        if (!initialRouteResolved) {
            backStack.add(if (setupUiState.isSetupRequired) Setup else Sessions)
            initialRouteResolved = true
        } else if (!setupUiState.isSetupRequired && backStack.lastOrNull() == Setup) {
            backStack[backStack.lastIndex] = Sessions
        }
    }

    val context = LocalContext.current
    val application = context.applicationContext as Application
    val lifecycleOwner = LocalLifecycleOwner.current
    var appUnlocked by rememberSaveable { mutableStateOf(false) }
    var unlockPromptRequested by rememberSaveable { mutableStateOf(false) }
    var appLockBlockedUntilToggle by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { source, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                val isConfigChange =
                    (source as? android.app.Activity)?.isChangingConfigurations == true
                if (!isConfigChange) {
                    appUnlocked = false
                    unlockPromptRequested = false
                    appLockBlockedUntilToggle = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (backStack.isEmpty()) {
        // Sandbox check hasn't reported back yet -- show a neutral loading state instead of
        // flashing the wrong screen.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SaayaColors.current.background),
            contentAlignment = Alignment.Center,
        ) {
            SaayaProgressIndicator(modifier = Modifier.width(120.dp))
        }
        return
    }

    NavDisplay(
        backStack = backStack,
        entryProvider = entryProvider(fallback = { key ->
            NavEntry(key = key) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SaayaColors.current.background),
                    contentAlignment = Alignment.Center
                ) {
                    SaayaText("You should not be here!! Go back...")
                }
            }
        }) {
            entry<Setup> {
                SetupScreen(setupVM)
            }

            entry<Sessions> {
                val vm: TerminalSessionsViewModel = koinViewModel()
                val sessions by vm.sessions.collectAsStateWithLifecycle()
                TerminalSessionsScreen(
                    sessions = sessions,
                    onOpenSession = { tabId ->
                        vm.selectTab(tabId)
                        backStack.add(Terminal(tabId))
                    },
                    onCloseSession = vm::closeSession,
                    onNewSession = {
                        val tab = vm.openNewSession()
                        backStack.add(Terminal(tab.id))
                    },
                    onOpenSettings = { backStack.add(Settings) },
                )
            }

            entry<Terminal> {
                val vm: TerminalViewModel = viewModel(factory = TerminalViewModel.factory(application))
                TerminalScreen(
                    vm = vm,
                    initialTabId = it.tabId,
                    onOpenSettings = { backStack.add(Settings) },
                    onBack = { backStack.removeLastOrNull() },
                )
            }

            entry<Settings> {
                val settingsRepo = SettingsRepository.getInstance(application)
                val themeName by settingsRepo.themeName.collectAsStateWithLifecycle()
                val fontName by settingsRepo.fontName.collectAsStateWithLifecycle()
                val appLockEnabled by settingsRepo.appLockEnabled.collectAsStateWithLifecycle()
                val accessoryLayoutIds by settingsRepo.accessoryLayoutIds.collectAsStateWithLifecycle()
                val accessoryBarSingleRow by settingsRepo.accessoryBarSingleRow.collectAsStateWithLifecycle()
                val customKeyGroups by settingsRepo.terminalCustomKeyGroups.collectAsStateWithLifecycle()
                val tabMode by settingsRepo.terminalTabMode.collectAsStateWithLifecycle()
                val themeMode by settingsRepo.themeMode.collectAsStateWithLifecycle()
                val terminalFontSize by settingsRepo.terminalFontSize.collectAsStateWithLifecycle()
                val lightThemeName by settingsRepo.lightThemeName.collectAsStateWithLifecycle()
                SettingsScreen(
                    currentTheme = themeName,
                    currentFont = fontName,
                    appLockEnabled = appLockEnabled,
                    currentAccessoryLayoutIds = accessoryLayoutIds,
                    accessoryBarSingleRow = accessoryBarSingleRow,
                    currentTerminalCustomKeyGroups = customKeyGroups,
                    currentTabMode = tabMode,
                    onTabModeChanged = settingsRepo::setTerminalTabMode,
                    themeMode = themeMode,
                    lightThemeName = lightThemeName,
                    onThemeSelected = settingsRepo::setTheme,
                    onThemeModeChanged = settingsRepo::setThemeMode,
                    onLightThemeSelected = settingsRepo::setLightTheme,
                    onFontSelected = settingsRepo::setFont,
                    onAppLockEnabledChanged = settingsRepo::setAppLockEnabled,
                    onAccessoryLayoutChanged = settingsRepo::setAccessoryLayoutIds,
                    onAccessoryBarSingleRowChanged = settingsRepo::setAccessoryBarSingleRow,
                    currentTerminalFontSize = terminalFontSize,
                    onTerminalFontSizeChanged = settingsRepo::setTerminalFontSize,
                    onTerminalCustomActionsChanged = settingsRepo::setTerminalCustomKeyGroups,
                    onBack = {
                        val currentRoute = backStack.lastOrNull()
                        if (currentRoute == Settings) {
                            backStack.removeLastOrNull()
                        }
                    },
                )
            }
        }
    )

    val settingsRepo = SettingsRepository.getInstance(application)
    val appLockEnabled by settingsRepo.appLockEnabled.collectAsStateWithLifecycle()
    if (!appLockEnabled) {
        appUnlocked = false
        unlockPromptRequested = false
        appLockBlockedUntilToggle = false
    }
    LaunchedEffect(appLockEnabled, appUnlocked, unlockPromptRequested, appLockBlockedUntilToggle) {
        if (appLockEnabled && !appUnlocked && !unlockPromptRequested && !appLockBlockedUntilToggle) {
            unlockPromptRequested = true
            requireUserVerification(
                context = context,
                title = "Unlock Saaya",
                subtitle = "Authenticate to continue",
            ) { result ->
                appUnlocked = result == VerificationResult.Success
                if (result != VerificationResult.Success) {
                    appLockBlockedUntilToggle = true
                }
                unlockPromptRequested = false
            }
        }
    }
}
