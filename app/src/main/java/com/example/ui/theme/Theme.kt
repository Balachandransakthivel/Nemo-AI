package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val NemoLightColorScheme = lightColorScheme(
    primary = OceanTealPrimary,
    onPrimary = Color.White,
    primaryContainer = OceanTealContainer,
    onPrimaryContainer = OnOceanTealContainer,
    secondary = CoralMascotSecondary,
    onSecondary = Color.White,
    secondaryContainer = CoralContainer,
    onSecondaryContainer = OnCoralContainer,
    tertiary = MintGrowthTertiary,
    onTertiary = Color.White,
    tertiaryContainer = MintContainer,
    onTertiaryContainer = OnMintContainer,
    background = SeafoamBackground,
    onBackground = SlateInk,
    surface = PureCardSurface,
    onSurface = SlateInk,
    surfaceVariant = SoftSurfVariant,
    onSurfaceVariant = MutedSeaInk,
    outline = ReefOutline,
    error = CrimsonAlert,
    onError = Color.White
)

private val NemoDarkColorScheme = darkColorScheme(
    primary = AquaPrimaryDark,
    onPrimary = OnAquaDark,
    primaryContainer = AquaContainerDark,
    onPrimaryContainer = OnAquaContainerDark,
    secondary = CoralMascotDark,
    onSecondary = OnCoralDark,
    secondaryContainer = CoralContainerDark,
    onSecondaryContainer = OnCoralContainerDark,
    tertiary = MintDark,
    onTertiary = OnMintDark,
    tertiaryContainer = MintContainerDark,
    onTertiaryContainer = OnMintContainerDark,
    background = AbyssalBackground,
    onBackground = FoamInk,
    surface = MidnightSurface,
    onSurface = FoamInk,
    surfaceVariant = MidnightCardVariant,
    onSurfaceVariant = MistInk,
    outline = AbyssalOutline,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

val NemoShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun NemoAiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> NemoDarkColorScheme
        else -> NemoLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = NemoTypography,
        shapes = NemoShapes,
        content = content
    )
}
