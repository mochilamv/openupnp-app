package com.openupnp.app.ui.theme

import com.openupnp.app.data.AccentMode
import com.openupnp.app.data.HexColorValidator
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class HslColor(
    val h: Double,
    val s: Double,
    val l: Double,
)

data class TonalPaletteArgs(
    val appBg: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textMuted: Int,
    val cardTop: Int,
    val cardBottom: Int,
    val innerTop: Int,
    val innerBottom: Int,
    val chipTop: Int,
    val chipBottom: Int,
    val bottomBarTop: Int,
    val bottomBarBottom: Int,
    val sheetTop: Int,
    val sheetBottom: Int,
    val sheetLabelBg: Int,
    val accentStart: Int,
    val accentEnd: Int,
    val accentSolid: Int,
    val accentText: Int,
    val onAccent: Int,
    val accentContainer: Int,
    val accentIconBox: Int,
    val accentBorder: Int,
)

/**
 * Pure JVM color math matching the OpenUPnP tonal engine specification.
 * Computes WCAG-aware foreground ink and subtle surface gradients from any seed color.
 */
object ColorMath {
    const val DEFAULT_HEX_FALLBACK = 0xFF8B5CF6.toInt()
    const val INK_DARK = 0xFF000000.toInt()
    const val INK_LIGHT = 0xFFFFFFFF.toInt()

    fun argb(a: Int, r: Int, g: Int, b: Int): Int {
        val ca = a.coerceIn(0, 255)
        val cr = r.coerceIn(0, 255)
        val cg = g.coerceIn(0, 255)
        val cb = b.coerceIn(0, 255)
        return (ca shl 24) or (cr shl 16) or (cg shl 8) or cb
    }

    fun withAlpha(rgbColor: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        return (a shl 24) or (rgbColor and 0x00FFFFFF)
    }

    fun argbToHsl(color: Int): HslColor {
        val r = ((color shr 16) and 0xFF) / 255.0
        val g = ((color shr 8) and 0xFF) / 255.0
        val b = (color and 0xFF) / 255.0

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val l = (maxC + minC) / 2.0
        var h = 0.0
        var s = 0.0

        if (maxC != minC) {
            val d = maxC - minC
            s = if (l > 0.5) d / (2.0 - maxC - minC) else d / (maxC + minC)
            h = when (maxC) {
                r -> ((g - b) / d) + (if (g < b) 6.0 else 0.0)
                g -> ((b - r) / d) + 2.0
                else -> ((r - g) / d) + 4.0
            }
            h /= 6.0
        }
        return HslColor(h = h * 360.0, s = s * 100.0, l = l * 100.0)
    }

    fun hslToArgb(h: Double, s: Double, l: Double, alpha: Int = 255): Int {
        val hn = ((h % 360.0) + 360.0) % 360.0
        val sn = s.coerceIn(0.0, 100.0) / 100.0
        val ln = l.coerceIn(0.0, 100.0) / 100.0
        val c = (1.0 - abs(2.0 * ln - 1.0)) * sn
        val x = c * (1.0 - abs(((hn / 60.0) % 2.0) - 1.0))
        val m = ln - c / 2.0

        val (r1, g1, b1) = when {
            hn < 60.0 -> Triple(c, x, 0.0)
            hn < 120.0 -> Triple(x, c, 0.0)
            hn < 180.0 -> Triple(0.0, c, x)
            hn < 240.0 -> Triple(0.0, x, c)
            hn < 300.0 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        return argb(
            a = alpha,
            r = ((r1 + m) * 255.0).roundToInt(),
            g = ((g1 + m) * 255.0).roundToInt(),
            b = ((b1 + m) * 255.0).roundToInt(),
        )
    }

    fun relativeLuminance(color: Int): Double {
        fun channel(shift: Int): Double {
            val c = ((color shr shift) and 0xFF) / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    fun contrastRatio(fg: Int, bg: Int): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun pickOnColorArgb(bgColor: Int): Int =
        if (contrastRatio(INK_DARK, bgColor) >= contrastRatio(INK_LIGHT, bgColor)) {
            INK_DARK
        } else {
            INK_LIGHT
        }

    fun pickOnGradientArgb(startColor: Int, endColor: Int): Int {
        val darkMin = min(contrastRatio(INK_DARK, startColor), contrastRatio(INK_DARK, endColor))
        val lightMin = min(contrastRatio(INK_LIGHT, startColor), contrastRatio(INK_LIGHT, endColor))
        return if (darkMin >= lightMin) INK_DARK else INK_LIGHT
    }

    private fun adjustLightnessForContrast(
        h: Double,
        s: Double,
        initialL: Double,
        against: IntArray,
        minRatio: Double,
        pushLighter: Boolean,
    ): Pair<Double, Int> {
        fun minContrast(color: Int): Double {
            var worst = Double.POSITIVE_INFINITY
            for (bg in against) {
                val c = contrastRatio(color, bg)
                if (c < worst) worst = c
            }
            return worst
        }

        val initialColor = hslToArgb(h, s, initialL)
        if (minContrast(initialColor) >= minRatio) {
            return initialL to initialColor
        }

        var lo = if (pushLighter) initialL else 0.0
        var hi = if (pushLighter) 100.0 else initialL
        var bestL = if (pushLighter) 100.0 else 0.0
        repeat(16) {
            val mid = (lo + hi) / 2.0
            val cand = hslToArgb(h, s, mid)
            val ok = minContrast(cand) >= minRatio
            if (pushLighter) {
                if (ok) {
                    bestL = mid
                    hi = mid
                } else {
                    lo = mid
                }
            } else {
                if (ok) {
                    bestL = mid
                    lo = mid
                } else {
                    hi = mid
                }
            }
        }
        return bestL to hslToArgb(h, s, bestL)
    }

    private data class AccentRamp(
        val start: Int,
        val end: Int,
        val solid: Int,
        val onAccent: Int,
    )

    private fun enforceAccentGradientContrast(
        h: Double,
        sStart: Double,
        lStart: Double,
        sEnd: Double,
        lEnd: Double,
        minRatio: Double = 4.6,
    ): AccentRamp {
        val sMid = (sStart + sEnd) / 2.0
        var cStart = hslToArgb(h, sStart, lStart)
        var cEnd = hslToArgb(h, sEnd, lEnd)
        var cSolid = hslToArgb(h, sMid, (lStart + lEnd) / 2.0)

        val darkMin = min(
            contrastRatio(INK_DARK, cStart),
            min(contrastRatio(INK_DARK, cEnd), contrastRatio(INK_DARK, cSolid)),
        )
        val lightMin = min(
            contrastRatio(INK_LIGHT, cStart),
            min(contrastRatio(INK_LIGHT, cEnd), contrastRatio(INK_LIGHT, cSolid)),
        )

        if (darkMin >= minRatio || lightMin >= minRatio) {
            val onAcc = if (darkMin >= lightMin) INK_DARK else INK_LIGHT
            return AccentRamp(cStart, cEnd, cSolid, onAcc)
        }

        return if (darkMin >= lightMin) {
            val darkArr = intArrayOf(INK_DARK)
            val (nlStart, adjStart) = adjustLightnessForContrast(h, sStart, lStart, darkArr, minRatio, pushLighter = true)
            val (nlEnd, adjEnd) = adjustLightnessForContrast(h, sEnd, lEnd, darkArr, minRatio, pushLighter = true)
            val (_, adjSolid) = adjustLightnessForContrast(h, sMid, (nlStart + nlEnd) / 2.0, darkArr, minRatio, pushLighter = true)
            AccentRamp(adjStart, adjEnd, adjSolid, INK_DARK)
        } else {
            val lightArr = intArrayOf(INK_LIGHT)
            val (nlStart, adjStart) = adjustLightnessForContrast(h, sStart, lStart, lightArr, minRatio, pushLighter = false)
            val (nlEnd, adjEnd) = adjustLightnessForContrast(h, sEnd, lEnd, lightArr, minRatio, pushLighter = false)
            val (_, adjSolid) = adjustLightnessForContrast(h, sMid, (nlStart + nlEnd) / 2.0, lightArr, minRatio, pushLighter = false)
            AccentRamp(adjStart, adjEnd, adjSolid, INK_LIGHT)
        }
    }

    fun buildTonalPalette(
        isDark: Boolean,
        accentMode: AccentMode,
        dynamicPrimaryArgb: Int? = null,
        customAccentHex: String = "",
    ): TonalPaletteArgs {
        val appBg = if (isDark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        val textPrimary = if (isDark) 0xFFFFFFFF.toInt() else 0xFF16161C.toInt()
        val textSecondary = if (isDark) 0xFFC8C8C8.toInt() else 0xFF575764.toInt()
        val textMuted = if (isDark) 0xFF9E9E9E.toInt() else 0xFF747482.toInt()

        // Default pure AMOLED black surfaces in dark mode; soft light surfaces in light mode.
        var cardTop = if (isDark) 0xFF000000.toInt() else 0xFFFAFAFC.toInt()
        var cardBottom = if (isDark) 0xFF000000.toInt() else 0xFFE7E7EE.toInt()
        var innerTop = if (isDark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        var innerBottom = if (isDark) 0xFF000000.toInt() else 0xFFE3E3EB.toInt()
        var chipTop = if (isDark) 0xFF000000.toInt() else 0xFFF9F9FC.toInt()
        var chipBottom = if (isDark) 0xFF000000.toInt() else 0xFFE6E6EE.toInt()
        var bottomBarTop = if (isDark) 0xFF000000.toInt() else 0xFFFAFAFC.toInt()
        var bottomBarBottom = if (isDark) 0xFF000000.toInt() else 0xFFEAEAF1.toInt()
        var sheetTop = if (isDark) 0xFF000000.toInt() else 0xFFFCFCFE.toInt()
        var sheetBottom = if (isDark) 0xFF000000.toInt() else 0xFFEAEAF0.toInt()
        var sheetLabelBg = if (isDark) 0xFF000000.toInt() else 0xFFF7F7FA.toInt()

        val effectiveMode = when {
            accentMode == AccentMode.HEX && !HexColorValidator.isValid(customAccentHex) -> AccentMode.MONO
            accentMode == AccentMode.MONET && dynamicPrimaryArgb == null -> AccentMode.MONO
            else -> accentMode
        }

        val accentStart: Int
        val accentEnd: Int
        val accentSolid: Int
        val accentText: Int
        val onAccent: Int
        val accentContainer: Int
        val accentIconBox: Int
        val accentBorder: Int

        when (effectiveMode) {
            AccentMode.MONO -> {
                if (isDark) {
                    accentStart = 0xFFFFFFFF.toInt()
                    accentEnd = 0xFFFFFFFF.toInt()
                    accentSolid = 0xFFFFFFFF.toInt()
                    accentText = 0xFFFFFFFF.toInt()
                    onAccent = 0xFF000000.toInt()
                    accentContainer = 0xFF000000.toInt()
                    accentIconBox = withAlpha(0xFF000000.toInt(), 0.14f)
                    accentBorder = 0xFFFFFFFF.toInt()
                } else {
                    accentStart = 0xFF3A3A44.toInt()
                    accentEnd = 0xFF17171C.toInt()
                    accentSolid = 0xFF222228.toInt()
                    accentText = 0xFF202027.toInt()
                    onAccent = 0xFFF7F7FA.toInt()
                    accentContainer = withAlpha(0xFF18181E.toInt(), 0.10f)
                    accentIconBox = withAlpha(0xFFFFFFFF.toInt(), 0.16f)
                    accentBorder = withAlpha(0xFF000000.toInt(), 0.16f)
                }
            }

            AccentMode.MONET -> {
                val seed = dynamicPrimaryArgb ?: DEFAULT_HEX_FALLBACK
                val hsl = argbToHsl(seed)
                val h = hsl.h
                // Scale surface tint by seed saturation so neutral wallpapers remain calm and tinted ones match Monet.
                val satScale = (hsl.s / 45.0).coerceIn(0.15, 1.0)

                if (isDark) {
                    cardTop = hslToArgb(h, 24.0 * satScale, 6.0)
                    cardBottom = hslToArgb(h, 18.0 * satScale, 2.5)
                    innerTop = hslToArgb(h, 24.0 * satScale, 8.0)
                    innerBottom = hslToArgb(h, 18.0 * satScale, 3.5)
                    chipTop = hslToArgb(h, 22.0 * satScale, 7.0)
                    chipBottom = hslToArgb(h, 16.0 * satScale, 3.0)
                    bottomBarTop = hslToArgb(h, 18.0 * satScale, 4.0)
                    bottomBarBottom = hslToArgb(h, 14.0 * satScale, 1.5)
                    sheetTop = hslToArgb(h, 20.0 * satScale, 6.0)
                    sheetBottom = hslToArgb(h, 14.0 * satScale, 2.0)
                    sheetLabelBg = hslToArgb(h, 18.0 * satScale, 5.0)

                    val ssEff = satScale.coerceAtLeast(0.25)
                    val ramp = enforceAccentGradientContrast(
                        h = h,
                        sStart = 76.0 * ssEff,
                        lStart = 86.0,
                        sEnd = 58.0 * ssEff,
                        lEnd = 69.0,
                    )
                    accentStart = ramp.start
                    accentEnd = ramp.end
                    accentSolid = ramp.solid
                    accentText = adjustLightnessForContrast(
                        h = h,
                        s = 72.0 * ssEff,
                        initialL = 84.0,
                        against = intArrayOf(appBg, cardTop, cardBottom),
                        minRatio = 4.6,
                        pushLighter = true,
                    ).second
                    onAccent = ramp.onAccent
                    accentContainer = withAlpha(accentSolid, 0.18f)
                    accentIconBox = if (onAccent == INK_DARK) {
                        withAlpha(0xFF000000.toInt(), 0.16f)
                    } else {
                        withAlpha(0xFFFFFFFF.toInt(), 0.18f)
                    }
                    accentBorder = withAlpha(accentSolid, 0.28f)
                } else {
                    cardTop = hslToArgb(h, 28.0 * satScale, 98.0)
                    cardBottom = hslToArgb(h, 26.0 * satScale, 91.0)
                    innerTop = hslToArgb(h, 22.0 * satScale, 99.5)
                    innerBottom = hslToArgb(h, 26.0 * satScale, 90.0)
                    chipTop = hslToArgb(h, 26.0 * satScale, 98.0)
                    chipBottom = hslToArgb(h, 26.0 * satScale, 91.0)
                    bottomBarTop = hslToArgb(h, 22.0 * satScale, 98.5)
                    bottomBarBottom = hslToArgb(h, 24.0 * satScale, 92.5)
                    sheetTop = hslToArgb(h, 24.0 * satScale, 98.5)
                    sheetBottom = hslToArgb(h, 24.0 * satScale, 92.0)
                    sheetLabelBg = hslToArgb(h, 24.0 * satScale, 96.5)

                    val ssEff = satScale.coerceAtLeast(0.25)
                    val ramp = enforceAccentGradientContrast(
                        h = h,
                        sStart = 50.0 * ssEff,
                        lStart = 50.0,
                        sEnd = 46.0 * ssEff,
                        lEnd = 36.0,
                    )
                    accentStart = ramp.start
                    accentEnd = ramp.end
                    accentSolid = ramp.solid
                    accentText = adjustLightnessForContrast(
                        h = h,
                        s = 50.0 * ssEff,
                        initialL = 38.0,
                        against = intArrayOf(appBg, cardTop, cardBottom),
                        minRatio = 4.6,
                        pushLighter = false,
                    ).second
                    onAccent = ramp.onAccent
                    accentContainer = withAlpha(accentSolid, 0.13f)
                    accentIconBox = if (onAccent == INK_DARK) {
                        withAlpha(0xFF000000.toInt(), 0.12f)
                    } else {
                        withAlpha(0xFFFFFFFF.toInt(), 0.22f)
                    }
                    accentBorder = withAlpha(accentSolid, 0.24f)
                }
            }

            AccentMode.HEX -> {
                val seed = HexColorValidator.parseArgbOrNull(customAccentHex) ?: DEFAULT_HEX_FALLBACK
                val hsl = argbToHsl(seed)
                val s = hsl.s.coerceIn(20.0, 78.0)
                if (isDark) {
                    val ramp = enforceAccentGradientContrast(
                        h = hsl.h,
                        sStart = (s + 6.0).coerceAtMost(82.0),
                        lStart = (hsl.l + 12.0).coerceIn(58.0, 80.0),
                        sEnd = s,
                        lEnd = (hsl.l - 9.0).coerceIn(36.0, 62.0),
                    )
                    accentStart = ramp.start
                    accentEnd = ramp.end
                    accentSolid = ramp.solid
                    accentText = adjustLightnessForContrast(
                        h = hsl.h,
                        s = (s + 6.0).coerceAtMost(82.0),
                        initialL = (hsl.l + 14.0).coerceIn(66.0, 84.0),
                        against = intArrayOf(appBg, cardTop, cardBottom),
                        minRatio = 4.6,
                        pushLighter = true,
                    ).second
                    onAccent = ramp.onAccent
                    accentContainer = withAlpha(accentSolid, 0.18f)
                    accentIconBox = if (onAccent == INK_DARK) {
                        withAlpha(0xFF000000.toInt(), 0.15f)
                    } else {
                        withAlpha(0xFFFFFFFF.toInt(), 0.18f)
                    }
                    accentBorder = withAlpha(accentSolid, 0.34f)
                } else {
                    val ramp = enforceAccentGradientContrast(
                        h = hsl.h,
                        sStart = s,
                        lStart = (hsl.l + 4.0).coerceIn(40.0, 58.0),
                        sEnd = s,
                        lEnd = (hsl.l - 12.0).coerceIn(24.0, 42.0),
                    )
                    accentStart = ramp.start
                    accentEnd = ramp.end
                    accentSolid = ramp.solid
                    accentText = adjustLightnessForContrast(
                        h = hsl.h,
                        s = (s + 4.0).coerceAtMost(78.0),
                        initialL = (hsl.l - 6.0).coerceIn(26.0, 40.0),
                        against = intArrayOf(appBg, cardTop, cardBottom),
                        minRatio = 4.6,
                        pushLighter = false,
                    ).second
                    onAccent = ramp.onAccent
                    accentContainer = withAlpha(accentSolid, 0.14f)
                    accentIconBox = if (onAccent == INK_DARK) {
                        withAlpha(0xFF000000.toInt(), 0.12f)
                    } else {
                        withAlpha(0xFFFFFFFF.toInt(), 0.20f)
                    }
                    accentBorder = withAlpha(accentSolid, 0.26f)
                }
            }
        }

        return TonalPaletteArgs(
            appBg = appBg,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            textMuted = textMuted,
            cardTop = cardTop,
            cardBottom = cardBottom,
            innerTop = innerTop,
            innerBottom = innerBottom,
            chipTop = chipTop,
            chipBottom = chipBottom,
            bottomBarTop = bottomBarTop,
            bottomBarBottom = bottomBarBottom,
            sheetTop = sheetTop,
            sheetBottom = sheetBottom,
            sheetLabelBg = sheetLabelBg,
            accentStart = accentStart,
            accentEnd = accentEnd,
            accentSolid = accentSolid,
            accentText = accentText,
            onAccent = onAccent,
            accentContainer = accentContainer,
            accentIconBox = accentIconBox,
            accentBorder = accentBorder,
        )
    }
}
