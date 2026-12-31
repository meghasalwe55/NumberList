package com.earlylike.numberlist

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val crystalColors = listOf(Color(0xFFC04CFF), Color(0xFF17E6FF))

/** Frosted glass card with a glowing purple to cyan edge. */
fun Modifier.crystal(radius: Dp) = drawBehind {
    val r = radius.toPx()
    val edge = Brush.linearGradient(crystalColors)
    for (i in 1..6) {
        val g = i * 2.dp.toPx()
        drawRoundRect(edge, Offset(-g, -g), Size(size.width + g * 2, size.height + g * 2),
            CornerRadius(r + g), alpha = 0.07f, style = Stroke(4.dp.toPx()))
    }
    drawRoundRect(Brush.linearGradient(listOf(Color(0x884A2A8A), Color(0x880B6F9A))), cornerRadius = CornerRadius(r))
    drawRoundRect(edge, cornerRadius = CornerRadius(r), style = Stroke(2.dp.toPx()))
}

fun Modifier.crystalBackground() = drawBehind {
    drawRect(Color(0xFF05051C))
    listOf(Offset(0f, size.height * 0.2f) to Color(0xFF3A0F6E), Offset(size.width, size.height * 0.8f) to Color(0xFF045A7A))
        .forEach { (at, c) -> drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), at, size.width), size.width, at) }
}
