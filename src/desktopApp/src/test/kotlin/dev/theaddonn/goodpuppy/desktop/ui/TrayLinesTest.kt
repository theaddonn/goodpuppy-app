package dev.theaddonn.goodpuppy.desktop.ui

import dev.theaddonn.goodpuppy.data.GpState
import dev.theaddonn.goodpuppy.data.Member
import dev.theaddonn.goodpuppy.data.Pair
import dev.theaddonn.goodpuppy.data.ROLE_OWNER
import dev.theaddonn.goodpuppy.data.ROLE_PUPPY
import dev.theaddonn.goodpuppy.data.ServerData
import dev.theaddonn.goodpuppy.desktop.Os
import dev.theaddonn.goodpuppy.i18n.Strings
import java.awt.image.BaseMultiResolutionImage
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrayLinesTest {
    private val pair = Pair("g1", status = "active", currency = "Treats")
    private val owner = Member("o", "Alex", role = ROLE_OWNER)
    private val luna = Member("l", "Luna", role = ROLE_PUPPY, balance = 105)
    private val milo = Member("m", "Milo", role = ROLE_PUPPY, balance = 45)

    private fun lines(role: String, vararg members: Member, balance: Int = 0, group: Pair? = pair) =
        trayLines(ServerData(GpState(group, role, members = members.toList(), balance = balance)), Strings("en", group))

    @Test
    fun `a puppy reads their own points, in the group's currency`() {
        assertEquals(listOf("105 Treats"), lines(ROLE_PUPPY, owner, luna, milo, balance = 105))
    }

    @Test
    fun `an owner reads a line for each puppy`() {
        assertEquals(listOf("Luna: 105 Treats", "Milo: 45 Treats"), lines(ROLE_OWNER, owner, luna, milo))
        assertEquals(emptyList(), lines(ROLE_OWNER, owner))
    }

    @Test
    fun `signed out or in no group there is nothing to say`() {
        assertEquals(emptyList(), trayLines(null, Strings("en")))
        assertEquals(emptyList(), lines(ROLE_PUPPY, balance = 7, group = null))
    }
}

class TrayArtTest {
    private val source = ImageIO.read(checkNotNull(javaClass.getResource("/icon.png")))

    private fun picture(os: Os) =
        (trayImage(source, 24, os) as BaseMultiResolutionImage).resolutionVariants.map { it as BufferedImage }

    private fun alpha(image: BufferedImage, x: Int, y: Int) = image.getRGB(x, y) ushr 24

    @Test
    fun `the paw is the same on both sides, inside its square`() {
        val paw = paw(33.0)
        val bounds = paw.bounds2D
        assertTrue(bounds.minX >= 0 && bounds.minY >= 0 && bounds.maxX <= 33 && bounds.maxY <= 33)
        assertEquals(16.5, bounds.centerX, 0.01)
        // The pad, an inner toe and, lower down, an outer one.
        for ((x, y) in listOf(16.5 to 22.0, 11.7 to 6.6, 4.1 to 14.6)) {
            assertTrue(paw.contains(x, y) && paw.contains(33 - x, y), "$x, $y")
        }
        assertFalse(paw.contains(4.1, 6.6))
    }

    @Test
    fun `the symbolic icon leaves its colour to the panel`() {
        val svg = symbolicSvg()
        assertTrue("""id="current-color-scheme"""" in svg)
        assertTrue("""class="ColorScheme-Text" style="fill:currentColor" d="M""" in svg)
    }

    @Test
    fun `the X11 tray gets no transparency and a menu bar only a black shape`() {
        for (image in picture(Os.LINUX)) assertEquals(255, alpha(image, 0, 0))
        assertEquals(0, alpha(picture(Os.WINDOWS).first(), 0, 0))
        for (image in picture(Os.MACOS)) {
            val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
            assertTrue(pixels.all { it and 0xFFFFFF == 0 }, "only black")
            assertTrue(pixels.any { it ushr 24 == 0 } && pixels.any { it ushr 24 == 255 })
        }
        assertEquals(listOf(24, 48, 72), picture(Os.WINDOWS).map { it.width })
    }
}
