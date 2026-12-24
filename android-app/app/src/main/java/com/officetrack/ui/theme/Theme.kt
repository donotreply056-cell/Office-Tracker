package com.officetrack.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = OfficeTrackLightPrimary,
    onPrimary = OfficeTrackLightOnPrimary,
    primaryContainer = OfficeTrackLightPrimaryContainer,
    onPrimaryContainer = OfficeTrackLightOnPrimaryContainer,
    secondary = OfficeTrackLightSecondary,
    onSecondary = OfficeTrackLightOnSecondary,
    secondaryContainer = OfficeTrackLightSecondaryContainer,
    onSecondaryContainer = OfficeTrackLightOnSecondaryContainer,
    tertiary = OfficeTrackLightTertiary,
    surface = OfficeTrackLightSurface,
    surfaceContainerLow = OfficeTrackLightSurfaceContainerLow,
    onSurface = OfficeTrackLightOnSurface,
    surfaceVariant = OfficeTrackLightSurfaceVariant,
    onSurfaceVariant = OfficeTrackLightOnSurfaceVariant,
    outlineVariant = OfficeTrackLightOutlineVariant,
    error = androidx.compose.ui.graphics.Color(0xFFBA1A1A),
)

private val DarkColors = darkColorScheme(
    primary = OfficeTrackDarkPrimary,
    onPrimary = OfficeTrackDarkOnPrimary,
    primaryContainer = OfficeTrackDarkPrimaryContainer,
    onPrimaryContainer = OfficeTrackDarkOnPrimaryContainer,
    secondary = OfficeTrackDarkSecondary,
    onSecondary = OfficeTrackDarkOnSecondary,
    secondaryContainer = OfficeTrackDarkSecondaryContainer,
    onSecondaryContainer = OfficeTrackDarkOnSecondaryContainer,
    tertiary = OfficeTrackDarkTertiary,
    surface = OfficeTrackDarkSurface,
    surfaceContainerLow = OfficeTrackDarkSurfaceContainerLow,
    onSurface = OfficeTrackDarkOnSurface,
    surfaceVariant = OfficeTrackDarkSurfaceVariant,
    onSurfaceVariant = OfficeTrackDarkOnSurfaceVariant,
    outlineVariant = OfficeTrackDarkOutlineVariant,
)

@Composable
fun OfficeTrackTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    colorScheme: ColorScheme? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val effectiveColorScheme = colorScheme ?: when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = effectiveColorScheme,
        typography = OfficeTrackTypography,
        content = content,
    )
}

