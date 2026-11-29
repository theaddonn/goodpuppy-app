package dev.theaddonn.goodpuppy.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.currentCoroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/*
 * What a cold start looks like: the splash screen's paw leaps, lands on a badge and flies to where the
 * first page has a paw of its own. While that page is still being read it hops in place.
 */

/** What the system showed while the app was starting; [dark] is null where it follows the system. */
data class SystemSplash(val paw: Boolean = false, val dark: Boolean? = null)

/** The splash screen's paw, as res/drawable/splash_paw.xml draws it: the side of its 40-unit square. */
internal val SPLASH_PAW = 136.dp

/** The paw on avatars and heroes, in either theme. */
internal val PAW_INK = Color(0xFF3B2A2A)

/** A paw on a page, where the launch animation can end. [paw] is its share of the [bounds]. */
data class Landing(val bounds: Rect, val disc: Color, val ink: Color, val paw: Float)

class LaunchState {
    var landing by mutableStateOf<Landing?>(null)

    /** The first page can't be read, so it is shown as it is. */
    var stuck by mutableStateOf(false)

    /** The splash screen's colours have given way to the ones the user chose. */
    var themed by mutableStateOf(false)

    /**
     * The paw has come down, or someone tapped. Only now is the first page put together: that stalls the
     * app for a moment, which must not be in the middle of a leap.
     */
    var rested by mutableStateOf(false)

    /** The page is taking too long, so its loading shapes are about to be uncovered. */
    var givenUp by mutableStateOf(false)

    /** The page can be seen whole, so it can be used, though the paw is still settling. */
    var open by mutableStateOf(false)

    /** Nothing is going to fly into the page's paw after all, so it shows itself. */
    var noFlight by mutableStateOf(false)
}

/** Null once the launch animation is over. */
val LocalLaunch = staticCompositionLocalOf<LaunchState?> { null }

/** Marks a paw as a place for the launch animation to end. It stays hidden while that is on its way. */
@Composable
fun Modifier.pawLanding(disc: Color, paw: Float, ink: Color = PAW_INK): Modifier {
    val launch = LocalLaunch.current ?: return this
    if (!LocalOnPage.current) return this
    DisposableEffect(launch) { onDispose { launch.landing = null } }
    return onGloballyPositioned { launch.landing = Landing(it.boundsInRoot(), disc, ink, paw) }
        .alpha(if (launch.noFlight) 1f else 0f)
}

private sealed interface Exit {
    /** Into a paw on the page. */
    data class Fly(val to: Landing) : Exit

    /** There is no paw to fly to, or no page yet: the badge goes, then what is underneath shows. */
    data object Fade : Exit
}

/**
 * How long to hop for a page before showing its shape instead. With the introduction this is past a
 * start's patience with the server, so a copy at hand gets its turn first.
 */
private const val GIVE_UP_MS = 3_800f

/** How long the paw stands still before it starts hopping. */
private const val GRACE_MS = 200f

/** No frame moves the animation on by more than this: a stall is waited out, not jumped over. */
private const val STEP_MS = 34f

private const val FLIGHT_MS = 320
private const val FADE_MS = 320

/** Someone who taps is taken to the page about as fast as it can be shown. */
private const val SKIP_MS = 160

/** By this share of the flight the page shows whole. */
private const val OPEN = 0.8f

/** A tap during a wait this long uncovers the loading shapes without sitting out the rest. */
private const val TAPPED_ENOUGH_MS = 1_000f

/** How much faster a flight goes that is already under way at a tap. */
private const val HURRY = 1.5f

private val Travel = CubicBezierEasing(0.45f, 0f, 0.45f, 1f)
private val BADGE = 176.dp

/**
 * Covers the app until [ready]. [splash] has the colours the system's splash screen used, [systemPaw]
 * says that it showed the paw, and [disc] is the colour of the badge: the user's own, where known, so
 * that it doesn't change on the way to their avatar. A tap goes straight to the page once there is one.
 */
@Composable
internal fun LaunchOverlay(
    launch: LaunchState,
    splash: Palette,
    systemPaw: Boolean,
    disc: Color,
    label: String,
    ready: () -> Boolean,
    onDone: () -> Unit,
) {
    val theme = colors
    var clock by remember { mutableFloatStateOf(if (systemPaw) 0f else -POP_MS) }
    var hop by remember { mutableFloatStateOf(0f) }
    var leaving by remember { mutableFloatStateOf(0f) }
    var exit by remember { mutableStateOf<Exit?>(null) }
    var tapped by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        frames { step, _ ->
            clock = (clock + step).coerceAtMost(INTRO_MS)
            if (clock >= IMPACT_MS || tapped) launch.rested = true
            // A tap cuts this short once there is a page to go to; until then the paw plays on.
            clock < INTRO_MS && !(tapped && ready())
        }
        // Waiting is counted by the clock on the wall, whatever speed the system animates at.
        var waited = 0f
        frames { step, real ->
            val there = ready()
            // A page that was only held back is there at once. Otherwise hop until it is.
            if (!there) waited += real
            if (waited > GRACE_MS) hop = (hop + step) % HOP_MS
            !there && waited < if (tapped) TAPPED_ENOUGH_MS else GIVE_UP_MS
        }
        // A page that has just appeared needs a frame or two to say where its paw is.
        val skipped = tapped
        if (ready() && !skipped) repeat(3) { if (launch.landing == null) withFrameNanos {} }
        val to = launch.landing.takeIf { ready() && !skipped }
        if (!ready()) launch.givenUp = true
        launch.noFlight = to == null
        exit = if (to != null) Exit.Fly(to) else Exit.Fade
        val millis = if (to != null) {
            FLIGHT_MS
        } else if (skipped) {
            SKIP_MS
        } else {
            FADE_MS
        }
        frames { step, _ ->
            leaving = (leaving + step * (if (tapped && !skipped) HURRY else 1f) / millis).coerceAtMost(1f)
            launch.open = leaving >= OPEN
            leaving < 1f
        }
        onDone()
    }

    val themed = clock >= LANDING_MS
    SideEffect { launch.themed = themed }

    Canvas(
        Modifier.fillMaxSize().then(
            if (launch.open) {
                Modifier
            } else {
                Modifier
                    .semantics {
                        contentDescription = label
                        onClick {
                            tapped = true
                            true
                        }
                    }
                    .pointerInput(Unit) { detectTapGestures { tapped = true } }
            },
        ),
    ) {
        val pose = when {
            clock < INTRO_MS || hop == 0f -> introPose(clock)
            else -> hopPose(hop)
        }
        val home = Offset(size.width / 2, size.height / 2)
        val going = leaving
        when (val way = exit) {
            null -> {
                // The splash screen's background gives way to the one the user chose as the paw lands.
                drawRect(splash.bg)
                drawRect(theme.bg, alpha = ((clock - LANDING_MS) / 220f).coerceIn(0f, 1f))
                badge(home, pose, splash, disc)
            }

            is Exit.Fly -> flight(way.to, going, pose, home.copy(y = home.y - pose.lift.dp.toPx()), disc, theme.bg)

            Exit.Fade -> {
                // A badge is gone before much shows through it; a paw on its own can overlap the page.
                val (gone, uncovering) = if (pose.badge > 0f) 0.3f to 0.3f else 0.45f to 0.15f
                val under = if (themed) theme.bg else splash.bg
                drawRect(under, alpha = (1f - (going - uncovering) / (1f - uncovering)).coerceIn(0f, 1f))
                // A skipped leap comes down as it goes, rather than stopping in mid-air.
                val down = pose.towardsRest((going / (gone * 0.7f)).coerceAtMost(1f))
                badge(home, down, splash, disc, (1f - going / gone).coerceIn(0f, 1f))
            }
        }
    }
}

private fun Pose.towardsRest(by: Float): Pose {
    fun ease(from: Float, to: Float) = from + (to - from) * by
    return copy(
        lift = ease(lift, 0f),
        wide = ease(wide, 1f),
        tall = ease(tall, 1f),
        turn = ease(turn, 0f),
        zoom = ease(zoom, if (badge > 0f) BADGE_ZOOM else 1f),
    )
}

/**
 * Calls [step] every frame until it returns false, with the milliseconds to move on by, which follow the
 * system's animation speed, and those that have really passed.
 */
private suspend fun frames(step: (move: Float, real: Float) -> Boolean) {
    val speed = currentCoroutineContext()[MotionDurationScale]?.scaleFactor?.takeIf { it > 0f } ?: 1f
    var before = withFrameNanos { it }
    var on = true
    while (on) {
        val now = withFrameNanos { it }
        val passed = (now - before) / 1_000_000f
        on = step(passed.coerceAtMost(STEP_MS) / speed, passed)
        before = now
    }
}

/** The paw and, once it has landed, its badge. */
private fun DrawScope.badge(at: Offset, pose: Pose, splash: Palette, disc: Color, alpha: Float = 1f) {
    val centre = at.copy(y = at.y - pose.lift.dp.toPx())
    val side = SPLASH_PAW.toPx() * pose.zoom
    if (pose.badge <= 0f) return paw(centre, side, splash.tx, pose, alpha)

    // Solid and around the whole paw from its first frame: smaller it reads as a stain on the paw, and
    // see-through it turns muddy on dark.
    val radius = BADGE.toPx() / 2 * (0.65f + 0.35f * pose.badge)
    // Squashes along with the paw, only less, and stays standing on its lower edge.
    val wide = radius * (1f + (pose.wide - 1f) * 0.5f)
    val tall = radius * (1f + (pose.tall - 1f) * 0.5f)
    val oval = Rect(centre.x - wide, centre.y + radius - 2 * tall, centre.x + wide, centre.y + radius)
    drawOval(disc, oval.topLeft, oval.size, alpha = alpha)
    // The paw is dark wherever the badge is behind it. Mixing the two colours instead would turn the
    // light paw of a dark splash screen grey on the way.
    paw(centre, side, splash.tx, pose, alpha)
    if (splash.tx != PAW_INK) {
        clipPath(Path().apply { addOval(oval) }) { paw(centre, side, PAW_INK, pose, alpha) }
    }
}

/** Up, over and into [to], shrinking on the way. */
private fun DrawScope.flight(to: Landing, going: Float, rest: Pose, home: Offset, badge: Color, page: Color) {
    val q = Travel.transform(going)
    val end = to.bounds.center
    // A paw without a disc has nothing to put a badge into: the badge goes first and the page after.
    val bare = to.disc.alpha == 0f
    // Straight up the middle goes through the page's heading, which had better not be there yet.
    val upTheMiddle = abs(end.x - home.x) < 48.dp.toPx()
    val from = when {
        upTheMiddle && !bare -> 0.7f
        bare -> 0.55f
        else -> 0.45f
    }
    drawRect(page, alpha = (1f - (q - from) / (0.97f - from)).coerceIn(0f, 1f))

    // Bends upwards first, then sideways into the spot.
    val via = Offset(home.x - (end.x - home.x) * 0.15f, end.y)
    val centre = Offset(
        (1 - q) * (1 - q) * home.x + 2 * (1 - q) * q * via.x + q * q * end.x,
        (1 - q) * (1 - q) * home.y + 2 * (1 - q) * q * via.y + q * q * end.y,
    )
    // Most of the shrinking comes early, so that it hides little of the page.
    val small = 1f - (1f - q) * (1f - q)
    fun between(from: Float, end: Float) = from + (end - from) * small
    // One small swell as it arrives.
    val swell = if (bare) 1f else 1f + 0.08f * sin(PI * ((going - 0.7f) / 0.3f).coerceIn(0f, 1f)).toFloat()
    val disc = between(BADGE.toPx(), to.bounds.width) * swell
    val paw = between(SPLASH_PAW.toPx() * BADGE_ZOOM, to.bounds.width * to.paw) * swell
    // A flight that starts in the middle of a hop eases out of its squash.
    val settled = (going * 4f).coerceAtMost(1f)
    val pose = Pose(wide = rest.wide + (1f - rest.wide) * settled, tall = rest.tall + (1f - rest.tall) * settled)

    if (bare && to.ink.luminance() < 0.5f) {
        // The paw stays the colour it is, so the disc can simply fade from around it.
        drawCircle(badge, disc / 2 * (1f - 0.25f * q), centre, alpha = (1f - q / 0.4f).coerceAtLeast(0f))
        paw(centre, paw, to.ink, pose, 1f)
    } else if (bare) {
        // The disc draws in to nothing, and the paw takes the page's ink as it is uncovered. Mixing
        // the two inks would turn it grey on a dark theme.
        val radius = disc / 2 * (1f - q / 0.6f).coerceAtLeast(0f)
        drawCircle(badge, radius, centre)
        paw(centre, paw, to.ink, pose, 1f)
        val inside = Path().apply { addOval(Rect(centre, radius)) }
        if (radius > 0f) clipPath(inside) { paw(centre, paw, PAW_INK, pose, 1f) }
    } else {
        // A rim in the page's colour keeps it apart from pink cards it passes over.
        drawCircle(page, disc / 2 + 4.dp.toPx() * sin(q * PI).toFloat(), centre)
        drawCircle(lerp(badge, to.disc, q), disc / 2, centre)
        paw(centre, paw, lerp(PAW_INK, to.ink, q), pose, 1f)
    }
}

/** The website's paw (see [Paw]) about [centre], in a square of [side], bent the way [pose] says. */
private fun DrawScope.paw(centre: Offset, side: Float, color: Color, pose: Pose, alpha: Float) {
    val u = side / 40f
    fun at(x: Float, y: Float) = Offset(centre.x + (x - 20f) * u, centre.y + (y - 20f) * u)
    withTransform({
        rotate(pose.turn, centre)
        // Stands on the bottom of its pad.
        scale(pose.wide, pose.tall, at(20f, 35f))
    }) {
        drawOval(color, at(10f, 19f), Size(20 * u, 16 * u), alpha = alpha)
        TOES.forEach { (x, y) -> drawCircle(color, 4 * u, at(x, y), alpha = alpha) }
    }
}

private val TOES = listOf(8f to 18f, 15f to 10f, 25f to 10f, 32f to 18f)
