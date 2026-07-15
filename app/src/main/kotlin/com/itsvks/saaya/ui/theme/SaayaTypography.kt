package com.itsvks.saaya.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.itsvks.saaya.R

@Immutable
data class SaayaTypeScale(
    val headline: TextStyle,
    val title: TextStyle,
    val body: TextStyle,
    val bodySmall: TextStyle,
    val label: TextStyle,
    val labelSmall: TextStyle,
)

enum class SaayaFontOption(
    val id: String,
    val label: String,
    val regularFontResId: Int,
) {
    JetBrainsMono("jetbrains_mono", "JetBrains Mono", R.font.jetbrains_mono_regular),
    FiraCode("fira_code", "Fira Code", R.font.fira_code_regular),
    FantasqueSansMono("fantasque_sans_mono", "Fantasque Sans Mono", R.font.fantasque_sans_mono_regular),
    Hack("hack", "Hack", R.font.hack_regular),
    GeistMono("geist_mono", "Geist Mono", R.font.geist_mono_regular),
    ;

    companion object {
        val default: SaayaFontOption = JetBrainsMono

        fun fromId(id: String?): SaayaFontOption {
            if (id.isNullOrBlank()) return default
            return entries.firstOrNull { it.id == id } ?: default
        }
    }
}

val SaayaSymbolsFontFamily: FontFamily = FontFamily(
    Font(R.font.symbols_nerd_font_mono_regular, FontWeight.Normal),
)

private fun monoFamily(option: SaayaFontOption): FontFamily = FontFamily(
    Font(option.regularFontResId, FontWeight.Normal),
    Font(option.regularFontResId, FontWeight.Medium),
    Font(option.regularFontResId, FontWeight.SemiBold),
)

fun saayaTypographyFor(option: SaayaFontOption): SaayaTypeScale {
    val mono = monoFamily(option)
    return SaayaTypeScale(
        headline = TextStyle(
            fontFamily = mono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            lineHeight = 28.sp,
        ),
        title = TextStyle(
            fontFamily = mono,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            lineHeight = 22.sp,
        ),
        body = TextStyle(
            fontFamily = mono,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        ),
        bodySmall = TextStyle(
            fontFamily = mono,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        ),
        label = TextStyle(
            fontFamily = mono,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        ),
        labelSmall = TextStyle(
            fontFamily = mono,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        ),
    )
}

val SaayaDefaultTypography: SaayaTypeScale = saayaTypographyFor(SaayaFontOption.default)

val LocalSaayaTypography = staticCompositionLocalOf { SaayaDefaultTypography }
val LocalSaayaFont = staticCompositionLocalOf { SaayaFontOption.default }

object SaayaTypography {
    val current: SaayaTypeScale
        @Composable
        @ReadOnlyComposable
        get() = LocalSaayaTypography.current
}
