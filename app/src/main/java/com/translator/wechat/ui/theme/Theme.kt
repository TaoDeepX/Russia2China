package com.translator.wechat.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Primary = Color(0xFF1A73E8)
val PrimaryDark = Color(0xFF1557B0)
val Accent = Color(0xFFFF6D00)
val Background = Color(0xFFF8F9FA)
val Surface = Color(0xFFFFFFFF)
val OnPrimary = Color(0xFFFFFFFF)
val OnSurface = Color(0xFF1F1F1F)
val TextSecondary = Color(0xFF5F6368)
val RussianBlue = Color(0xFF0039A6)
val ChineseRed = Color(0xFFDE2910)

private val LightColorScheme = lightColorScheme(
    primary = Primary,
    onPrimary = OnPrimary,
    secondary = Accent,
    background = Background,
    surface = Surface,
    onSurface = OnSurface,
    onBackground = OnSurface,
    surfaceVariant = Color(0xFFE8EAF0)
)

@Composable
fun TranslatorTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        content = content
    )
}
