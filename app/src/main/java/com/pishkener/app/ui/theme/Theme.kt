package com.pishkener.app.ui.theme

import android.app.Activity
import android.view.View
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.pishkener.app.translation.LocalTranslator
import com.pishkener.app.translation.TranslationBundle
import com.pishkener.app.translation.TranslationManager

@Immutable
data class PishkenerSemanticColors(
    val live: Color,
    val caution: Color,
    val fault: Color,
    val codeBackground: Color,
    val codeHeaderBackground: Color,
    val inlineCodeBackground: Color,
    val codeText: Color,
    val hairline: Color
)

private val DarkSemantic = PishkenerSemanticColors(
    live = CleanGreenDark,
    caution = WarningAmberDark,
    fault = ErrorRedDark,
    codeBackground = Color(0xFF0E1116),
    codeHeaderBackground = Color(0xFF161B22),
    inlineCodeBackground = Color(0xFF1F2530),
    codeText = Color(0xFFE6EDF3),
    hairline = DarkBorder
)

private val LightSemantic = PishkenerSemanticColors(
    live = CleanGreenLight,
    caution = WarningAmberLight,
    fault = ErrorRedLight,
    codeBackground = Color(0xFFF3F5F8),
    codeHeaderBackground = Color(0xFFE7EBF0),
    inlineCodeBackground = Color(0xFFE8ECF2),
    codeText = Color(0xFF1F2328),
    hairline = LightBorder
)

val LocalPishkenerColors = staticCompositionLocalOf { DarkSemantic }

private val DarkColorScheme = darkColorScheme(
    primary = AutomotiveBlueDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF16243B),
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = DarkTextSecondary,
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkBorder,
    outlineVariant = DarkBorderSubtle,
    error = ErrorRedDark,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = AutomotiveBlueLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4EEFD),
    onPrimaryContainer = Color(0xFF0B357A),
    secondary = LightTextSecondary,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    outlineVariant = LightBorderSubtle,
    error = ErrorRedLight,
    onError = Color.White
)

@Composable
fun PishkenerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    translationBundle: TranslationBundle = TranslationManager.currentBundle.value,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semantic = if (darkTheme) DarkSemantic else LightSemantic
    val isRtl = translationBundle.language.isRtl
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !darkTheme
                insetsController.isAppearanceLightNavigationBars = !darkTheme
                window.decorView.layoutDirection =
                    if (isRtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            }
        }
    }

    CompositionLocalProvider(
        LocalPishkenerColors provides semantic,
        LocalTranslator provides translationBundle,
        LocalLayoutDirection provides translationBundle.language.layoutDirection
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PishkenerTypography,
            content = content
        )
    }
}
