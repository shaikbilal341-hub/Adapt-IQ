package com.example.adaptiq.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.sin

/** Original vector illustrations. World space scales with the viewport and contains no hit targets. */
@Composable
internal fun CourseArtwork(driving: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawMountainSky(h * .54f, driving)
        drawRect(if (driving) Color(0xFF354552) else Color(0xFF174C48), Offset(0f, h * .54f), Size(w, h * .46f))
        val path = Path().apply {
            moveTo(w * .48f, h * .54f)
            lineTo(w * .54f, h * .54f)
            lineTo(w * .94f, h)
            lineTo(w * .07f, h)
            close()
        }
        drawPath(path, if (driving) Color(0xFF283245) else Color(0xFF9C966F))
        for (i in 1..4) {
            val z = i * .19f
            val y = h * (.54f + z * z * .46f)
            for (side in listOf(-1, 1)) {
                val x = w * (.51f + side * (.06f + z * z * .46f))
                drawMarker(x, y, h * (.03f + z * .15f), driving)
            }
        }
        drawLine(Color(0xFFFFD889), Offset(w * .51f, h * .65f), Offset(w * .51f, h * .74f), w * .018f)
        drawLine(Color(0xFFFFD889), Offset(w * .51f, h * .83f), Offset(w * .51f, h), w * .031f)
    }
}

internal fun DrawScope.drawMountainSky(horizon: Float, sunset: Boolean) {
    val w = size.width
    val sky = if (sunset) listOf(Color(0xFF35415E), Color(0xFFD78179), Color(0xFFFFD99C))
        else listOf(Color(0xFF235266), Color(0xFF6BA799), Color(0xFFDCDBA4))
    drawRect(Brush.verticalGradient(sky, endY = horizon), size = Size(w, horizon))
    if (sunset) {
        // Thin cloud banks catch evening light above the far ridge.
        for (i in 0 until 5) {
            val x = w * ((i * 0.27f + 0.09f) % 1f)
            val y = horizon * (0.23f + i % 3 * 0.12f)
            drawOval(Color(0x24FFF0D3), Offset(x - w * .09f, y), Size(w * .22f, horizon * .055f))
        }
    }
    val sun = Offset(w * .73f, horizon * .63f)
    drawCircle(Color(0x33FFF0BB), horizon * .21f, sun)
    drawCircle(Color(0xFFFFE9AD), horizon * .13f, sun)
    repeat(3) { layer ->
        val ridge = Path().apply {
            moveTo(0f, horizon)
            for (i in 0..48) {
                val x = i / 48f
                val peak = .1f * sin(x * 16f + layer * 1.6f) + .06f * sin(x * 43f + layer)
                lineTo(w * x, horizon * (.55f + layer * .15f + peak))
            }
            lineTo(w, horizon)
            close()
        }
        val color = if (sunset) when (layer) { 0 -> 0xFFA7787D; 1 -> 0xFF756578; else -> 0xFF4A5266 }
            else when (layer) { 0 -> 0xFF7DA59B; 1 -> 0xFF49817F; else -> 0xFF315D61 }
        drawPath(ridge, Color(color))
    }
}

internal fun DrawScope.drawMarker(x: Float, y: Float, height: Float, driving: Boolean) {
    val foot = Offset(x, y)
    val top = Offset(x, y - height)
    if (driving) {
        drawLine(Color(0xFF273747), foot, top, height * .14f)
        drawLine(Color(0xFFE6D3BB), top, Offset(x, y - height * .55f), height * .17f)
        drawLine(Color(0xFFE79050), top, Offset(x, y - height * .78f), height * .18f)
    } else {
        drawLine(Color(0xFF2C4C44), foot, top, height * .11f)
        val crown = Path().apply {
            moveTo(x, y - height * 1.3f)
            lineTo(x + height * .4f, y - height * .24f)
            lineTo(x - height * .4f, y - height * .24f)
            close()
        }
        drawPath(crown, Color(0xFF164C44))
    }
}
