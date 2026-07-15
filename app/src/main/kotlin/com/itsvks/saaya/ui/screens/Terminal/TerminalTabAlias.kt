package com.itsvks.saaya.ui.screens.Terminal

import com.itsvks.saaya.service.terminal.TabSession
import kotlin.math.abs

internal fun terminalTabDisplayLabel(tab: TabSession): String = tab.spec.tabLabel

internal fun terminalTabEndpointLabel(tab: TabSession): String = "this device · app sandbox"

internal fun terminalTabAlias(tab: TabSession): String {
    val adjectives =
        listOf(
            "amber",
            "brisk",
            "cedar",
            "delta",
            "ember",
            "frost",
            "golden",
            "hazel",
            "indigo",
            "jade",
            "kilo",
            "lunar",
            "mango",
            "nova",
            "onyx",
            "pluto",
        )
    val nouns =
        listOf(
            "otter",
            "falcon",
            "pine",
            "river",
            "comet",
            "harbor",
            "meadow",
            "quartz",
            "signal",
            "orbit",
            "anchor",
            "summit",
            "thunder",
            "voyager",
            "willow",
            "zenith",
        )
    val seed = tab.id.hashCode().let { if (it == Int.MIN_VALUE) 0 else abs(it) }
    return "${adjectives[seed % adjectives.size]}-${nouns[(seed / adjectives.size) % nouns.size]}"
}
