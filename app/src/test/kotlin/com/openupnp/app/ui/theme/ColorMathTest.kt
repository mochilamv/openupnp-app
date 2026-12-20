package com.openupnp.app.ui.theme

import com.openupnp.app.data.AccentMode
import com.openupnp.app.data.HexColorValidator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ColorMathTest {
    @Test
    fun hexValidatorNormalizesAndRejectsInvalidInputs() {
        assertEquals("", HexColorValidator.normalize("   "))
        assertEquals("#38BDF8", HexColorValidator.normalize("38bdf8"))
        assertEquals("#8B5CF6", HexColorValidator.normalize(" #8b5cf6 "))

        assertTrue(HexColorValidator.isValid("#38BDF8"))
        assertTrue(HexColorValidator.isValid("abcdef"))
        assertFalse(HexColorValidator.isValid(""))
        assertFalse(HexColorValidator.isValid("#FFF"))
        assertFalse(HexColorValidator.isValid("#GGGGGG"))
        assertFalse(HexColorValidator.isValid("#1234567"))

        assertEquals(0xFF38BDF8.toInt(), HexColorValidator.parseArgbOrNull("#38bdf8"))
        assertNull(HexColorValidator.parseArgbOrNull("#XYZ123"))
    }

    @Test
    fun tonalPaletteKeepsPureBlackAndWhiteCanvasAndReadableContrast() {
        val darkMono = ColorMath.buildTonalPalette(isDark = true, accentMode = AccentMode.MONO)
        assertEquals(0xFF000000.toInt(), darkMono.appBg)
        assertTrue(ColorMath.contrastRatio(darkMono.onAccent, darkMono.accentSolid) >= 7.0)

        val lightMono = ColorMath.buildTonalPalette(isDark = false, accentMode = AccentMode.MONO)
        assertEquals(0xFFFFFFFF.toInt(), lightMono.appBg)
        assertTrue(ColorMath.contrastRatio(lightMono.onAccent, lightMono.accentSolid) >= 7.0)

        val darkHex = ColorMath.buildTonalPalette(
            isDark = true,
            accentMode = AccentMode.HEX,
            customAccentHex = "#38BDF8",
        )
        assertEquals(0xFF000000.toInt(), darkHex.appBg)
        assertTrue(ColorMath.contrastRatio(darkHex.onAccent, darkHex.accentSolid) >= 4.5)

        val lightHex = ColorMath.buildTonalPalette(
            isDark = false,
            accentMode = AccentMode.HEX,
            customAccentHex = "#FACC15",
        )
        assertEquals(0xFFFFFFFF.toInt(), lightHex.appBg)
        assertTrue(ColorMath.contrastRatio(lightHex.onAccent, lightHex.accentSolid) >= 4.5)

        // Invalid HEX falls back cleanly to MONO.
        val fallback = ColorMath.buildTonalPalette(
            isDark = true,
            accentMode = AccentMode.HEX,
            customAccentHex = "#BAD",
        )
        assertEquals(darkMono.accentSolid, fallback.accentSolid)
    }

    @Test
    fun monetPaletteTintsSurfacesFromSystemSeed() {
        val blueSeed = 0xFF5FA8E8.toInt()
        val monetDark = ColorMath.buildTonalPalette(
            isDark = true,
            accentMode = AccentMode.MONET,
            dynamicPrimaryArgb = blueSeed,
        )
        val monoDark = ColorMath.buildTonalPalette(isDark = true, accentMode = AccentMode.MONO)
        assertEquals(0xFF000000.toInt(), monetDark.appBg)
        assertNotEquals(monoDark.cardTop, monetDark.cardTop)
        assertTrue(ColorMath.contrastRatio(monetDark.onAccent, monetDark.accentSolid) >= 4.5)

        val monetLight = ColorMath.buildTonalPalette(
            isDark = false,
            accentMode = AccentMode.MONET,
            dynamicPrimaryArgb = blueSeed,
        )
        assertEquals(0xFFFFFFFF.toInt(), monetLight.appBg)
        assertTrue(ColorMath.contrastRatio(monetLight.onAccent, monetLight.accentSolid) >= 4.5)
    }

    @Test
    fun enforcesWcagAaContrastAcrossAllHexAndMonetSeeds() {
        val trickyHexSeeds = listOf(
            "#6050F8",
            "#F008C8",
            "#000008",
            "#106810",
            "#E878F0",
            "#D8D818",
            "#FFFF00",
            "#0000FF",
            "#00FF00",
            "#FF0000",
            "#00FFFF",
            "#FFFFFF",
            "#000000",
        )
        for (isDark in listOf(true, false)) {
            for (hex in trickyHexSeeds) {
                val p = ColorMath.buildTonalPalette(isDark = isDark, accentMode = AccentMode.HEX, customAccentHex = hex)
                assertTrue(
                    ColorMath.contrastRatio(p.onAccent, p.accentStart) >= 4.5,
                    "HEX $hex dark=$isDark accentStart contrast < 4.5",
                )
                assertTrue(
                    ColorMath.contrastRatio(p.onAccent, p.accentEnd) >= 4.5,
                    "HEX $hex dark=$isDark accentEnd contrast < 4.5",
                )
                assertTrue(
                    ColorMath.contrastRatio(p.onAccent, p.accentSolid) >= 4.5,
                    "HEX $hex dark=$isDark accentSolid contrast < 4.5",
                )
                assertTrue(
                    ColorMath.contrastRatio(p.accentText, p.appBg) >= 4.5,
                    "HEX $hex dark=$isDark accentText/appBg contrast < 4.5",
                )
                assertTrue(
                    ColorMath.contrastRatio(p.accentText, p.cardTop) >= 4.5,
                    "HEX $hex dark=$isDark accentText/cardTop contrast < 4.5",
                )
                assertTrue(
                    ColorMath.contrastRatio(p.accentText, p.cardBottom) >= 4.5,
                    "HEX $hex dark=$isDark accentText/cardBottom contrast < 4.5",
                )
            }

            for (hue in 0 until 360 step 15) {
                for (sat in listOf(0.0, 25.0, 45.0, 80.0)) {
                    val seed = ColorMath.hslToArgb(hue.toDouble(), sat, 50.0)
                    val p = ColorMath.buildTonalPalette(
                        isDark = isDark,
                        accentMode = AccentMode.MONET,
                        dynamicPrimaryArgb = seed,
                    )
                    assertTrue(ColorMath.contrastRatio(p.onAccent, p.accentStart) >= 4.5)
                    assertTrue(ColorMath.contrastRatio(p.onAccent, p.accentEnd) >= 4.5)
                    assertTrue(ColorMath.contrastRatio(p.onAccent, p.accentSolid) >= 4.5)
                    assertTrue(ColorMath.contrastRatio(p.accentText, p.appBg) >= 4.5)
                    assertTrue(ColorMath.contrastRatio(p.accentText, p.cardTop) >= 4.5)
                    assertTrue(ColorMath.contrastRatio(p.accentText, p.cardBottom) >= 4.5)
                }
            }
        }
    }
}
