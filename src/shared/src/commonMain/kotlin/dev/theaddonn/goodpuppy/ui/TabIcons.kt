package dev.theaddonn.goodpuppy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * SVG paths on a 24×24 grid: the shape, and the detail inside it. A detail that is a [hole] is cut out of a
 * filled icon at its own size; any other detail is drawn across it as a line.
 */
private class Glyph(val body: String, val detail: String = "", val turn: Float = 0f, val hole: Boolean = false)

private val HOUSE = Glyph(
    "M3 11L12 3.5L21 11H19V19Q19 21 17 21H7Q5 21 5 19V11Z",
    "M9.5 21V16.5a2.5 2.5 0 0 1 5 0V21",
)

private val RECEIPT = Glyph(
    "M5 5Q5 3 7 3H17Q19 3 19 5V21L16.7 19.4L14.3 21L12 19.4L9.7 21L7.3 19.4L5 21Z",
    "M9 8H15M9 12H15",
)

private val BONE = Glyph(
    "M8.5 9.8H15.5A3 3 0 1 1 20 12A3 3 0 1 1 15.5 14.2H8.5A3 3 0 1 1 4 12A3 3 0 1 1 8.5 9.8Z",
    turn = -45f,
)

private val PAW = Glyph(
    "M2.6 11a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z" +
        "M7 5.8a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z" +
        "M13 5.8a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z" +
        "M17.4 11a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z" +
        "M12 11.5C15.5 11.5 18 15.5 18 18C18 20.5 15.8 21 14.3 20.5Q12 19.7 9.7 20.5" +
        "C8.2 21 6 20.5 6 18C6 15.5 8.5 11.5 12 11.5Z",
)

private val GEAR = Glyph(
    "M10.2 2.6A9.6 9.6 0 0 1 13.8 2.6L14.2 5.2A7.2 7.2 0 0 1 16.8 6.7L19.2 5.7A9.6 9.6 0 0 1 21.1 8.9" +
        "L19 10.5A7.2 7.2 0 0 1 19 13.5L21.1 15.1A9.6 9.6 0 0 1 19.2 18.3L16.8 17.3A7.2 7.2 0 0 1 14.2 18.8" +
        "L13.8 21.4A9.6 9.6 0 0 1 10.2 21.4L9.8 18.8A7.2 7.2 0 0 1 7.2 17.3L4.8 18.3A9.6 9.6 0 0 1 2.9 15.1" +
        "L5 13.5A7.2 7.2 0 0 1 5 10.5L2.9 8.9A9.6 9.6 0 0 1 4.8 5.7L7.2 6.7A7.2 7.2 0 0 1 9.8 5.2Z",
    "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z",
    hole = true,
)

private fun glyph(tab: String) = when (tab) {
    "ledger" -> RECEIPT
    "shop" -> BONE
    "puppies" -> PAW
    "settings" -> GEAR
    else -> HOUSE
}

/**
 * The picture above a tab's label, in the line style of the dark mode button. A [filled] one is solid,
 * with its detail in [behind], the colour it sits on.
 */
@Composable
fun TabIcon(tab: String, filled: Boolean, tint: Color, behind: Color) {
    val glyph = glyph(tab)
    val body = remember(glyph) { PathParser().parsePathString(glyph.body).toPath() }
    val detail = remember(glyph) { PathParser().parsePathString(glyph.detail).toPath() }
    Canvas(Modifier.size(24.dp)) {
        val line = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        scale(size.width / 24f, pivot = Offset.Zero) {
            rotate(glyph.turn, pivot = Offset(12f, 12f)) {
                if (filled) drawPath(body, tint, style = Fill)
                drawPath(body, tint, style = line)
                drawPath(detail, if (filled) behind else tint, style = if (filled && glyph.hole) Fill else line)
            }
        }
    }
}
