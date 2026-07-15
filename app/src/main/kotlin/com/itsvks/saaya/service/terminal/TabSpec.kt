package com.itsvks.saaya.service.terminal

data class TabSpec(
    val displayName: String = "",
) {
    /** Label shown on tab strips / the tab manager. */
    val tabLabel: String
        get() = displayName.takeIf { it.isNotBlank() } ?: "local shell"

    /** Label shown in the foreground-service notification. */
    val notificationLabel: String
        get() = tabLabel
}
