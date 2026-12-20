package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
  primary = TealPrimary,
  onPrimary = TealOnPrimary,
  primaryContainer = TealContainer,
  onPrimaryContainer = TealOnContainer,
  secondary = IndigoSecondary,
  onSecondary = IndigoOnSecondary,
  secondaryContainer = IndigoContainer,
  onSecondaryContainer = IndigoOnContainer,
  tertiary = AmberTertiary,
  onTertiary = AmberOnTertiary,
  tertiaryContainer = AmberContainer,
  onTertiaryContainer = AmberOnContainer,
  background = ObsidianBg,
  onBackground = IvoryText,
  surface = SlateSurface,
  onSurface = IvoryText,
  surfaceVariant = SlateSurfaceHigh,
  onSurfaceVariant = MutedSlateText,
  surfaceContainerLowest = ObsidianBg,
  surfaceContainerLow = SlateSurface,
  surfaceContainer = SlateSurfaceHigh,
  surfaceContainerHigh = SlateSurfaceHighest,
  surfaceContainerHighest = SlateSurfaceHighest,
  outline = SlateBorder,
  outlineVariant = SlateBorderSubtle,
  error = RoseAiFlag,
  onError = Color.White,
  errorContainer = RoseContainer,
  onErrorContainer = Color(0xFFFECDD3),
)

private val LightColorScheme = lightColorScheme(
  primary = TealLightPrimary,
  onPrimary = Color.White,
  primaryContainer = TealLightContainer,
  onPrimaryContainer = TealLightOnContainer,
  secondary = IndigoSecondary,
  onSecondary = Color.White,
  background = PaperBg,
  onBackground = InkText,
  surface = PaperSurface,
  onSurface = InkText,
  surfaceVariant = PaperSurfaceHigh,
  onSurfaceVariant = InkMuted,
  outline = PaperBorder,
  error = RoseAiFlag,
  onError = Color.White,
)

private val AppShapes = Shapes(
  small = RoundedCornerShape(8.dp),
  medium = RoundedCornerShape(12.dp),
  large = RoundedCornerShape(16.dp),
  extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun ScholarStackTheme(
  darkTheme: Boolean = true,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  MaterialTheme(
    colorScheme = colorScheme,
    typography = AppTypography,
    shapes = AppShapes,
    content = content,
  )
}
