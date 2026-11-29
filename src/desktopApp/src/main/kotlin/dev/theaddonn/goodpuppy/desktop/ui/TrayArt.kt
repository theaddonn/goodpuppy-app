package dev.theaddonn.goodpuppy.desktop.ui

import dev.theaddonn.goodpuppy.desktop.Os
import java.awt.Color
import java.awt.Image
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.geom.PathIterator
import java.awt.geom.RoundRectangle2D
import java.awt.image.BaseMultiResolutionImage
import java.awt.image.BufferedImage
import java.util.Locale

/** The size a symbolic tray icon declares. */
private const val SIZE = 22.0

/**
 * A one-colour icon that the panel paints like its own: KDE replaces the colour of `ColorScheme-Text`
 * with its text colour, and GNOME does the same for a name ending in "-symbolic". The colour written
 * here is for a panel that does neither, which is most likely a dark one.
 */
fun symbolicSvg(points: Int?): String = """
    <svg xmlns="http://www.w3.org/2000/svg" width="22" height="22" viewBox="0 0 22 22">
    <style type="text/css" id="current-color-scheme">.ColorScheme-Text { color:#eff0f1; }</style>
    <path class="ColorScheme-Text" style="fill:currentColor" d="${pathData(glyph(points, SIZE))}"/>
    </svg>
""".trimIndent()

private fun pathData(shape: Shape): String = buildString {
    val at = DoubleArray(6)
    val path = shape.getPathIterator(null)
    while (!path.isDone) {
        val (command, count) = when (path.currentSegment(at)) {
            PathIterator.SEG_MOVETO -> 'M' to 2
            PathIterator.SEG_LINETO -> 'L' to 2
            PathIterator.SEG_QUADTO -> 'Q' to 4
            PathIterator.SEG_CUBICTO -> 'C' to 6
            else -> 'Z' to 0
        }
        append(command)
        append((0 until count).joinToString(" ") { String.format(Locale.ROOT, "%.2f", at[it]) })
        path.next()
    }
}

/**
 * The picture for AWT's tray at its [size], with sharper versions for scaled screens. A macOS menu
 * bar takes a black shape and paints it itself. Elsewhere the mark is in the colours of the app's
 * icon, [source]: on a rounded square, which on Linux has to fill the whole picture, because the X11
 * tray has no transparency and would show the corners grey.
 */
fun trayImage(source: BufferedImage, size: Int, os: Os, points: Int?): Image {
    // The icon's own colours: its background from above the paw, and the paw's pad.
    val background = Color(source.getRGB(source.width / 2, source.height / 16))
    val ink = Color(source.getRGB(source.width / 2, source.height * 7 / 10))
    val variants = (1..3).map { factor ->
        val side = size * factor
        BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB).also { target ->
            val g = target.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
            if (os == Os.MACOS) {
                g.color = Color.BLACK
            } else {
                g.color = background
                val corner = if (os == Os.LINUX) 0.0 else side * 0.4
                g.fill(RoundRectangle2D.Double(0.0, 0.0, side.toDouble(), side.toDouble(), corner, corner))
                g.color = ink
            }
            g.fill(glyph(points, side.toDouble()))
            g.dispose()
        }
    }
    return BaseMultiResolutionImage(*variants.toTypedArray())
}
