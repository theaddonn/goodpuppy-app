package dev.theaddonn.goodpuppy

import com.google.zxing.qrcode.decoder.Decoder
import dev.theaddonn.goodpuppy.ui.screens.qrModules
import kotlin.test.Test
import kotlin.test.assertEquals

class QrScanTest {
    @Test
    fun `an independent decoder reads the invitation codes back`() {
        val links = listOf("ABCD2345", "TESTCODE", "zzzz9999", "Q7", "A".repeat(15))
            .map { "https://goodpuppy.app/join?c=$it" }
        for (link in links) {
            val modules = qrModules(link)
            val image = Array(modules.size) { y -> BooleanArray(modules.size) { x -> modules[y][x] } }
            assertEquals(link, Decoder().decode(image).text)
        }
    }
}
