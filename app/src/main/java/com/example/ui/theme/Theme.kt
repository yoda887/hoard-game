package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val PastureColorScheme = darkColorScheme(
    primary = AmberSun,
    onPrimary = TimberDark,
    primaryContainer = WarmOchre,
    onPrimaryContainer = TextLightPrimary,
    secondary = ShepherdDogCyan,
    onSecondary = TimberDark,
    secondaryContainer = MeadowForest,
    onSecondaryContainer = MeadowLight,
    tertiary = TerracottaCloak,
    onTertiary = TextLightPrimary,
    error = CrimsonAlert,
    onError = TextLightPrimary,
    errorContainer = AlertContainer,
    onErrorContainer = TextLightPrimary,
    background = TimberDark,
    onBackground = TextLightPrimary,
    surface = TimberSurface,
    onSurface = TextLightPrimary,
    surfaceVariant = MeadowDeep,
    onSurfaceVariant = TextLightSecondary,
    outline = TimberOutline
)

@Composable
fun PastukhTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PastureColorScheme,
        typography = Typography,
        content = content
    )
}
