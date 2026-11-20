package com.jarvis.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Scheme = darkColorScheme(
    primary = JarvisColors.Tungsten,
    onPrimary = JarvisColors.Void,
    secondary = JarvisColors.Live,
    onSecondary = JarvisColors.Void,
    background = JarvisColors.Void,
    onBackground = JarvisColors.Ivory,
    surface = JarvisColors.Graphite,
    onSurface = JarvisColors.Ivory,
    surfaceVariant = JarvisColors.Panel,
    onSurfaceVariant = JarvisColors.Mute,
    outline = JarvisColors.Hairline,
    error = JarvisColors.Alert,
    onError = JarvisColors.Ivory,
)

private val Type = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 28.sp,
        letterSpacing = 14.sp,
        color = JarvisColors.Ivory,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        letterSpacing = 3.sp,
        color = JarvisColors.Mute,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        color = JarvisColors.Ivory,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        letterSpacing = 0.4.sp,
        color = JarvisColors.Mute,
    ),
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Type, content = content)
}
