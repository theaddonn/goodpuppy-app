package dev.theaddonn.goodpuppy.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import dev.theaddonn.goodpuppy.R

/** The CSS custom properties of the website, same names. */
data class Palette(
    val bg: Color,
    val tx: Color,
    val sub: Color,
    val card: Color,
    val bd: Color,
    val ac: Color,
    val ghost: Color,
    val chip: Color,
    val pk: Color,
    val up: Color,
    val dn: Color,
    val balbg: Color,
    val baltx: Color,
    val dis: Color,
    val ph: Color,
    val dark: Boolean,
)

private fun c(hex: Long) = Color(0xFF000000 or hex)

private fun light(
    bg: Long, tx: Long, sub: Long, bd: Long, ac: Long, chip: Long, pk: Long, ph: Long,
) = Palette(
    bg = c(bg), tx = c(tx), sub = c(sub), card = Color.White, bd = c(bd), ac = c(ac), ghost = c(ac),
    chip = c(chip), pk = c(pk), up = c(0x1F7A4D), dn = c(0xB3261E), balbg = c(pk), baltx = c(tx),
    dis = c(bd), ph = c(ph), dark = false,
)

private fun Palette.night(
    bg: Long, tx: Long, sub: Long, card: Long, bd: Long, ghost: Long, chip: Long, ph: Long,
) = copy(
    bg = c(bg), tx = c(tx), sub = c(sub), card = c(card), bd = c(bd), ghost = c(ghost), chip = c(chip),
    up = c(0x7FD6A5), dn = c(0xFF9A94), balbg = ac, baltx = Color.White, dis = c(bd), ph = c(ph), dark = true,
)

/** Swatch order of the settings screen. */
val PALETTES = listOf("rosa", "lavanda", "menta", "cielo", "mandarina", "grafito")

private fun lightPalette(name: String) = when (name) {
    "lavanda" -> light(0xF6F2FF, 0x2E2540, 0x50466A, 0xD9CEF0, 0x6D4AC2, 0xE9E0FF, 0xCDBBF5, 0x6F6585)
    "menta" -> light(0xEEF8F3, 0x17332B, 0x3C5A50, 0xC4E3D6, 0x0F766E, 0xD5F0E4, 0xA9E3CB, 0x5F7B71)
    "cielo" -> light(0xEEF5FF, 0x172B4D, 0x3F5478, 0xC9DAF5, 0x1E5BB8, 0xDCE9FF, 0xA9C7F5, 0x62779C)
    "mandarina" -> light(0xFFF4E5, 0x3A2410, 0x6B4A2B, 0xF0D3AE, 0xB45309, 0xFFE6C2, 0xFFCB85, 0x85674A)
    "grafito" -> light(0xF3F3F5, 0x1F2430, 0x4B5264, 0xD5D8E0, 0x3F4A66, 0xE4E7EF, 0xC9CFDD, 0x6A7185)
    else -> light(0xFFF6EC, 0x3B2A2A, 0x5E4646, 0xEBC9B8, 0xC2385F, 0xFFE4EA, 0xFFB3C1, 0x7A6262)
}

fun palette(name: String, dark: Boolean): Palette {
    val base = lightPalette(name)
    if (!dark) return base
    return when (name) {
        "lavanda" -> base.night(0x1C1828, 0xF3EEFF, 0xCFC6E6, 0x2A2540, 0x4A4268, 0xBCA6FF, 0x3A3160, 0xB3A9CE)
        "menta" -> base.night(0x12211C, 0xE8F7F0, 0xBEDACD, 0x1D332B, 0x355A4B, 0x6FD6B5, 0x24473A, 0x9DBFAF)
        "cielo" -> base.night(0x121A2B, 0xEAF1FF, 0xBFCDEB, 0x1C2740, 0x35476E, 0x86B2FF, 0x243457, 0x9DB0D6)
        "mandarina" -> base.night(0x231A10, 0xFFF0DC, 0xE3CBA8, 0x35271A, 0x5E4529, 0xFFB45E, 0x4A3419, 0xC7AE8C)
        "grafito" -> base.night(0x16181D, 0xECEFF5, 0xC0C6D4, 0x232730, 0x3B4150, 0xA9B6E0, 0x2E3442, 0xA0A7B8)
        else -> base.night(0x231A1E, 0xFFF1E8, 0xD9C2C2, 0x33262C, 0x5A4350, 0xFF8FA8, 0x4A2733, 0xC9B0B0)
    }
}

fun paletteAccent(name: String): Int = lightPalette(name).ac.toArgb()

val LocalPalette = staticCompositionLocalOf { palette("rosa", false) }

val colors: Palette
    @Composable @ReadOnlyComposable
    get() = LocalPalette.current

private fun nunito(weight: Int) = Font(
    R.font.nunito,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Nunito = FontFamily(nunito(400), nunito(500), nunito(600), nunito(700), nunito(800))

/** Nunito's `line-height: normal`. */
const val NATURAL_LINE = 1.364f

/** A CSS `font` shorthand: size in px (= sp), weight, and line height as a multiple. */
fun font(size: Int, weight: Int, color: Color = Color.Unspecified, line: Float = NATURAL_LINE) = TextStyle(
    color = color,
    fontFamily = Nunito,
    fontSize = size.sp,
    fontWeight = FontWeight(weight),
    lineHeight = (size * line).sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)
