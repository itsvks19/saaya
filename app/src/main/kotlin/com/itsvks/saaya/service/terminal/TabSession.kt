package com.itsvks.saaya.service.terminal

import kotlinx.coroutines.flow.StateFlow

class TabSession(
    val id: String,
    var spec: TabSpec,
    val engine: TerminalSessionEngine,
) {
    val sessionState: StateFlow<SessionState> get() = engine.state
}
