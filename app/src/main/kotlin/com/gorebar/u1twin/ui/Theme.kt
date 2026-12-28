package com.gorebar.u1twin.ui

import android.os.Build
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Violet = darkColorScheme(
    primary = Color(0xFFCDBDFF),
    onPrimary = Color(0xFF34128A),
    primaryContainer = Color(0xFF4B34A1),
    onPrimaryContainer = Color(0xFFE8DEFF),
    secondaryContainer = Color(0xFF484459),
    onSecondaryContainer = Color(0xFFE6DFF9),
    tertiary = Color(0xFFFFB59A),
    onTertiary = Color(0xFF5A1C02),
    tertiaryContainer = Color(0xFF783114),
    onTertiaryContainer = Color(0xFFFFDBCE),
)

/** Always dark: the 3D scene is a dark studio and the filament colours must stand out. */
@Composable
fun U1TwinTheme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = if (Build.VERSION.SDK_INT >= 31) dynamicDarkColorScheme(LocalContext.current) else Violet,
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}
