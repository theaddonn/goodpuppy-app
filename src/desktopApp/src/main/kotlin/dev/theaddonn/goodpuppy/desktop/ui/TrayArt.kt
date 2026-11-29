package dev.theaddonn.goodpuppy.desktop.ui

import dev.theaddonn.goodpuppy.desktop.Os
import java.awt.Color
import java.awt.Font
import java.awt.Image
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.font.FontRenderContext
import java.awt.geom.AffineTransform
import java.awt.geom.Area
import java.awt.geom.Ellipse2D
import java.awt.geom.PathIterator
import java.awt.geom.RoundRectangle2D
import java.awt.image.BaseMultiResolutionImage
import java.awt.image.BufferedImage
import java.util.Locale
import kotlin.math.min

/** The grid that a symbolic tray icon is drawn on. */
private const val GRID = 22.0

/** How far digits may be squeezed sideways before they have to shrink as a whole. */
private const val NARROWEST = 0.75

/** At most three characters: more can't be read in a tray. The menu has the exact number. */
fun shortPoints(points: Int): String = when {
    points in -99..999 -> points.toString()
    points < 0 -> "-99"
    points < 100_000 -> "${points / 1000}k"
    else -> "99k"
}

/** The paw of the Android app's notification icon, in a square of [side]. */
private fun paw(side: Double): Shape {
    fun oval(x: Double, y: Double, width: Double, height: Double) =
        Area(Ellipse2D.Double(x - width / 2, y - height / 2, width, height))

    val paw = oval(12.0, 17.17, 13.12, 9.52)
    listOf(3.675 to 10.69, 8.595 to 4.7, 15.405 to 4.7, 20.325 to 10.69).forEach { (x, y) ->
        paw.add(oval(x, y, 5.33, 5.24))
    }
    return AffineTransform.getScaleInstance(side / 24, side / 24).createTransformedShape(paw)
}

/** [text] as large as fits in a square of [side], in the middle of it. */
private fun digits(text: String, side: Double): Shape {
    val font = Font(Font.SANS_SERIF, Font.BOLD, 100)
    val outline = font.createGlyphVector(FontRenderContext(null, true, true), text).outline
    val bounds = outline.bounds2D
    var tall = side * 0.72 / bounds.height
    val wide = min(tall, side * 0.98 / bounds.width)
    tall = min(tall, wide / NARROWEST)
    val place = AffineTransform.getTranslateInstance(side / 2, side / 2)
    place.scale(wide, tall)
    place.translate(-bounds.centerX, -bounds.centerY)
    return place.createTransformedShape(outline)
}

/** The number of [points], or the paw without one. */
fun glyph(points: Int?, side: Double): Shape = if (points == null) paw(side) else digits(shortPoints(points), side)

/**
 * A one-colour icon that the panel paints like its own: KDE replaces the colour of `ColorScheme-Text`
 * with its text colour, and GNOME does the same for a name ending in "-symbolic". The colour written
 * here is for a panel that does neither, which is most likely a dark one.
 */
fun symbolicSvg(points: Int?): String = """
    <svg xmlns="http://www.w3.org/2000/svg" width="22" height="22" viewBox="0 0 22 22">
    <style type="text/css" id="current-color-scheme">.ColorScheme-Text { color:#eff0f1; }</style>
    <path class="ColorScheme-Text" style="fill:currentColor" d="${pathData(glyph(points, GRID))}"/>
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
 * The picture for AWT's tray at its [size], with sharper versions for scaled screens. Without
 * [points] it is the app's icon, [source]; with them, their number in the icon's colours. A macOS
 * menu bar takes a black shape and paints it itself. Linux's X11 tray has no transparency, and
 * would show the icon's rounded corners grey, so there the colour fills the square.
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
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.color = background
            if (os == Os.LINUX) g.fillRect(0, 0, side, side)
            when {
                os == Os.MACOS -> {
                    g.color = Color.BLACK
                    g.fill(glyph(points, side.toDouble()))
                }

                points == null -> g.drawImage(source.getScaledInstance(side, side, Image.SCALE_SMOOTH), 0, 0, null)

                else -> {
                    val corner = side * 0.4
                    g.fill(RoundRectangle2D.Double(0.0, 0.0, side.toDouble(), side.toDouble(), corner, corner))
                    g.color = ink
                    g.fill(glyph(points, side.toDouble()))
                }
            }
            g.dispose()
        }
    }
    return BaseMultiResolutionImage(*variants.toTypedArray())
}
