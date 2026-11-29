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
 * The tray icon's mark: a dog's paw, its outer toes set lower than the inner two. With points to
 * show, the pad grows to fill the icon and the number is cut out of it. Everything is drawn on a grid
 * of 33 units, the pixels of a 22 point icon on a screen scaled by 1.5, with the digits' edges on
 * whole ones. The digits are our own, because no font stays readable this small inside a shape.
 */

private const val GRID = 33.0
private const val MIDDLE = GRID / 2

/** The digits' size and pen. A pen much heavier than this closes the holes of an 8. */
private class Type(val top: Double, val tall: Double, val width: Double, val gap: Double, val stroke: Double)

/** Up to two characters are wide and bold; three are narrower, lighter and a little shorter. */
private val SHORT = Type(top = 18.0, tall = 12.0, width = 9.0, gap = 2.0, stroke = 3.0)
private val LONG = Type(top = 19.0, tall = 11.0, width = 7.0, gap = 2.0, stroke = 2.4)

/** An oval tilted outwards, [out] from the middle on both sides. */
private class Toes(val out: Double, val y: Double, val width: Double, val height: Double, val degrees: Double)

/** A pad, as the curves of its right half from the top middle to the bottom middle, and its toes. */
private class Paw(val top: Double, val half: List<DoubleArray>, val toes: List<Toes>)

private val EMPTY = Paw(
    top = 14.5,
    half = listOf(
        doubleArrayOf(22.1, 14.5, 24.5, 19.7, 26.25, 21.4),
        doubleArrayOf(27.4, 23.7, 28.0, 24.5, 28.0, 26.0),
        doubleArrayOf(28.0, 30.3, 25.1, 31.5, 22.25, 31.5),
        doubleArrayOf(19.4, 31.5, 18.8, 29.5, MIDDLE, 29.5),
    ),
    toes = listOf(Toes(4.8, 6.6, 6.8, 9.4, 8.0), Toes(12.4, 14.6, 6.4, 8.6, 28.0)),
)

private val NUMBERED = Paw(
    top = 10.0,
    half = listOf(
        doubleArrayOf(22.5, 10.0, 25.0, 14.0, 28.0, 15.8),
        doubleArrayOf(31.5, 18.0, 32.8, 20.5, 32.8, 25.5),
        doubleArrayOf(32.8, 30.8, 30.0, 33.0, 26.5, 33.0),
        doubleArrayOf(23.5, 33.0, 22.8, 31.6, 21.2, 31.6),
        doubleArrayOf(19.6, 31.6, 19.0, 32.8, MIDDLE, 32.8),
    ),
    toes = listOf(Toes(4.7, 4.6, 6.4, 8.6, 8.0), Toes(12.7, 11.4, 5.8, 8.0, 28.0)),
)

/** At most three characters: more can't be read in a tray. The menu has the exact number. */
fun shortPoints(points: Int): String = when {
    points in -99..999 -> points.toString()
    points < 0 -> "-99"
    points < 100_000 -> "${points / 1000}k"
    else -> "99k"
}

/** The paw with the number of [points] in it, or empty without one, in a square of [side]. */
fun glyph(points: Int?, side: Double): Shape {
    val paw = if (points == null) EMPTY else NUMBERED
    val mark = pad(paw)
    if (points != null) mark.subtract(number(shortPoints(points)))
    for (toes in paw.toes) {
        mark.add(oval(toes, -1))
        mark.add(oval(toes, 1))
    }
    return AffineTransform.getScaleInstance(side / GRID, side / GRID).createTransformedShape(mark)
}

private fun pad(paw: Paw): Area {
    val path = Path2D.Double()
    path.moveTo(MIDDLE, paw.top)
    for (c in paw.half) path.curveTo(c[0], c[1], c[2], c[3], c[4], c[5])
    // Back up the left side: the same curves mirrored, last first.
    for (i in paw.half.indices.reversed()) {
        val c = paw.half[i]
        val x = if (i == 0) MIDDLE else paw.half[i - 1][4]
        val y = if (i == 0) paw.top else paw.half[i - 1][5]
        path.curveTo(GRID - c[2], c[3], GRID - c[0], c[1], GRID - x, y)
    }
    path.closePath()
    return Area(path)
}

/** One of a pair of toes: the left one for a [side] of -1, the right one for 1. */
private fun oval(toes: Toes, side: Int): Area {
    val x = MIDDLE + side * toes.out
    return Area(Ellipse2D.Double(x - toes.width / 2, toes.y - toes.height / 2, toes.width, toes.height)).apply {
        transform(AffineTransform.getRotateInstance(Math.toRadians(side * toes.degrees), x, toes.y))
    }
}

private fun number(text: String): Area {
    val type = if (text.length < 3) SHORT else LONG
    var x = floor((GRID - text.length * type.width - (text.length - 1) * type.gap) / 2)
    val number = Area()
    for (character in text) {
        number.add(digit(character, x, type))
        x += type.width + type.gap
    }
    return number
}

/** The nearest place for the middle of a [stroke] that puts its leading edge on a whole unit. */
private fun snap(middle: Double, stroke: Double) = floor(middle - stroke / 2 + 0.5) + stroke / 2

/** One character, filling a box of [type]'s size from [x]. */
private fun digit(character: Char, x: Double, type: Type): Area {
    val top = type.top
    val tall = type.tall
    val width = type.width
    val stroke = type.stroke
    // The middles of the outermost strokes.
    val l = x + stroke / 2
    val r = x + width - stroke / 2
    val t = top + stroke / 2
    val b = top + tall - stroke / 2
    val mid = snap(top + tall * 0.48, stroke)
    // The radius of a corner.
    val k = (r - l) / 2
    val box = Rectangle2D.Double(x, top, width, tall)
    if (character == '9') {
        return digit('6', x, type).apply {
            transform(AffineTransform.getQuadrantRotateInstance(2, box.centerX, box.centerY))
        }
    }
    val p = Path2D.Double()
    when (character) {
        '0' -> p.append(RoundRectangle2D.Double(l, t, r - l, b - t, 2 * k, 2 * k), false)

        '1' -> {
            val stem = snap(x + width * 0.62, stroke)
            p.moveTo(x + width * 0.18, t + tall * 0.2)
            p.lineTo(stem, t)
            p.lineTo(stem, top + tall)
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
            val bar = snap(top + tall * 0.76, stroke)
            val stem = snap(x + width - stroke / 2 - width * 0.08, stroke)
            p.moveTo(stem, top + tall)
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
            p.lineTo(x + width * 0.4, top + tall)
        }

        '8' -> {
            p.append(RoundRectangle2D.Double(l, t, r - l, mid - t, 1.7 * k, 1.7 * k), false)
            p.append(RoundRectangle2D.Double(l, mid, r - l, b - mid, 1.7 * k, 1.7 * k), false)
        }

        'k' -> {
            p.moveTo(l, top)
            p.lineTo(l, top + tall)
            p.moveTo(r, top + tall * 0.36)
            p.lineTo(l, top + tall * 0.68)
            p.moveTo(l + (r - l) * 0.38, top + tall * 0.58)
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
