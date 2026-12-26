package com.deutschklinik.app.ui

import androidx.compose.ui.graphics.Color
import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.caverock.androidsvg.PreserveAspectRatio
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Renders the website's inline SVG drawings to bitmaps, once per size and theme. */
object SvgRenderer {
    private val cache = object : LruCache<String, ImageBitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024 + 1
    }
    private val VIEW_BOX = Regex("""viewBox\s*=\s*["']\s*([-\d.]+)[ ,]+([-\d.]+)[ ,]+([-\d.]+)[ ,]+([-\d.]+)""")

    fun aspect(svg: String): Float {
        val m = VIEW_BOX.find(svg.take(2000)) ?: return 1f
        val w = m.groupValues[3].toFloatOrNull() ?: return 1f
        val h = m.groupValues[4].toFloatOrNull() ?: return 1f
        return if (w > 0 && h > 0) w / h else 1f
    }

    private fun key(svg: String, w: Int, h: Int, colors: DkColors) = "${svg.length}:${svg.hashCode()}:$w:$h:${colors.dark}"

    fun cached(svg: String, w: Int, h: Int, colors: DkColors): ImageBitmap? = cache.get(key(svg, w, h, colors))

    fun render(svg: String, w: Int, h: Int, colors: DkColors): ImageBitmap? {
        if (w <= 0 || h <= 0) return null
        cached(svg, w, h, colors)?.let { return it }
        return try {
            val doc = SVG.getFromString(SvgCss.resolve(svg, colors))
            doc.documentPreserveAspectRatio = PreserveAspectRatio.LETTERBOX
            doc.setDocumentWidth("100%"); doc.setDocumentHeight("100%")
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            doc.renderToCanvas(android.graphics.Canvas(bmp), RectF(0f, 0f, w.toFloat(), h.toFloat()))
            bmp.asImageBitmap().also { cache.put(key(svg, w, h, colors), it) }
        } catch (e: Exception) {
            android.util.Log.w("Svg", "drawing failed: ${e.message}")
            null
        }
    }
}

/** AndroidSVG knows no CSS variables or `color-mix()`; the lesson drawings use both for the site's theme colours. */
object SvgCss {
    private val VAR = Regex("""var\(\s*--([a-z0-9-]+)\s*(?:,\s*([^()]*(?:\([^()]*\))?[^()]*))?\)""")
    private val MIX = Regex("""color-mix\(\s*in\s+srgb\s*,\s*(#[0-9a-fA-F]{3,8}|[a-z]+)\s+([\d.]+)%\s*,\s*(#[0-9a-fA-F]{3,8}|[a-z]+)\s*(?:[\d.]+%)?\s*\)""")

    fun hex(c: Color): String =
        String.format(java.util.Locale.ROOT, "#%02x%02x%02x", (c.red * 255 + .5f).toInt(), (c.green * 255 + .5f).toInt(), (c.blue * 255 + .5f).toInt())

    fun variable(name: String, c: DkColors): Color? = when (name) {
        "bg" -> c.bg; "panel" -> c.panel; "card" -> c.card; "fg" -> c.fg; "mut" -> c.mut; "faint" -> c.faint
        "line" -> c.line; "line2" -> c.line2; "ac" -> c.ac; "ac-salt" -> c.acSoft
        "der" -> c.der; "die" -> c.die; "das" -> c.das; "neu" -> c.neu
        "der-s" -> c.derSoft; "die-s" -> c.dieSoft; "das-s" -> c.dasSoft; "neu-s" -> c.neuSoft
        "ok" -> c.ok; "warn" -> c.warn; "bad" -> c.bad
        // the C1 drawings (`grammatik/vocabulary.css`)
        "va-ac" -> c.ac; "va-ink" -> c.fg; "va-paper" -> c.card; "va-tint" -> c.mix(c.ac, 15, c.card)
        "va-mint" -> Color(0xFF9FCAB3); "va-coral" -> Color(0xFFDA886D); "va-peach" -> Color(0xFFEBC4A3); "va-gold" -> Color(0xFFE6C97E)
        else -> if (name in GRAMMAR_COLORS) c.grammar(name) else null
    }

    fun resolve(svg: String, c: DkColors): String {
        var s = svg
        if (s.contains("var(")) repeat(3) {
            s = VAR.replace(s) { m -> variable(m.groupValues[1], c)?.let(::hex) ?: m.groupValues[2].ifBlank { "none" } }
        }
        if (s.contains("color-mix(")) repeat(3) {
            s = MIX.replace(s) { m ->
                val a = parse(m.groupValues[1]); val b = parse(m.groupValues[3]); val p = (m.groupValues[2].toFloatOrNull() ?: 50f) / 100f
                when {
                    a == null -> m.groupValues[3]
                    b == null -> hex(a) // mixed with transparent: AndroidSVG gets the plain colour
                    else -> hex(androidx.compose.ui.graphics.lerp(b, a, p))
                }
            }
        }
        return s.replace("currentColor", hex(c.fg))
    }

    private fun parse(v: String): Color? = when (v) {
        "white" -> Color.White
        "black" -> Color.Black
        "transparent", "none" -> null
        else -> try {
            val h = v.removePrefix("#")
            val full = if (h.length == 3) h.map { "$it$it" }.joinToString("") else h.take(6)
            Color(0xFF000000 or full.toLong(16))
        } catch (_: Exception) { null }
    }
}

/** An SVG drawing at its own aspect ratio (or filling [modifier] when [keepAspect] is false). */
@Composable
fun SvgImage(svg: String, modifier: Modifier = Modifier, keepAspect: Boolean = true, contentDescription: String? = null) {
    val colors = Dk.c
    val shape = if (keepAspect) modifier.aspectRatio(remember(svg) { SvgRenderer.aspect(svg) }) else modifier
    BoxWithConstraints(shape) {
        val w = constraints.maxWidth; val h = constraints.maxHeight
        val bmp by produceState(SvgRenderer.cached(svg, w, h, colors), svg, w, h, colors) {
            if (value == null || SvgRenderer.cached(svg, w, h, colors) !== value)
                value = withContext(Dispatchers.Default) { SvgRenderer.render(svg, w, h, colors) }
        }
        bmp?.let { Image(it, contentDescription, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } ?: Box(Modifier.fillMaxSize())
    }
}

/** One of the website's own small drawings (`SiteDesign.art(kind)`), shipped with the app. */
@Composable
fun SiteArt(kind: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val svg = remember(kind) { SiteArtFiles.load(context, kind) }
    if (svg != null) SvgImage(svg, modifier)
}

object SiteArtFiles {
    private val files = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun load(context: Context, kind: String): String? = files[kind] ?: try {
        context.assets.open("art/$kind.svg").bufferedReader().use { it.readText() }.also { files[kind] = it }
    } catch (_: java.io.IOException) { if (kind != "words") load(context, "words") else null }
}
