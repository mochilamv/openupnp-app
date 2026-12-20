package com.openupnp.app.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.openupnp.app.data.AccentMode

@Immutable
data class DlnaExtendedColors(
    val isDark: Boolean,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val divider: Color,
    val cardGrad: Brush,
    val cardBorder: Color,
    val innerGrad: Brush,
    val innerBorder: Color,
    val chipGrad: Brush,
    val chipBorder: Color,
    val iconBoxGrad: Brush,
    val iconBoxBorder: Color,
    val bottomBarGrad: Brush,
    val bottomBarBorder: Color,
    val sheetGrad: Brush,
    val sheetHandle: Color,
    val sheetLabelBg: Color,
    val fieldBg: Color,
    val fieldBorder: Color,
    val accentStart: Color,
    val accentEnd: Color,
    val accentGrad: Brush,
    val accentSolid: Color,
    val accentText: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val accentIconBox: Color,
    val accentBorder: Color,
    val onlineGrad: Brush,
    val onlineBorder: Color,
    val onlineIconBox: Brush,
    val onlineIcon: Color,
    val onlinePillBg: Color,
    val onlinePillText: Color,
    val onlineDot: Color,
    val onlineStatusText: Color,
    val stopCardGrad: Brush,
    val stopBtnGrad: Brush,
    val stopBorder: Color,
    val stopIconBox: Brush,
    val stopAccent: Color,
    val amberGrad: Brush,
    val amberBorder: Color,
    val amberIcon: Color,
    val amberTitle: Color,
    val amberText: Color,
    val amberBtnBorder: Color,
    val amberBtnText: Color,
    val idlePillBg: Color,
    val idlePillText: Color,
    val idleDot: Color,
    val disabledGrad: Brush,
    val disabledBorder: Color,
    val disabledText: Color,
    val switchOffTrack: Color,
    val switchOffBorder: Color,
    val switchOffThumb: Color,
    val errorSurface: Color,
    val errorBorder: Color,
    val errorText: Color,
)

private fun diagonalBrush(start: Color, end: Color): Brush =
    Brush.linearGradient(
        colors = listOf(start, end),
        start = Offset.Zero,
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )

private fun diagonalBrush3(start: Color, mid: Color, end: Color): Brush =
    Brush.linearGradient(
        colors = listOf(start, mid, end),
        start = Offset.Zero,
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )

private fun verticalBrush(top: Color, bottom: Color): Brush =
    Brush.verticalGradient(colors = listOf(top, bottom))

private fun buildExtendedColors(
    isDark: Boolean,
    palette: TonalPaletteArgs,
): DlnaExtendedColors {
    val accentStart = Color(palette.accentStart)
    val accentEnd = Color(palette.accentEnd)
    val accentSolid = Color(palette.accentSolid)
    val accentText = Color(palette.accentText)
    val onAccent = Color(palette.onAccent)

    return DlnaExtendedColors(
        isDark = isDark,
        textPrimary = Color(palette.textPrimary),
        textSecondary = Color(palette.textSecondary),
        textMuted = Color(palette.textMuted),
        divider = if (isDark) Color(0x13FFFFFF) else Color(0x13000000),
        cardGrad = diagonalBrush(Color(palette.cardTop), Color(palette.cardBottom)),
        cardBorder = if (isDark) Color(0x1CFFFFFF) else Color(0x17000000),
        innerGrad = diagonalBrush(Color(palette.innerTop), Color(palette.innerBottom)),
        innerBorder = if (isDark) Color(0x16FFFFFF) else Color(0x14000000),
        chipGrad = diagonalBrush(Color(palette.chipTop), Color(palette.chipBottom)),
        chipBorder = if (isDark) Color(0x1CFFFFFF) else Color(0x18000000),
        iconBoxGrad = if (isDark) {
            diagonalBrush(Color(0x1CFFFFFF), Color(0x08FFFFFF))
        } else {
            diagonalBrush(Color(0x0F000000), Color(0x05000000))
        },
        iconBoxBorder = if (isDark) Color(0x14FFFFFF) else Color(0x0F000000),
        bottomBarGrad = verticalBrush(Color(palette.bottomBarTop), Color(palette.bottomBarBottom)),
        bottomBarBorder = if (isDark) Color(0x17FFFFFF) else Color(0x14000000),
        sheetGrad = verticalBrush(Color(palette.sheetTop), Color(palette.sheetBottom)),
        sheetHandle = if (isDark) Color(0x47FFFFFF) else Color(0x33000000),
        sheetLabelBg = Color(palette.sheetLabelBg),
        fieldBg = if (isDark) Color(0x42000000) else Color(0xB8FFFFFF),
        fieldBorder = if (isDark) Color(0x2EFFFFFF) else Color(0x2E000000),
        accentStart = accentStart,
        accentEnd = accentEnd,
        accentGrad = diagonalBrush(accentStart, accentEnd),
        accentSolid = accentSolid,
        accentText = accentText,
        onAccent = onAccent,
        accentContainer = Color(palette.accentContainer),
        accentIconBox = Color(palette.accentIconBox),
        accentBorder = Color(palette.accentBorder),
        onlineGrad = if (isDark) {
            diagonalBrush3(DarkOnlineTop, DarkOnlineMid, DarkOnlineBot)
        } else {
            diagonalBrush3(LightOnlineTop, LightOnlineMid, LightOnlineBot)
        },
        onlineBorder = if (isDark) DarkOnlineBorder else LightOnlineBorder,
        onlineIconBox = if (isDark) {
            diagonalBrush(DarkOnlineIconTop, DarkOnlineIconBot)
        } else {
            diagonalBrush(LightOnlineIconTop, LightOnlineIconBot)
        },
        onlineIcon = if (isDark) DarkOnlineIcon else LightOnlineIcon,
        onlinePillBg = if (isDark) DarkOnlinePillBg else LightOnlinePillBg,
        onlinePillText = if (isDark) DarkOnlinePillText else LightOnlinePillText,
        onlineDot = if (isDark) DarkOnlineDot else LightOnlineDot,
        onlineStatusText = if (isDark) DarkOnlineStatusText else LightOnlineStatusText,
        stopCardGrad = if (isDark) {
            diagonalBrush3(DarkStopCardTop, DarkStopCardMid, DarkStopCardBot)
        } else {
            diagonalBrush(LightStopCardTop, LightStopCardBot)
        },
        stopBtnGrad = if (isDark) {
            diagonalBrush(DarkStopBtnTop, DarkStopBtnBot)
        } else {
            diagonalBrush(LightStopBtnTop, LightStopBtnBot)
        },
        stopBorder = if (isDark) DarkStopBorder else LightStopBorder,
        stopIconBox = if (isDark) {
            diagonalBrush(DarkStopIconTop, DarkStopIconBot)
        } else {
            diagonalBrush(LightStopIconTop, LightStopIconBot)
        },
        stopAccent = if (isDark) DarkStopAccent else LightStopAccent,
        amberGrad = if (isDark) {
            diagonalBrush3(DarkAmberTop, DarkAmberMid, DarkAmberBot)
        } else {
            diagonalBrush(LightAmberTop, LightAmberBot)
        },
        amberBorder = if (isDark) DarkAmberBorder else LightAmberBorder,
        amberIcon = if (isDark) DarkAmberIcon else LightAmberIcon,
        amberTitle = if (isDark) DarkAmberTitle else LightAmberTitle,
        amberText = if (isDark) DarkAmberText else LightAmberText,
        amberBtnBorder = if (isDark) DarkAmberBtnBorder else LightAmberBtnBorder,
        amberBtnText = if (isDark) DarkAmberBtnText else LightAmberBtnText,
        idlePillBg = if (isDark) Color(0x16FFFFFF) else Color(0x11000000),
        idlePillText = if (isDark) Color(0xFFA5A5B2) else Color(0xFF5B5B68),
        idleDot = if (isDark) Color(0xFF838391) else Color(0xFF7E7E8C),
        disabledGrad = if (isDark) {
            diagonalBrush(Color(0xFF1E1E24), Color(0xFF16161B))
        } else {
            diagonalBrush(Color(0xFFF1F1F4), Color(0xFFE7E7EC))
        },
        disabledBorder = if (isDark) Color(0x0EFFFFFF) else Color(0x0F000000),
        disabledText = if (isDark) Color(0x4DFFFFFF) else Color(0x4D000000),
        switchOffTrack = if (isDark) Color(0x1FFFFFFF) else Color(0x14000000),
        switchOffBorder = if (isDark) Color(0x47FFFFFF) else Color(0x3D000000),
        switchOffThumb = if (isDark) Color(0xFFA1A1AD) else Color(0xFF6F6F7D),
        errorSurface = if (isDark) DarkErrorSurface else LightErrorSurface,
        errorBorder = if (isDark) DarkErrorBorder else LightErrorBorder,
        errorText = if (isDark) DarkErrorText else LightErrorText,
    )
}

val LocalDlnaColors = staticCompositionLocalOf {
    buildExtendedColors(
        isDark = true,
        palette = ColorMath.buildTonalPalette(isDark = true, accentMode = AccentMode.MONO),
    )
}

fun Modifier.gradientCard(
    brush: Brush,
    borderColor: Color,
    shape: Shape,
    borderWidth: Dp = 1.dp,
): Modifier = this
    .clip(shape)
    .background(brush = brush, shape = shape)
    .border(width = borderWidth, color = borderColor, shape = shape)

@Composable
fun OpenUpnpTheme(
    isDarkTheme: Boolean,
    accentMode: AccentMode = AccentMode.MONET,
    customAccentHex: String = "",
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dynamicPrimaryArgb = if (accentMode == AccentMode.MONET && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        remember(context, isDarkTheme) {
            runCatching {
                val scheme = if (isDarkTheme) {
                    dynamicDarkColorScheme(context)
                } else {
                    dynamicLightColorScheme(context)
                }
                scheme.primary.toArgb()
            }.getOrNull()
        }
    } else {
        null
    }

    val palette = remember(isDarkTheme, accentMode, dynamicPrimaryArgb, customAccentHex) {
        ColorMath.buildTonalPalette(
            isDark = isDarkTheme,
            accentMode = accentMode,
            dynamicPrimaryArgb = dynamicPrimaryArgb,
            customAccentHex = customAccentHex,
        )
    }

    val extended = remember(isDarkTheme, palette) {
        buildExtendedColors(isDark = isDarkTheme, palette = palette)
    }

    val colorScheme = remember(isDarkTheme, extended) {
        if (isDarkTheme) {
            darkColorScheme(
                primary = extended.accentSolid,
                onPrimary = extended.onAccent,
                primaryContainer = extended.accentContainer,
                onPrimaryContainer = extended.accentText,
                secondary = extended.accentSolid,
                onSecondary = extended.onAccent,
                secondaryContainer = Color(0xFF1A1A20),
                onSecondaryContainer = extended.textPrimary,
                background = PretoBackground,
                onBackground = extended.textPrimary,
                surface = PretoBackground,
                onSurface = extended.textPrimary,
                surfaceVariant = Color(0xFF1A1A20),
                onSurfaceVariant = extended.textSecondary,
                surfaceContainerLowest = PretoBackground,
                surfaceContainerLow = Color(0xFF121216),
                surfaceContainer = Color(0xFF17171E),
                surfaceContainerHigh = Color(0xFF202028),
                outline = extended.fieldBorder,
                outlineVariant = extended.cardBorder,
                error = extended.errorText,
                onError = PretoBackground,
            )
        } else {
            lightColorScheme(
                primary = extended.accentSolid,
                onPrimary = extended.onAccent,
                primaryContainer = extended.accentContainer,
                onPrimaryContainer = extended.accentText,
                secondary = extended.accentSolid,
                onSecondary = extended.onAccent,
                secondaryContainer = Color(0xFFECECF2),
                onSecondaryContainer = extended.textPrimary,
                background = BrancoBackground,
                onBackground = extended.textPrimary,
                surface = BrancoBackground,
                onSurface = extended.textPrimary,
                surfaceVariant = Color(0xFFF6F6FA),
                onSurfaceVariant = extended.textSecondary,
                surfaceContainerLowest = BrancoBackground,
                surfaceContainerLow = Color(0xFFFAFAFC),
                surfaceContainer = Color(0xFFF2F2F7),
                surfaceContainerHigh = Color(0xFFEAEAF1),
                outline = extended.fieldBorder,
                outlineVariant = extended.cardBorder,
                error = extended.errorText,
                onError = BrancoBackground,
            )
        }
    }

    CompositionLocalProvider(LocalDlnaColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DlnaTypography,
            content = content,
        )
    }
}
