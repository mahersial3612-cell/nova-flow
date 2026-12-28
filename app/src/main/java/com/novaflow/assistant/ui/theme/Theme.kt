package com.novaflow.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val NovaBlue = Color(0xFF4F8CFF)
val NovaPurple = Color(0xFF9B5CFF)
val NovaCyan = Color(0xFF4DE3FF)
val Night = Color(0xFF070914)
val NightCard = Color(0xFF131730)

private val colors = darkColorScheme(
    primary = NovaBlue,
    onPrimary = Color.White,
    secondary = NovaPurple,
    onSecondary = Color.White,
    tertiary = NovaCyan,
    background = Night,
    onBackground = Color(0xFFE8EAFF),
    surface = Night,
    onSurface = Color(0xFFE8EAFF),
    surfaceVariant = NightCard,
    onSurfaceVariant = Color(0xFFB5BADB),
    secondaryContainer = Color(0xFF2A2458),
    onSecondaryContainer = Color(0xFFE8EAFF),
    error = Color(0xFFFF6B81),
)

@Composable
fun NovaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = colors,
        shapes = Shapes(medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp)),
        content = content,
    )
}
