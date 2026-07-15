package com.itsvks.saaya.ui.screens.sessions

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.itsvks.saaya.service.terminal.SessionStatus
import com.itsvks.saaya.service.terminal.TabSession
import com.itsvks.saaya.service.terminal.TerminalSessionRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.koin.core.annotation.KoinViewModel

data class TerminalSessionItem(
    val tabId: String,
    val label: String,
    val status: SessionStatus,
)

/**
 * Home screen for the app: lists every currently open local proot terminal tab. Pure local-shell
 * app now, so there's no "host" concept anymore -- this is just an overview + close/open
 * affordance for the tabs `TerminalSessionRepository` already tracks.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@KoinViewModel
class TerminalSessionsViewModel(application: Application) : AndroidViewModel(application) {

    private val sessionRepository = TerminalSessionRepository.getInstance(application)

    val sessions: StateFlow<List<TerminalSessionItem>> =
        sessionRepository.tabs
            .flatMapLatest { tabs ->
                if (tabs.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    combine(tabs.map { tab -> tab.sessionState.map { tab to it } }) { it.toList() }
                }
            }
            .map { pairs ->
                pairs.map { (tab, state) ->
                    val label = state.title?.takeIf { it.isNotBlank() } ?: tab.spec.tabLabel
                    TerminalSessionItem(tabId = tab.id, label = label, status = state.status)
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Pre-selects [tabId] as the active tab before the caller navigates to the Terminal route. */
    fun selectTab(tabId: String) {
        sessionRepository.selectTab(tabId)
    }

    fun closeSession(tabId: String) {
        sessionRepository.closeTab(tabId)
    }

    /** Opens a brand-new local shell tab, selects it, and returns its id for navigation. */
    fun openNewSession(): TabSession = sessionRepository.openTab()
}
