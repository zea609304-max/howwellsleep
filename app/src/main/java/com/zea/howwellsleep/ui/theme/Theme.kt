package com.zea.howwellsleep.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// 助眠场景固定深色：夜间不刺眼，也不跟随系统白天模式变亮
private val NightBg = Color(0xFF0A0C11)
private val NightSurface = Color(0xFF14181F)
private val NightSurfaceVar = Color(0xFF1E2430)
private val CalmPrimary = Color(0xFF8FA9D9)
private val CalmSecondary = Color(0xFF7C8FA8)
private val SoftText = Color(0xFFE3E8F2)
private val MutedText = Color(0xFF9AA5B8)

private val NightScheme = darkColorScheme(
    primary = CalmPrimary,
    onPrimary = Color(0xFF0A0C11),
    primaryContainer = Color(0xFF26303F),
    onPrimaryContainer = CalmPrimary,
    secondary = CalmSecondary,
    onSecondary = Color(0xFF0A0C11),
    background = NightBg,
    onBackground = SoftText,
    surface = NightBg,
    onSurface = SoftText,
    surfaceVariant = NightSurfaceVar,
    onSurfaceVariant = MutedText,
    surfaceContainer = NightSurface,
    outline = Color(0xFF5A6478),
    error = Color(0xFFCF6679)
)

@Composable
fun WellsleepTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = NightScheme,
        typography = Typography,
        content = content
    )
}
