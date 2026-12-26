package com.example.adaptiq.admin.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val light = lightColorScheme(
    primary = Color(0xFF005F58), onPrimary = Color.White, primaryContainer = Color(0xFFB8EFE2),
    onPrimaryContainer = Color(0xFF003B35), secondary = Color(0xFF455E77), tertiary = Color(0xFF7A4C18),
    background = Color(0xFFF4F7F5), surface = Color(0xFFFAFCFA), surfaceVariant = Color(0xFFE3EBE7),
    onSurface = Color(0xFF152824), onSurfaceVariant = Color(0xFF465B54)
)
private val dark = darkColorScheme(
    primary = Color(0xFF79D9C4), primaryContainer = Color(0xFF004D45), onPrimaryContainer = Color(0xFFC1F9EA),
    background = Color(0xFF101916), surface = Color(0xFF16211E), surfaceVariant = Color(0xFF263933)
)
@Composable
fun AdaptIQAdminTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, typography = Typography, content = content)
}
