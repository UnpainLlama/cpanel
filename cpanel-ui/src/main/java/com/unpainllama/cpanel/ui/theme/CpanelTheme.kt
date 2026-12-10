package com.unpainllama.cpanel.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val CpanelDarkColorScheme = darkColorScheme(
    primary = CpanelColors.PanelAccent,
    onPrimary = CpanelColors.Background,
    primaryContainer = Color(0xFF273653),
    onPrimaryContainer = Color(0xFFDCE5FF),
    secondary = Color(0xFF82D3C3),
    onSecondary = CpanelColors.Background,
    secondaryContainer = Color(0xFF183B37),
    onSecondaryContainer = Color(0xFFC5F4E9),
    tertiary = CpanelColors.ProductivityAccent,
    onTertiary = CpanelColors.Background,
    background = CpanelColors.Background,
    onBackground = CpanelColors.PrimaryText,
    surface = CpanelColors.Surface,
    onSurface = CpanelColors.PrimaryText,
    surfaceVariant = CpanelColors.ElevatedSurface,
    onSurfaceVariant = CpanelColors.SecondaryText,
    outline = CpanelColors.Outline,
    error = CpanelColors.ErrorText,
    onError = CpanelColors.Background,
    errorContainer = CpanelColors.ErrorContainer,
    onErrorContainer = CpanelColors.ErrorText
)

/** Fixed dark scheme: system light mode and dynamic colour do not replace it. */
@Composable
fun CpanelTheme(
    accentColor: Color = CpanelColors.PanelAccent,
    content: @Composable () -> Unit
) {
    val scheme = if (accentColor == CpanelColors.PanelAccent) {
        CpanelDarkColorScheme
    } else {
        CpanelDarkColorScheme.copy(
            primary = accentColor,
            primaryContainer = accentColor.copy(alpha = 0.20f),
            onPrimaryContainer = accentColor
        )
    }
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}
