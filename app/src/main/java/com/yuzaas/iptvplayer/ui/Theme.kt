package com.yuzaas.iptvplayer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.yuzaas.iptvplayer.R

object Palette {
    val bg = Color(0xFF0B0D12)
    val panel = Color(0xFF0E1017)
    val panel2 = Color(0xFF171A23)
    val text = Color(0xFFF1F3F7)
    val sub = Color(0xFFA3ABB9)
    val dim = Color(0xFF6B7280)
    val line = Color(0x22FFFFFF)
    val past = Color(0x0FFFFFFF)
    val live = Color(0x1FFFFFFF)
}

/** Accent colors — the first building block of future "skins". */
val Accents = listOf(
    Color(0xFF2F80ED),
    Color(0xFF14B8A6),
    Color(0xFFF97316),
    Color(0xFF8B5CF6),
    Color(0xFFEF4444),
    Color(0xFF22C55E),
)

val AccentNames = listOf(
    R.string.accent_blue,
    R.string.accent_teal,
    R.string.accent_orange,
    R.string.accent_purple,
    R.string.accent_red,
    R.string.accent_green,
)

val LocalAccent = staticCompositionLocalOf { Accents[0] }

@Composable
fun AppTheme(accent: Int, content: @Composable () -> Unit) {
    val a = Accents.getOrElse(accent) { Accents[0] }
    CompositionLocalProvider(LocalAccent provides a) {
        MaterialTheme(
            colorScheme = darkColorScheme(primary = a, background = Palette.bg, surface = Palette.bg),
            content = content,
        )
    }
}
