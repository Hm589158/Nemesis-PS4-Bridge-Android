package com.nemesisbridge.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFD9B25F), onPrimary = Color(0xFF3D2E00),
    primaryContainer = Color(0xFF584400), onPrimaryContainer = Color(0xFFFFDF9C),
    secondary = Color(0xFF9CCF96), onSecondary = Color(0xFF07390D),
    secondaryContainer = Color(0xFF235024), onSecondaryContainer = Color(0xFFB7ECB0),
    tertiary = Color(0xFFE5A58F), onTertiary = Color(0xFF52200F),
    background = Color(0xFF101411), onBackground = Color(0xFFE1E3DD),
    surface = Color(0xFF101411), onSurface = Color(0xFFE1E3DD),
    surfaceVariant = Color(0xFF424940), onSurfaceVariant = Color(0xFFC2C8BD),
    surfaceContainerLow = Color(0xFF181D18), surfaceContainer = Color(0xFF1C211C),
    surfaceContainerHigh = Color(0xFF262B26), surfaceContainerHighest = Color(0xFF313630),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF8C9388), outlineVariant = Color(0xFF424940),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF745B00), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDF9C), onPrimaryContainer = Color(0xFF241A00),
    secondary = Color(0xFF3B6939), onSecondary = Color.White,
    secondaryContainer = Color(0xFFBCF0B4), onSecondaryContainer = Color(0xFF002204),
    tertiary = Color(0xFF8E4D37), onTertiary = Color.White,
    background = Color(0xFFF8FAF2), onBackground = Color(0xFF191D18),
    surface = Color(0xFFF8FAF2), onSurface = Color(0xFF191D18),
    surfaceVariant = Color(0xFFDEE5D8), onSurfaceVariant = Color(0xFF424940),
    error = Color(0xFFBA1A1A), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
)

/** Status colors that stay readable in both themes. */
@Immutable
data class StatusColors(val pass: Color, val warn: Color, val fail: Color, val info: Color)

val LocalStatusColors = staticCompositionLocalOf { StatusColors(Color.Green, Color.Yellow, Color.Red, Color.Gray) }

@Composable
fun NemesisTheme(dark: Boolean = isSystemInDarkTheme(), dynamic: Boolean = true, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val scheme: ColorScheme = when {
        dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkScheme
        else -> LightScheme
    }
    val status = if (dark) {
        StatusColors(pass = Color(0xFF8BD48A), warn = Color(0xFFF2C14E), fail = Color(0xFFFF8A80), info = Color(0xFF9DB7D9))
    } else {
        StatusColors(pass = Color(0xFF1E7A2A), warn = Color(0xFF8A5B00), fail = Color(0xFFB3261E), info = Color(0xFF3D5A80))
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalStatusColors provides status) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
