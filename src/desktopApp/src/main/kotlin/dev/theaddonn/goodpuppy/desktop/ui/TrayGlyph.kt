package dev.theaddonn.goodpuppy.desktop.ui

import java.awt.BasicStroke
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Area
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.geom.RoundRectangle2D
import kotlin.math.floor

/*
 * The tray icon's mark: a paw with the number cut out of its pad. Everything is drawn on a grid of
 * 33 units, the pixels of a 22 point icon on a screen scaled by 1.5, with the digits' edges on whole
 * ones. The digits are our own, because no font stays readable this small inside a shape.
 */

private const val GRID = 33.0

/** Where the digits begin, and how tall they all are. */
private const val TOP = 16.0
private const val TALL = 13.0

/** At most three characters: more can't be read in a tray. The menu has the exact number. */
fun shortPoints(points: Int): String = when {
    points in -99..999 -> points.toString()
    points < 0 -> "-99"
    points < 100_000 -> "${points / 1000}k"
    else -> "99k"
}

/** The paw with the number of [points] in it, or empty without one, in a square of [side]. */
fun glyph(points: Int?, side: Double): Shape {
    val paw = Area(pad())
    if (points != null) paw.subtract(number(shortPoints(points)))
    paw.add(toe(11.5, 4.5, 6.2, 7.6, -6.0))
    paw.add(toe(21.5, 4.5, 6.2, 7.6, 6.0))
    paw.add(toe(3.8, 8.4, 5.2, 6.4, -26.0))
    paw.add(toe(29.2, 8.4, 5.2, 6.4, 26.0))
    return AffineTransform.getScaleInstance(side / GRID, side / GRID).createTransformedShape(paw)
}

/** As wide as the icon and nearly flat sided, to hold three digits, with a notch below. */
private fun pad(): Shape = Path2D.Double().apply {
    moveTo(16.5, 11.0)
    curveTo(21.5, 11.0, 23.5, 12.8, 27.0, 13.2)
    curveTo(30.5, 13.6, 32.0, 16.0, 32.0, 19.5)
    lineTo(32.0, 27.0)
    curveTo(32.0, 30.5, 30.0, 32.5, 26.0, 32.5)
    curveTo(22.0, 32.5, 19.5, 30.8, 16.5, 30.8)
    curveTo(13.5, 30.8, 11.0, 32.5, 7.0, 32.5)
    curveTo(3.0, 32.5, 1.0, 30.5, 1.0, 27.0)
    lineTo(1.0, 19.5)
    curveTo(1.0, 16.0, 2.5, 13.6, 6.0, 13.2)
    curveTo(9.5, 12.8, 11.5, 11.0, 16.5, 11.0)
    closePath()
}

private fun toe(x: Double, y: Double, width: Double, height: Double, degrees: Double) =
    Area(Ellipse2D.Double(x - width / 2, y - height / 2, width, height)).apply {
        transform(AffineTransform.getRotateInstance(Math.toRadians(degrees), x, y))
    }

/**
 * Up to two characters are wide and bold; three are a little narrower and lighter, and just as tall. A
 * heavier pen than this closes the holes of an 8.
 */
private fun number(text: String): Area {
    val width = if (text.length < 3) 9.0 else 8.0
    val stroke = if (text.length < 3) 3.0 else 2.5
    val gap = if (text.length < 3) 2.0 else 1.5
    var x = floor((GRID - text.length * width - (text.length - 1) * gap) / 2)
    val number = Area()
    for (character in text) {
        number.add(digit(character, x, width, stroke))
        x += width + gap
    }
    return number
}

/** The nearest place for the middle of a [stroke] that puts its leading edge on a whole unit. */
private fun snap(middle: Double, stroke: Double) = floor(middle - stroke / 2 + 0.5) + stroke / 2

/** One character, filling a box from [x] that is [width] wide, drawn with a pen [stroke] thick. */
private fun digit(character: Char, x: Double, width: Double, stroke: Double): Area {
    // The middles of the outermost strokes.
    val l = x + stroke / 2
    val r = x + width - stroke / 2
    val t = TOP + stroke / 2
    val b = TOP + TALL - stroke / 2
    val mid = snap(TOP + TALL * 0.48, stroke)
    // The radius of a corner.
    val k = (r - l) / 2
    val box = Rectangle2D.Double(x, TOP, width, TALL)
    if (character == '9') {
        return digit('6', x, width, stroke).apply {
            transform(AffineTransform.getQuadrantRotateInstance(2, box.centerX, box.centerY))
        }
    }
    val p = Path2D.Double()
    when (character) {
        '0' -> p.append(RoundRectangle2D.Double(l, t, r - l, b - t, 2 * k, 2 * k), false)

        '1' -> {
            val stem = snap(x + width * 0.62, stroke)
            p.moveTo(x + width * 0.18, t + TALL * 0.2)
            p.lineTo(stem, t)
            p.lineTo(stem, TOP + TALL)
        }

        '2' -> {
            p.moveTo(l, t + k)
            p.quadTo(l, t, l + k, t)
            p.lineTo(r - k, t)
            p.quadTo(r, t, r, t + k)
            p.curveTo(r, mid, l, mid + 1, l, b)
            p.lineTo(x + width, b)
        }

        '3' -> {
            p.moveTo(l, t)
            p.lineTo(r - k, t)
            p.quadTo(r, t, r, t + k)
            p.lineTo(r, mid - k)
            p.quadTo(r, mid, r - k, mid)
            p.lineTo(l + stroke / 2, mid)
            p.moveTo(r - k, mid)
            p.quadTo(r, mid, r, mid + k)
            p.lineTo(r, b - k)
            p.quadTo(r, b, r - k, b)
            p.lineTo(l, b)
        }

        '4' -> {
            val bar = snap(TOP + TALL * 0.76, stroke)
            val stem = snap(x + width - stroke / 2 - width * 0.08, stroke)
            p.moveTo(stem, TOP + TALL)
            p.lineTo(stem, t)
            p.lineTo(l, bar)
            p.lineTo(x + width, bar)
        }

        '5' -> {
            p.moveTo(x + width, t)
            p.lineTo(l, t)
            p.lineTo(l, mid)
            p.lineTo(r - k, mid)
            p.quadTo(r, mid, r, mid + k)
            p.lineTo(r, b - k)
            p.quadTo(r, b, r - k, b)
            p.lineTo(x, b)
        }

        '6' -> {
            p.moveTo(r, t)
            p.lineTo(l + k, t)
            p.quadTo(l, t, l, t + k)
            p.lineTo(l, b - k)
            p.quadTo(l, b, l + k, b)
            p.lineTo(r - k, b)
            p.quadTo(r, b, r, b - k)
            p.lineTo(r, mid + k)
            p.quadTo(r, mid, r - k, mid)
            p.lineTo(l, mid)
        }

        '7' -> {
            p.moveTo(x, t)
            p.lineTo(r, t)
            p.lineTo(x + width * 0.4, TOP + TALL)
        }

        '8' -> {
            p.append(RoundRectangle2D.Double(l, t, r - l, mid - t, 1.7 * k, 1.7 * k), false)
            p.append(RoundRectangle2D.Double(l, mid, r - l, b - mid, 1.7 * k, 1.7 * k), false)
        }

        'k' -> {
            p.moveTo(l, TOP)
            p.lineTo(l, TOP + TALL)
            p.moveTo(r, TOP + TALL * 0.36)
            p.lineTo(l, TOP + TALL * 0.68)
            p.moveTo(l + (r - l) * 0.38, TOP + TALL * 0.58)
            p.lineTo(r, b + stroke / 2)
        }

        // The minus sign.
        else -> {
            p.moveTo(x, mid)
            p.lineTo(x + width, mid)
        }
    }
    val pen = BasicStroke(stroke.toFloat(), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND)
    // Slanted ends must not poke out of the box.
    return Area(pen.createStrokedShape(p)).apply { intersect(Area(box)) }
}
