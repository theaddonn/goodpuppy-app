package dev.theaddonn.goodpuppy.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing

/*
 * The launch animation's choreography: what the paw looks like at each moment. Times are in milliseconds,
 * lengths in dp.
 */

/** From standing still to having its badge. */
internal const val INTRO_MS = 600f

/** Where there is no splash screen with a paw on it, the paw first has to arrive. */
internal const val POP_MS = 240f

/** When the paw comes down, and with it the badge and the user's theme. */
internal const val LANDING_MS = 410f

/**
 * The flattest moment of the landing. The first page is put together from here on: the stall that brings
 * passes for the weight of the landing.
 */
internal const val IMPACT_MS = 465f

/**
 * One small hop while waiting for the first page: the crouch it starts with, the time it is down again,
 * and the time until the next one.
 */
internal const val HOP_CROUCH_MS = 100f
internal const val HOP_LANDS_MS = 480f
internal const val HOP_MS = 1500f

/** [badge] runs from 0 to 1 (and a little past it, as it swells). */
internal data class Pose(
    val lift: Float = 0f,
    val wide: Float = 1f,
    val tall: Float = 1f,
    val turn: Float = 0f,
    val zoom: Float = 1f,
    val badge: Float = 0f,
)

/** What the paw rests at once it has its badge. */
internal const val BADGE_ZOOM = 0.8f

private class Key(val at: Float, val value: Float, val ease: Easing = FastOutSlowInEasing)

/** The value at [t] of a line through [keys]; a key's easing is that of the stretch leading to it. */
private fun track(t: Float, vararg keys: Key): Float {
    if (t <= keys.first().at) return keys.first().value
    for (i in 1 until keys.size) {
        val to = keys[i]
        if (t < to.at) {
            val from = keys[i - 1]
            return from.value + (to.value - from.value) * to.ease.transform((t - from.at) / (to.at - from.at))
        }
    }
    return keys.last().value
}

/** Up quickly and slowing at the top; down the other way round. */
private val Rise = LinearOutSlowInEasing
private val Fall = FastOutLinearInEasing

/** Overshoots once and settles. */
private val Spring = CubicBezierEasing(0.3f, 1.5f, 0.5f, 1f)

/**
 * One crouch, one leap towards the viewer, one soft landing that brings the badge. Kept to that: it is
 * seen at every start.
 */
internal fun introPose(t: Float): Pose {
    if (t < 0f) {
        // Arriving: from nothing to full size, a little past it and back.
        val pop = ((t + POP_MS) / POP_MS).coerceIn(0f, 1f)
        return Pose(zoom = Spring.transform(pop))
    }
    return Pose(
        lift = track(t, Key(100f, 0f), Key(250f, 60f, Rise), Key(LANDING_MS, 0f, Fall)),
        wide = track(
            t,
            Key(0f, 1f),
            Key(100f, 1.08f),
            Key(180f, 0.94f),
            Key(270f, 1f),
            Key(LANDING_MS, 0.96f),
            Key(IMPACT_MS, 1.08f, Rise),
            Key(560f, 0.98f),
            Key(INTRO_MS, 1f),
        ),
        tall = track(
            t,
            Key(0f, 1f),
            Key(100f, 0.91f),
            Key(180f, 1.07f),
            Key(270f, 1f),
            Key(LANDING_MS, 1.05f),
            Key(IMPACT_MS, 0.92f, Rise),
            Key(560f, 1.02f),
            Key(INTRO_MS, 1f),
        ),
        turn = track(t, Key(100f, 0f), Key(250f, -8f, Rise), Key(LANDING_MS, 0f)),
        // Up towards the viewer, and down to the size it keeps, so that the landing squashes a paw that
        // has stopped shrinking.
        zoom = track(t, Key(100f, 1f), Key(260f, 1.24f, Rise), Key(LANDING_MS, BADGE_ZOOM, Fall)),
        // Swells, a touch too far, and back.
        badge = track(t, Key(LANDING_MS, 0f), Key(520f, 1.15f, Rise), Key(INTRO_MS, 1f)),
    )
}

/** A small hop from the resting badge and back to it, then a pause. */
internal fun hopPose(t: Float): Pose = Pose(
    lift = track(t, Key(HOP_CROUCH_MS, 0f), Key(260f, 16f, Rise), Key(400f, 0f, Fall)),
    wide = track(t, Key(0f, 1f), Key(HOP_CROUCH_MS, 1.05f), Key(240f, 0.98f), Key(400f, 0.99f), Key(HOP_LANDS_MS, 1f)) +
        track(t, Key(400f, 0f), Key(440f, 0.05f, Rise), Key(HOP_LANDS_MS, 0f)),
    tall = track(t, Key(0f, 1f), Key(HOP_CROUCH_MS, 0.95f), Key(240f, 1.03f), Key(400f, 1.01f), Key(HOP_LANDS_MS, 1f)) -
        track(t, Key(400f, 0f), Key(440f, 0.06f, Rise), Key(HOP_LANDS_MS, 0f)),
    zoom = BADGE_ZOOM,
    badge = 1f,
)
