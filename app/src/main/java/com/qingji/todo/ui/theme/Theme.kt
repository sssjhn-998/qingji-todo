package com.qingji.todo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val AppleLightColors = lightColorScheme(
    primary = AppleBlue,
    onPrimary = Color.White,
    primaryContainer = AppleBlueSoftLight,
    onPrimaryContainer = AppleBlue,
    secondary = Color(0xFF636366),
    onSecondary = Color.White,
    secondaryContainer = AppleFillLight,
    onSecondaryContainer = AppleLabelLight,
    background = AppleGroupedBgLight,
    onBackground = AppleLabelLight,
    surface = AppleCardLight,
    onSurface = AppleLabelLight,
    surfaceVariant = AppleFillLight,
    onSurfaceVariant = AppleSecondaryLabelLight,
    outlineVariant = AppleSeparatorLight,
    error = AppleRed,
    errorContainer = AppleRedSoftLight,
    onErrorContainer = AppleRed
)

private val AppleDarkColors = darkColorScheme(
    primary = AppleBlueDark,
    onPrimary = Color.White,
    primaryContainer = AppleBlueSoftDark,
    onPrimaryContainer = AppleBlueDark,
    secondary = Color(0xFFAEAEB2),
    onSecondary = Color.Black,
    secondaryContainer = AppleFillDark,
    onSecondaryContainer = AppleLabelDark,
    background = AppleGroupedBgDark,
    onBackground = AppleLabelDark,
    surface = AppleCardDark,
    onSurface = AppleLabelDark,
    surfaceVariant = AppleFillDark,
    onSurfaceVariant = AppleSecondaryLabelDark,
    outlineVariant = AppleSeparatorDark,
    error = AppleRedDark,
    errorContainer = AppleRedSoftDark,
    onErrorContainer = AppleRedDark
)

@Composable
fun QingJiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) AppleDarkColors else AppleLightColors,
        content = content
    )
}
