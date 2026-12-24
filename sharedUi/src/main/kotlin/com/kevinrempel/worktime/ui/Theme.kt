package com.kevinrempel.worktime.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.kevinrempel.worktime.data.Place

/** App colors, same values as the HTML mockup (v3). */
@Immutable
data class WtColors(
    val bg: Color, val card: Color, val card2: Color, val ink: Color, val ink2: Color, val line: Color,
    val accent: Color, val onAccent: Color, val accentInk: Color,
    val lav: Color, val onLav: Color,
    val office: Color, val onOffice: Color, val cOffice: Color,
    val home: Color, val onHome: Color, val cHome: Color,
    val lab: Color, val onLab: Color, val cLab: Color,
    val butter: Color, val onButter: Color,
    val rose: Color, val onRose: Color,
    val grey: Color, val onGrey: Color,
    val pos: Color, val neg: Color, val errBg: Color, val onErr: Color,
    val inv: Color, val onInv: Color,
    val cLine: Color, val grid: Color, val track: Color, val breakDot: Color, val travel: Color,
)

val LightWt = WtColors(
    bg = Color(0xFFF4F4F8), card = Color.White, card2 = Color(0xFFEFEFF5), ink = Color(0xFF1E2130), ink2 = Color(0xFF5C6072), line = Color(0xFFE3E3EC),
    accent = Color(0xFF2A2E3D), onAccent = Color.White, accentInk = Color(0xFF4B55C0),
    lav = Color(0xFFE9E5FB), onLav = Color(0xFF3A2F72),
    office = Color(0xFFDCE7FF), onOffice = Color(0xFF1B3A80), cOffice = Color(0xFF4C7BE0),
    home = Color(0xFFFFE3D0), onHome = Color(0xFF7A3A12), cHome = Color(0xFFEE8A4C),
    lab = Color(0xFFF5DDF6), onLab = Color(0xFF66206E), cLab = Color(0xFFB65CC4),
    butter = Color(0xFFFFF1C4), onButter = Color(0xFF5C4510),
    rose = Color(0xFFFBDDE6), onRose = Color(0xFF6E2238),
    grey = Color(0xFFECEBF2), onGrey = Color(0xFF44475A),
    pos = Color(0xFF1E7B4F), neg = Color(0xFFC2412F), errBg = Color(0xFFFBDDDA), onErr = Color(0xFF5C1610),
    inv = Color(0xFF2A2E3D), onInv = Color(0xFFF2F3F8),
    cLine = Color(0xFF6A5BD6), grid = Color(0xFFE6E6EE), track = Color(0x9EFFFFFF), breakDot = Color(0xFFE2B93B), travel = Color(0xFFA0A4B4),
)

val DarkWt = WtColors(
    bg = Color(0xFF121318), card = Color(0xFF1C1D24), card2 = Color(0xFF262832), ink = Color(0xFFECEDF3), ink2 = Color(0xFFA6A9B8), line = Color(0xFF2B2D38),
    accent = Color(0xFFE8E9F2), onAccent = Color(0xFF1C1D24), accentInk = Color(0xFFA9B1FF),
    lav = Color(0xFF2B2747), onLav = Color(0xFFDCD5FF),
    office = Color(0xFF1E2B48), onOffice = Color(0xFFCFDDFF), cOffice = Color(0xFF6E95F0),
    home = Color(0xFF42291A), onHome = Color(0xFFFFD6BC), cHome = Color(0xFFF59A62),
    lab = Color(0xFF3D2140), onLab = Color(0xFFF8D2FC), cLab = Color(0xFFD07EDC),
    butter = Color(0xFF3B331A), onButter = Color(0xFFFFEBB0),
    rose = Color(0xFF42232E), onRose = Color(0xFFFFD0DE),
    grey = Color(0xFF2A2B33), onGrey = Color(0xFFC9CBD6),
    pos = Color(0xFF7FD6A6), neg = Color(0xFFFF9A8F), errBg = Color(0xFF4A1E1A), onErr = Color(0xFFFFD9D4),
    inv = Color(0xFFE8E9F2), onInv = Color(0xFF1C1D24),
    cLine = Color(0xFF9C8FF0), grid = Color(0xFF2B2D38), track = Color(0x1AFFFFFF), breakDot = Color(0xFFE2B93B), travel = Color(0xFF6E7385),
)

val LocalWt = staticCompositionLocalOf { LightWt }

/** Access the app colors: `wt.card`, `wt.ink` ... */
val wt: WtColors @Composable get() = LocalWt.current

/** One UI style easing: quick start, soft landing. */
val OneUiEasing = CubicBezierEasing(0.22f, 0.25f, 0f, 1f)

@Composable fun Place.solid(): Color = PlaceColor.of(color).solid(isDark())
fun Place.solid(c: WtColors): Color = PlaceColor.of(color).solid(c === DarkWt)
@Composable fun Place.tint(): Color = PlaceColor.of(color).tint(isDark())
@Composable fun Place.onTint(): Color = PlaceColor.of(color).onTint(isDark())
val Place.iconVector: ImageVector get() = PlaceIcon.of(icon).vector

@Composable fun com.kevinrempel.worktime.data.Activity.solid(): Color = PlaceColor.of(color).solid(isDark())
@Composable fun com.kevinrempel.worktime.data.Activity.tint(): Color = PlaceColor.of(color).tint(isDark())
@Composable fun com.kevinrempel.worktime.data.Activity.onTint(): Color = PlaceColor.of(color).onTint(isDark())
val com.kevinrempel.worktime.data.Activity.iconVector: ImageVector get() = PlaceIcon.of(icon).vector

@Composable private fun isDark() = LocalWt.current === DarkWt

@Composable
fun WorkTimeTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val c = if (dark) DarkWt else LightWt
    // Material components (time/date pickers, switches, text fields) take these.
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = c.accentInk, onPrimary = c.card,
        primaryContainer = c.lav, onPrimaryContainer = c.onLav,
        secondaryContainer = c.lav, onSecondaryContainer = c.onLav,
        tertiaryContainer = c.butter, onTertiaryContainer = c.onButter,
        background = c.bg, onBackground = c.ink,
        surface = c.card, onSurface = c.ink, surfaceVariant = c.card2, onSurfaceVariant = c.ink2,
        surfaceContainerLowest = c.card, surfaceContainerLow = c.card, surfaceContainer = c.card,
        surfaceContainerHigh = c.card, surfaceContainerHighest = c.card2,
        outline = c.ink2, outlineVariant = c.line,
        error = c.neg, errorContainer = c.errBg, onErrorContainer = c.onErr,
        inverseSurface = c.inv, inverseOnSurface = c.onInv,
    )
    CompositionLocalProvider(LocalWt provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
