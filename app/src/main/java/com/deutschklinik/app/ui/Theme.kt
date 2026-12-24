package com.deutschklinik.app.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.deutschklinik.app.R

/** The website's colour tokens (`index.html:31-50`, level badges `grammatik/grammatik.js:241`). */
@Immutable
data class DkColors(
    val dark: Boolean,
    val bg: Color, val panel: Color, val card: Color,
    val fg: Color, val mut: Color, val faint: Color,
    val line: Color, val line2: Color,
    val ac: Color, val acSoft: Color,
    val der: Color, val die: Color, val das: Color, val neu: Color,
    val derSoft: Color, val dieSoft: Color, val dasSoft: Color, val neuSoft: Color,
    val ok: Color, val warn: Color, val bad: Color,
) {
    /** `.btn.primary`: white text on this blue is readable in light and dark. */
    val primary: Color get() = Color(0xFF1F6FEB)
    val onPrimary: Color get() = Color.White

    /** Case colours and the cream boxes of the grammar pages (`grammatik.js`, CSS `:root`). */
    val nom: Color get() = grammar("nom"); val nomSoft: Color get() = grammar("nom-s")
    val dat: Color get() = grammar("dat"); val datSoft: Color get() = grammar("dat-s")
    val akk: Color get() = grammar("akk"); val akkSoft: Color get() = grammar("akk-s")
    val cream: Color get() = grammar("cream"); val creamLine: Color get() = grammar("cream-b"); val creamInk: Color get() = grammar("cream-ink")
    fun grammar(name: String): Color = Color(0xFF000000 or (GRAMMAR_COLORS.getValue(name).let { if (dark) it.second else it.first }))
    /** The hue of a chapter group: `hsl(var(--h) s l)`. */
    fun hue(h: Double, saturation: Float, lightness: Float): Color = Color.hsl(((h % 360 + 360) % 360).toFloat(), saturation, lightness)

    fun article(ar: String?): Color = when (ar?.lowercase()) { "der" -> der; "die" -> die; "das" -> das; else -> faint }
    fun articleSoft(ar: String?): Color = when (ar?.lowercase()) { "der" -> derSoft; "die" -> dieSoft; "das" -> dasSoft; else -> panel }

    fun levelFg(level: String): Color = when (level) {
        "A1" -> if (dark) Color(0xFF5FD69B) else Color(0xFF0F7A4F)
        "A2" -> if (dark) Color(0xFF7FB0FF) else Color(0xFF1D5BD6)
        "B1" -> if (dark) Color(0xFFD29BF5) else Color(0xFF8B2FC9)
        "B2" -> if (dark) Color(0xFFF3A76B) else Color(0xFFB4520F)
        "C1" -> if (dark) Color(0xFFF58A9C) else Color(0xFFB4233C)
        else -> mut
    }

    fun levelBg(level: String): Color = when (level) {
        "A1" -> if (dark) Color(0xFF12301F) else Color(0xFFE3F4EA)
        "A2" -> if (dark) Color(0xFF16233A) else Color(0xFFE6EEFE)
        "B1" -> if (dark) Color(0xFF2A1838) else Color(0xFFF6E8FD)
        "B2" -> if (dark) Color(0xFF33210F) else Color(0xFFFDEEE3)
        "C1" -> if (dark) Color(0xFF361620) else Color(0xFFFDE7EA)
        else -> line2
    }

    /** CSS `color-mix(in srgb, a p%, b)`. */
    fun mix(a: Color, percent: Int, b: Color): Color = lerp(b, a, percent / 100f)
}

/** Light and dark value of every colour name the lessons and their drawings use. */
val GRAMMAR_COLORS: Map<String, Pair<Long, Long>> = mapOf(
    "nom" to (0xb8730aL to 0xf2b450L), "nom-s" to (0xfcf0d9L to 0x382a12L), "dat" to (0x7c3aedL to 0xb79bffL), "dat-s" to (0xf1eafeL to 0x2a1f47L), "akk" to (0x0b8579L to 0x4fd1c0L), "akk-s" to (0xdcf3efL to 0x11332fL),
    "cream" to (0xfbf4e3L to 0x1e1b15L), "cream-b" to (0xecdcb8L to 0x3a3223L), "cream-ink" to (0x5a4626L to 0xe3d3b2L), "sky1" to (0xfdf1d6L to 0x1e2638L), "sky2" to (0xf9e2bdL to 0x2d2f45L), "sun" to (0xf6b94aL to 0xe8c46aL), "cloud" to (0xfffaf0L to 0x3a4258L),
    "hill1" to (0xa9cf8fL to 0x2f4a35L), "hill2" to (0xcde3a8L to 0x3a5a3fL), "skin1" to (0x8a5a3cL to 0x7a4e33L), "skin2" to (0xa86f48L to 0x93603fL), "skin3" to (0xc48a5aL to 0xa8754bL), "skin3b" to (0xd9a274L to 0xbb8758L), "skin4" to (0xf1cfaeL to 0xd9b391L), "skin4b" to (0xf6dcc2L to 0xe3c3a5L),
    "hair1" to (0xf2efe9L to 0xe7e3dbL), "hair2" to (0x2b1d16L to 0x140d09L), "hair3" to (0x8a5a2bL to 0x6e4520L), "hair4" to (0xe3b04bL to 0xc9973aL), "pants" to (0x3d4656L to 0x1c222dL), "ink" to (0x2a2f38L to 0xe8ecf2L),
    "wall" to (0xfbefd8L to 0x232634L), "floor" to (0xe7c99aL to 0x3a3127L), "wood" to (0xb07a46L to 0x7d5631L), "metal" to (0x9aa6b4L to 0x5d6876L),
)

val LightDkColors = DkColors(
    dark = false,
    bg = Color(0xFFF6F4EF), panel = Color(0xFFFFFDF8), card = Color(0xFFFFFFFF),
    fg = Color(0xFF20242B), mut = Color(0xFF6B7482), faint = Color(0xFF9AA3B0),
    line = Color(0xFFE7E2D7), line2 = Color(0xFFEFEADF),
    ac = Color(0xFF1F6FEB), acSoft = Color(0xFFE9F1FF),
    der = Color(0xFF2563EB), die = Color(0xFFE11D48), das = Color(0xFF0F9D6B), neu = Color(0xFF8B5CF6),
    derSoft = Color(0xFFE5EDFF), dieSoft = Color(0xFFFDE7EE), dasSoft = Color(0xFFE2F6EE), neuSoft = Color(0xFFEFEAFF),
    ok = Color(0xFF0F9D6B), warn = Color(0xFFE4860A), bad = Color(0xFFE11D48),
)

val DarkDkColors = DkColors(
    dark = true,
    bg = Color(0xFF0F1319), panel = Color(0xFF141A22), card = Color(0xFF171E27),
    fg = Color(0xFFE8ECF2), mut = Color(0xFF9AA6B4), faint = Color(0xFF6B7684),
    line = Color(0xFF242D39), line2 = Color(0xFF1D2531),
    ac = Color(0xFF6EA8FE), acSoft = Color(0xFF17273F),
    der = Color(0xFF6EA8FE), die = Color(0xFFF4789B), das = Color(0xFF4CD0A0), neu = Color(0xFFB49BFF),
    derSoft = Color(0xFF16233A), dieSoft = Color(0xFF361824), dasSoft = Color(0xFF122B22), neuSoft = Color(0xFF231B3D),
    ok = Color(0xFF0F9D6B), warn = Color(0xFFE4860A), bad = Color(0xFFE11D48),
)

val LocalDkColors = staticCompositionLocalOf { LightDkColors }

val Fraunces = FontFamily(
    Font(R.font.fraunces_regular, FontWeight.Normal),
    Font(R.font.fraunces_medium, FontWeight.Medium),
    Font(R.font.fraunces_semi_bold, FontWeight.SemiBold),
    Font(R.font.fraunces_bold, FontWeight.Bold),
    Font(R.font.fraunces_medium_italic, FontWeight.Medium, FontStyle.Italic),
)
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semi_bold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)
val Newsreader = FontFamily(
    Font(R.font.newsreader_regular, FontWeight.Normal),
    Font(R.font.newsreader_medium, FontWeight.Medium),
    Font(R.font.newsreader_italic, FontWeight.Normal, FontStyle.Italic),
)

/** Type scale of the website: Fraunces for headings, Inter for the interface, Newsreader for reading. */
object DkType {
    fun fraunces(size: Float, weight: FontWeight = FontWeight.SemiBold, line: Float = 1.15f, tracking: Float = -0.02f) = TextStyle(
        fontFamily = Fraunces, fontWeight = weight, fontSize = size.sp, lineHeight = line.em, letterSpacing = tracking.em,
    )
    fun inter(size: Float, weight: FontWeight = FontWeight.Normal, line: Float = 1.5f, tracking: TextUnit = TextUnit.Unspecified) = TextStyle(
        fontFamily = Inter, fontWeight = weight, fontSize = size.sp, lineHeight = line.em, letterSpacing = tracking,
    )
    fun news(size: Float, italic: Boolean = false, weight: FontWeight = FontWeight.Normal, line: Float = 1.5f) = TextStyle(
        fontFamily = Newsreader, fontWeight = weight, fontSize = size.sp, lineHeight = line.em,
        fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
    )

    val hero = fraunces(42f, line = 1.06f, tracking = -0.04f)
    val page = fraunces(29f, line = 1.12f, tracking = -0.035f)
    val section = fraunces(22.5f, line = 1.2f)
    val cardTitle = fraunces(19f, line = 1.25f)
    val headword = fraunces(33f, line = 1.1f, tracking = -0.025f)
    val eyebrow = inter(11f, FontWeight.Bold, 1.4f, 0.1.em)
    val body = inter(15.5f)
    val bodyMedium = inter(15.5f, FontWeight.Medium)
    val bodySemi = inter(15f, FontWeight.SemiBold)
    val sub = inter(14.5f, line = 1.55f)
    val small = inter(13f)
    val smallSemi = inter(13f, FontWeight.SemiBold, 1.4f)
    val caption = inter(12.5f, FontWeight.Medium, 1.4f)
    val button = inter(14.5f, FontWeight.SemiBold, 1.3f)
    val buttonSmall = inter(13f, FontWeight.SemiBold, 1.3f)
    val tab = inter(11f, FontWeight.SemiBold, 1.2f)
    val definition = news(17f)
    val example = news(16f, italic = true)
}

/** Short access inside composables: `Dk.c.fg`. */
object Dk {
    val c: DkColors
        @Composable @ReadOnlyComposable get() = LocalDkColors.current
}

@Composable
fun DkTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) DarkDkColors else LightDkColors
    val scheme = if (dark) darkColorScheme(
        primary = c.ac, onPrimary = c.bg, background = c.bg, onBackground = c.fg, surface = c.card, onSurface = c.fg,
        surfaceVariant = c.panel, onSurfaceVariant = c.mut, outline = c.line, outlineVariant = c.line2, error = c.die,
        surfaceContainer = c.card, surfaceContainerHigh = c.card, surfaceContainerLow = c.card, surfaceContainerHighest = c.panel,
    ) else lightColorScheme(
        primary = c.ac, onPrimary = Color.White, background = c.bg, onBackground = c.fg, surface = c.card, onSurface = c.fg,
        surfaceVariant = c.panel, onSurfaceVariant = c.mut, outline = c.line, outlineVariant = c.line2, error = c.bad,
        surfaceContainer = c.card, surfaceContainerHigh = c.card, surfaceContainerLow = c.card, surfaceContainerHighest = c.panel,
    )
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalDkColors provides c,
            LocalContentColor provides c.fg,
            LocalTextStyle provides DkType.body.copy(color = c.fg),
            LocalIndication provides ripple(color = c.ac),
            LocalTextSelectionColors provides TextSelectionColors(c.ac, c.ac.copy(alpha = .3f)),
            content = content,
        )
    }
}
