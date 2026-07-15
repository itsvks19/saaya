package com.itsvks.saaya.ui.screens.Terminal

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.itsvks.saaya.service.terminal.SessionState
import com.itsvks.saaya.service.terminal.TabSession
import com.itsvks.saaya.service.terminal.TabSpec
import com.itsvks.saaya.service.terminal.TerminalMouseAction
import com.itsvks.saaya.service.terminal.TerminalMouseButton
import com.itsvks.saaya.service.terminal.TerminalSessionRepository
import com.itsvks.saaya.ui.terminal.GhosttyKeyAction
import com.itsvks.saaya.ui.terminal.TerminalSpecialKey
import kotlinx.coroutines.flow.StateFlow

/**
 * Pure local-shell terminal ViewModel. Everything SSH/host/multiplexer/SFTP-specific has been
 * removed -- every tab is a local proot shell, so there's no "host" to key tabs off of anymore.
 */
class TerminalViewModel(application: Application) : AndroidViewModel(application) {
    private val sessionRepository = TerminalSessionRepository.getInstance(application)

    val tabs: StateFlow<List<TabSession>> = sessionRepository.tabs
    val activeTabId: StateFlow<String?> = sessionRepository.activeTabId
    val activeTab: StateFlow<TabSession?> = sessionRepository.activeTab
    val sessionState: StateFlow<SessionState> = sessionRepository.sessionState

    init {
        sessionRepository.attachClient()
    }

    /** Selects the currently-active tab if any exist, else the most recently opened one. */
    fun selectAnyExistingTab(): TabSession? {
        val existing = sessionRepository.tabs.value
        if (existing.isEmpty()) return null
        val activeId = sessionRepository.activeTabId.value
        val target = existing.firstOrNull { it.id == activeId } ?: existing.last()
        sessionRepository.selectTab(target.id)
        return target
    }

    fun openTab(spec: TabSpec = TabSpec(displayName = "local shell")): TabSession =
        sessionRepository.openTab(spec)

    fun duplicateActiveTab(): TabSession? {
        val current = sessionRepository.activeTab.value ?: return null
        return openTab(current.spec)
    }

    fun duplicateTab(tabId: String): TabSession? {
        val tab = sessionRepository.tabs.value.firstOrNull { it.id == tabId } ?: return null
        return openTab(tab.spec)
    }

    fun selectTab(id: String) {
        sessionRepository.selectTab(id)
    }

    fun closeTab(id: String) {
        sessionRepository.closeTab(id)
    }

    fun reconnect() {
        sessionRepository.reconnectActive()
    }

    fun onCanvasSizeChanged(
        cols: Int,
        rows: Int,
        cellWidth: Int,
        cellHeight: Int,
        screenWidth: Int,
        screenHeight: Int,
    ) {
        sessionRepository.resize(cols, rows, cellWidth, cellHeight, screenWidth, screenHeight)
    }

    fun onScroll(delta: Int, x: Float, y: Float) {
        sessionRepository.scroll(delta, x, y)
    }

    fun onPrimaryMouseClick(x: Float, y: Float) {
        sendPrimaryMouseEvent(TerminalMouseAction.Press, x, y, anyButtonPressed = false, trackLastCell = false)
        sendPrimaryMouseEvent(TerminalMouseAction.Release, x, y, anyButtonPressed = false, trackLastCell = false)
    }

    fun onAppSelectionDrag(action: Int, x: Float, y: Float) {
        sendPrimaryMouseEvent(
            action = action,
            x = x,
            y = y,
            anyButtonPressed = action != TerminalMouseAction.Release,
            trackLastCell = true,
        )
    }

    private fun sendPrimaryMouseEvent(
        action: Int,
        x: Float,
        y: Float,
        anyButtonPressed: Boolean,
        trackLastCell: Boolean,
    ) {
        sessionRepository.sendMouseEvent(
            action = action,
            button = TerminalMouseButton.Left,
            mods = 0,
            x = x,
            y = y,
            anyButtonPressed = anyButtonPressed,
            trackLastCell = trackLastCell,
        )
    }

    fun onHardwareKey(key: Int, codepoint: Int, mods: Int, action: Int, charCode: Int = 0) {
        val hasNonTextModifier = mods and ((1 shl 1) or (1 shl 2) or (1 shl 3)) != 0
        val isRelease = action == GhosttyKeyAction.Release
        if (!isRelease) {
            sessionRepository.scrollToActive()
        }
        val effectiveCodepoint = if (charCode > 0) charCode else codepoint

        val utf8 =
            if (effectiveCodepoint > 0 && !hasNonTextModifier && !isRelease) effectiveCodepoint.toChar().toString()
            else null
        sessionRepository.writeKey(key, effectiveCodepoint, mods, action, utf8)
    }

    fun onTextInput(text: String) {
        sessionRepository.scrollToActive()
        sessionRepository.writeText(text)
    }

    fun onSpecialKeyInput(key: TerminalSpecialKey, mods: Int) {
        sessionRepository.scrollToActive()
        sessionRepository.writeKey(key.engineKey, 0, mods, GhosttyKeyAction.Press)
        sessionRepository.writeKey(key.engineKey, 0, mods, GhosttyKeyAction.Release)
    }

    fun onPasteText(text: String) {
        if (text.isEmpty()) return
        sessionRepository.scrollToActive()
        sessionRepository.writePaste(text)
    }

    fun onFocusChanged(focused: Boolean) {
        sessionRepository.sendFocusEvent(focused)
    }

    fun onColorSchemeChanged(isDark: Boolean) {
        sessionRepository.setColorScheme(isDark)
    }

    fun onDefaultColorsChanged(
        fg: IntArray?,
        bg: IntArray?,
        cursor: IntArray?,
        palette: ByteArray?,
    ) {
        sessionRepository.setDefaultColors(fg, bg, cursor, palette)
    }

    override fun onCleared() {
        sessionRepository.detachClient()
    }

    companion object {
        fun factory(application: Application): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(TerminalViewModel::class.java)) {
                        @Suppress("UNCHECKED_CAST")
                        return TerminalViewModel(application) as T
                    }
                    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
    }
}
