package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ExecutiveLightColorScheme = lightColorScheme(
    primary = IndigoPrimary,
    onPrimary = IndigoOnPrimary,
    primaryContainer = IndigoContainer,
    onPrimaryContainer = IndigoOnContainer,
    secondary = EmeraldSecondary,
    onSecondary = EmeraldOnSecondary,
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = EmeraldOnContainer,
    tertiary = AmberTertiary,
    onTertiary = AmberOnTertiary,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberOnContainer,
    background = AlabasterBackground,
    onBackground = SlateInk,
    surface = PureWhiteSurface,
    onSurface = SlateInk,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = MutedSlateInk,
    outline = HairlineOutline,
    outlineVariant = SubtleOutlineVariant,
    error = UrgencyRed,
    onError = IndigoOnPrimary,
    errorContainer = UrgencyRedContainer,
    onErrorContainer = UrgencyOnRedContainer,
)

val KaryaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun KaryaTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ExecutiveLightColorScheme,
        typography = KaryaTypography,
        shapes = KaryaShapes,
        content = content
    )
}
