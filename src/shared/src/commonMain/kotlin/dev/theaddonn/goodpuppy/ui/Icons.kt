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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Small line pictures for buttons, on a 24×24 grid like the tabs'. */
enum class Icon(internal val path: String) {
    CLOSE("M6 6L18 18M18 6L6 18"),
    PLUS_MINUS("M12 3.5V13.5M7 8.5H17M7 19.5H17"),
    SEARCH("M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0zM16.2 16.2L20.5 20.5"),
    BACK("M19 12H5M11 5.5L4.5 12L11 18.5"),
    REFRESH("M19.5 12a7.5 7.5 0 1 1 -2.2 -5.3M19.8 3.5V8.2H15.1"),
}

@Composable
fun LineIcon(icon: Icon, tint: Color, size: Dp = 20.dp, modifier: Modifier = Modifier) {
    val path = remember(icon) { PathParser().parsePathString(icon.path).toPath() }
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            drawPath(path, tint, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
