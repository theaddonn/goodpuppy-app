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

/** SVG paths on a 24×24 grid: the shape, and the detail inside it. */
private class Glyph(val body: String, val detail: String = "", val turn: Float = 0f)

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
    "M10.1 5L9.7 2.7L14.3 2.7L13.9 5L15.6 5.7L17 3.8L20.2 7L18.3 8.4L19 10.1L21.3 9.7L21.3 14.3" +
        "L19 13.9L18.3 15.6L20.2 17L17 20.2L15.6 18.3L13.9 19L14.3 21.3L9.7 21.3L10.1 19L8.4 18.3" +
        "L7 20.2L3.8 17L5.7 15.6L5 13.9L2.7 14.3L2.7 9.7L5 10.1L5.7 8.4L3.8 7L7 3.8L8.4 5.7Z",
    "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z",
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
 * with its detail cut out in [behind], the colour it sits on.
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
                // The gear's hub is a hole, not a ring.
                if (filled && glyph === GEAR) drawPath(detail, behind, style = Fill)
                drawPath(detail, if (filled) behind else tint, style = line)
            }
        }
    }
}
