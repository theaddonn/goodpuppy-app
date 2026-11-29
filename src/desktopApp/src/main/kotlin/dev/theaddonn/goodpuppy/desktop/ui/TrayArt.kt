package dev.theaddonn.goodpuppy.desktop.ui

import dev.theaddonn.goodpuppy.desktop.Os
import java.awt.Color
import java.awt.Image
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Area
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.PathIterator
import java.awt.geom.RoundRectangle2D
import java.awt.image.BaseMultiResolutionImage
import java.awt.image.BufferedImage
import java.util.Locale

/** The size a symbolic tray icon declares. */
private const val SIZE = 22.0

/** The paw is drawn on the pixels of a [SIZE] point icon on a screen scaled by 1.5. */
private const val GRID = 33.0

/** The tray icon's mark, a dog's paw with its outer toes set lower than the inner two, in a square of [side]. */
fun paw(side: Double): Shape {
    val pad = Path2D.Double().apply {
        moveTo(16.5, 14.5)
        // Down the right side to the notch, and back up the left.
        curveTo(22.1, 14.5, 24.5, 19.7, 26.25, 21.4)
        curveTo(27.4, 23.7, 28.0, 24.5, 28.0, 26.0)
        curveTo(28.0, 30.3, 25.1, 31.5, 22.25, 31.5)
        curveTo(19.4, 31.5, 18.8, 29.5, 16.5, 29.5)
        curveTo(14.2, 29.5, 13.6, 31.5, 10.75, 31.5)
        curveTo(7.9, 31.5, 5.0, 30.3, 5.0, 26.0)
        curveTo(5.0, 24.5, 5.6, 23.7, 6.75, 21.4)
        curveTo(8.5, 19.7, 10.9, 14.5, 16.5, 14.5)
        closePath()
    }
    val paw = Area(pad)
    paw.add(toe(4.1, 14.6, 6.4, 8.6, -28.0))
    paw.add(toe(11.7, 6.6, 6.8, 9.4, -8.0))
    paw.add(toe(21.3, 6.6, 6.8, 9.4, 8.0))
    paw.add(toe(28.9, 14.6, 6.4, 8.6, 28.0))
    return AffineTransform.getScaleInstance(side / GRID, side / GRID).createTransformedShape(paw)
}

/** An oval with its middle at [x], [y], tilted by [degrees]. */
private fun toe(x: Double, y: Double, width: Double, height: Double, degrees: Double) =
    Area(Ellipse2D.Double(x - width / 2, y - height / 2, width, height)).apply {
        transform(AffineTransform.getRotateInstance(Math.toRadians(degrees), x, y))
    }

/**
 * A one-colour icon that the panel paints like its own: KDE replaces the colour of `ColorScheme-Text`
 * with its text colour, and GNOME does the same for a name ending in "-symbolic". The colour written
 * here is for a panel that does neither, which is most likely a dark one.
 */
fun symbolicSvg(): String = """
    <svg xmlns="http://www.w3.org/2000/svg" width="22" height="22" viewBox="0 0 22 22">
    <style type="text/css" id="current-color-scheme">.ColorScheme-Text { color:#eff0f1; }</style>
    <path class="ColorScheme-Text" style="fill:currentColor" d="${pathData(paw(SIZE))}"/>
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
 * bar takes a black shape and paints it itself. Elsewhere the paw is in the colours of the app's
 * icon, [source]: on a rounded square, which on Linux has to fill the whole picture, because the X11
 * tray has no transparency and would show the corners grey.
 */
fun trayImage(source: BufferedImage, size: Int, os: Os): Image {
    // The icon's own colours: its background from above its paw, and that paw's pad.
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
            g.fill(paw(side.toDouble()))
            g.dispose()
        }
    }
    return BaseMultiResolutionImage(*variants.toTypedArray())
}
