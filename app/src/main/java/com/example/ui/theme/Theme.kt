package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme =
  darkColorScheme(
    primary = AppleBlue,
    secondary = AppleGray,
    tertiary = Pink80,
    background = AppleBg,
    surface = Color.White,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = AppleDark,
    onSurface = AppleDark,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = AppleBlue,
    secondary = AppleGray,
    tertiary = Pink40,
    background = AppleBg,
    surface = Color.White,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = AppleDark,
    onSurface = AppleDark,
  )

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = false, // Enforce light theme aesthetic by default
  dynamicColor: Boolean = false, // Avoid random dynamic colors overriding the Apple style
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
