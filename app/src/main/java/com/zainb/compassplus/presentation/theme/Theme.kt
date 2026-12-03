package com.zainb.compassplus.presentation.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

internal object CompassColors {
    val North = Color(0xFFFF5252)
    val NorthShade = Color(0xFFD32F2F)
    val South = Color(0xFF5C9DFF)
    val NeedleTail = Color(0xFFFFFFFF)
    val NeedleTailShade = Color(0xFFCFD8DC)
}

private val CompassPlusColorScheme = ColorScheme(
    background = Color.Black,
)

@Composable
fun CompassPlusTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = CompassPlusColorScheme,
        content = content,
    )
}
