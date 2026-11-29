package dev.theaddonn.goodpuppy.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Grey shapes where the home page will be, while it is first read. [label] is all a screen reader
 * hears of them.
 */
@Composable
fun HomeSkeleton(label: String) {
    // Breathes like the splash screen's paw, and holds still for those who asked for that.
    val breath = if (LocalMotion.current) {
        rememberInfiniteTransition().animateFloat(
            initialValue = 1f,
            targetValue = 0.65f,
            animationSpec = infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        )
    } else {
        null
    }
    val card = colors.card
    // The cards' own colour barely shows against a dark page.
    // In the light themes the chip colour is as faint, and the border's is the one that shows.
    val grey = if (colors.dark) colors.chip else colors.bd
    val line = colors.bd

    @Composable
    fun Block(modifier: Modifier, shape: Shape = RoundedCornerShape(20.dp)) =
        Box(modifier.graphicsLayer { alpha = breath?.value ?: 1f }.background(grey, shape))

    @Composable
    fun Line(width: Dp, height: Dp = 14.dp) = Block(Modifier.size(width, height), RoundedCornerShape(height / 2))

    val window = windowClass()
    Box(Modifier.fillMaxSize().clearAndSetSemantics { contentDescription = label }) {
        if (window.wide) {
            val full = window == WindowClass.EXPANDED
            Row(Modifier.fillMaxSize()) {
                // The navigation's place.
                val sides = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                Column(
                    Modifier
                        .fillMaxHeight()
                        .background(card)
                        .windowInsetsPadding(sides.only(WindowInsetsSides.Left + WindowInsetsSides.Bottom))
                        .padding(top = statusTop())
                        .width(if (full) SIDEBAR else RAIL),
                    horizontalAlignment = if (full) Alignment.Start else Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.height(headerHeight()).padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Block(Modifier.size(40.dp), CircleShape)
                    }
                    Column(
                        Modifier.padding(horizontal = if (full) 24.dp else 0.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(if (full) 26.dp else 32.dp),
                    ) {
                        repeat(3) {
                            if (full) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Block(Modifier.size(22.dp), CircleShape)
                                    Line(90.dp)
                                }
                            } else {
                                Block(Modifier.size(56.dp, 30.dp), RoundedCornerShape(15.dp))
                            }
                        }
                    }
                    // Who is signed in, or on a rail the settings.
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.padding(horizontal = if (full) 18.dp else 0.dp, vertical = 14.dp)) {
                        Block(Modifier.size(40.dp), CircleShape)
                    }
                }
                // The page's, laid out as HomeWide is.
                val inner = Modifier.widthIn(max = 1184.dp).fillMaxWidth().padding(horizontal = 32.dp)
                Column(
                    Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(sides.only(WindowInsetsSides.Right)),
                ) {
                    Box(
                        Modifier.fillMaxWidth().padding(top = statusTop()).height(headerHeight()).ruledBelow(),
                    ) {
                        Row(inner.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                            Line(180.dp, 22.dp)
                        }
                    }
                    Row(inner.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Column(Modifier.weight(1.5f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                            Line(120.dp, 17.dp)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                repeat(2) { Block(Modifier.weight(1f).height(168.dp)) }
                            }
                            Line(60.dp, 17.dp)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                repeat(3) { Block(Modifier.weight(1f).height(96.dp)) }
                            }
                        }
                        Block(Modifier.weight(1f).height(360.dp))
                    }
                }
            }
            return@Box
        }
        Screen(tabs = true) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Line(150.dp, 24.dp) }
                Block(Modifier.size(48.dp), CircleShape)
            }
            Block(Modifier.fillMaxWidth().height(132.dp), RoundedCornerShape(28.dp))
            Line(90.dp, 17.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(2) { Block(Modifier.weight(1f).height(104.dp)) }
            }
            Line(130.dp, 17.dp)
            repeat(3) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Line(170.dp)
                        Line(70.dp, 11.dp)
                    }
                    Line(34.dp)
                }
            }
        }
        // The tab bar's place, laid out as the bar is, so that nothing shifts when it comes.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(card)
                .drawBehind {
                    drawLine(line, Offset(0f, 0.5.dp.toPx()), Offset(size.width, 0.5.dp.toPx()), 1.dp.toPx())
                }
                .padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 9.dp + navBottom()),
            contentAlignment = Alignment.Center,
        ) {
            Row(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                repeat(4) {
                    Box(Modifier.weight(1f).height(48.dp), contentAlignment = Alignment.TopCenter) {
                        Block(Modifier.size(56.dp, 30.dp), RoundedCornerShape(15.dp))
                    }
                }
            }
        }
    }
}
