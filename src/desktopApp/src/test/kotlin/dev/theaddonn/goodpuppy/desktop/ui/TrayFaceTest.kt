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
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class TrayFaceTest {
    private val pair = Pair("g1", status = "active", currency = "Treats")
    private val owner = Member("o", "Alex", role = ROLE_OWNER)
    private val luna = Member("l", "Luna", role = ROLE_PUPPY, balance = 105)
    private val milo = Member("m", "Milo", role = ROLE_PUPPY, balance = 45)

    private fun face(role: String, vararg members: Member, balance: Int = 0, group: Pair? = pair) =
        trayFace(ServerData(GpState(group, role, members = members.toList(), balance = balance)), Strings("en", group))

    @Test
    fun `a puppy sees their own points, in the group's currency`() {
        assertEquals(TrayFace(105, listOf("105 Treats")), face(ROLE_PUPPY, owner, luna, milo, balance = 105))
    }

    @Test
    fun `an owner sees their only puppy's points, and with more only the words`() {
        assertEquals(TrayFace(105, listOf("Luna: 105 Treats")), face(ROLE_OWNER, owner, luna))
        assertEquals(TrayFace(null, listOf("Luna: 105 Treats", "Milo: 45 Treats")), face(ROLE_OWNER, owner, luna, milo))
        assertEquals(TrayFace(), face(ROLE_OWNER, owner))
    }

    @Test
    fun `signed out or in no group there is nothing to say`() {
        assertEquals(TrayFace(), trayFace(null, Strings("en")))
        assertEquals(TrayFace(), face(ROLE_PUPPY, balance = 7, group = null))
    }
}

class TrayArtTest {
    private val source = ImageIO.read(checkNotNull(javaClass.getResource("/icon.png")))

    private fun picture(os: Os, points: Int?) =
        (trayImage(source, 24, os, points) as BaseMultiResolutionImage).resolutionVariants.map { it as BufferedImage }

    private fun alpha(image: BufferedImage, x: Int, y: Int) = image.getRGB(x, y) ushr 24

    @Test
    fun `long numbers are cut to three characters`() {
        assertEquals("0", shortPoints(0))
        assertEquals("999", shortPoints(999))
        assertEquals("1k", shortPoints(1999))
        assertEquals("99k", shortPoints(99_999))
        assertEquals("99k", shortPoints(5_000_000))
        assertEquals("-99", shortPoints(-5000))
    }

    @Test
    fun `every glyph stays inside its square`() {
        for (points in listOf(null, 1, 8, 42, 105, 888, 1000, 50_000)) {
            val bounds = glyph(points, 22.0).bounds2D
            assertTrue(bounds.width > 0 && bounds.height > 0, "$points draws nothing")
            assertTrue(bounds.minX >= 0 && bounds.minY >= 0 && bounds.maxX <= 22 && bounds.maxY <= 22, "$points")
        }
    }

    @Test
    fun `the number is cut out of the paw, and every digit differently`() {
        // The middle of the pad, where a centred 8 has its waist and an empty paw is solid.
        assertTrue(glyph(null, 33.0).contains(16.5, 23.5))
        assertFalse(glyph(8, 33.0).contains(16.5, 23.5))
        val drawings = (0..9).map(::symbolicSvg) + symbolicSvg(1000) + symbolicSvg(-1) + symbolicSvg(null)
        assertEquals(drawings.size, drawings.toSet().size)
    }

    @Test
    fun `the symbolic icon leaves its colour to the panel`() {
        val svg = symbolicSvg(105)
        assertTrue("""id="current-color-scheme"""" in svg)
        assertTrue("""class="ColorScheme-Text" style="fill:currentColor" d="M""" in svg)
        assertNotEquals(svg, symbolicSvg(106))
        assertNotEquals(svg, symbolicSvg(null))
    }

    @Test
    fun `the X11 tray gets no transparency and a menu bar only a black shape`() {
        for (points in listOf(null, 105)) {
            for (image in picture(Os.LINUX, points)) assertEquals(255, alpha(image, 0, 0))
            assertEquals(0, alpha(picture(Os.WINDOWS, points).first(), 0, 0))
            for (image in picture(Os.MACOS, points)) {
                val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
                assertTrue(pixels.all { it and 0xFFFFFF == 0 }, "only black")
                assertTrue(pixels.any { it ushr 24 == 0 } && pixels.any { it ushr 24 == 255 })
            }
        }
        assertEquals(listOf(24, 48, 72), picture(Os.WINDOWS, 105).map { it.width })
    }
}
