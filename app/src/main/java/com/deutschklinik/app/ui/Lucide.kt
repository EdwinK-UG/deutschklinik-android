package com.deutschklinik.app.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap

/**
 * The website's icons by their Lucide name, drawn as 24 × 24 line drawings with stroke 1.8 like `drawIcons()`
 * (`index.html:761`). Lessons name icons too, so every icon of the set is available.
 */
object Lucide {
    @Volatile private var bodies: Map<String, String>? = null
    private val paths = ConcurrentHashMap<String, List<Path>>()

    fun load(context: Context): Map<String, String> = bodies ?: synchronized(this) {
        bodies ?: context.applicationContext.assets.open("lucide.txt").bufferedReader().useLines { lines ->
            lines.associate { it.substringBefore('\t') to it.substringAfter('\t') }
        }.also { bodies = it }
    }

    fun get(context: Context, name: String): List<Path> = paths.getOrPut(name) {
        val body = load(context)[name] ?: load(context)[ALIASES[name] ?: "circle"] ?: return emptyList()
        parse(body)
    }

    fun exists(context: Context, name: String): Boolean = load(context).containsKey(name) || name in ALIASES

    /** Names of the site's Lucide 0.454 that were renamed since. */
    private val ALIASES = mapOf("circle-help" to "circle-question-mark", "help-circle" to "circle-help", "wand-2" to "wand-sparkles", "edit" to "square-pen")

    private val TAG = Regex("<(path|circle|rect|line|polyline|polygon|ellipse)\\b([^>]*)/?>")
    private val ATTR = Regex("([a-z0-9-]+)=\"([^\"]*)\"")

    internal fun parse(body: String): List<Path> = TAG.findAll(body).mapNotNull { m ->
        val a = ATTR.findAll(m.groupValues[2]).associate { it.groupValues[1] to it.groupValues[2] }
        fun f(k: String) = a[k]?.toFloatOrNull() ?: 0f
        when (m.groupValues[1]) {
            "path" -> a["d"]?.let { PathParser().parsePathString(it).toPath() }
            "circle" -> Path().apply { addOval(Rect(f("cx") - f("r"), f("cy") - f("r"), f("cx") + f("r"), f("cy") + f("r"))) }
            "ellipse" -> Path().apply { addOval(Rect(f("cx") - f("rx"), f("cy") - f("ry"), f("cx") + f("rx"), f("cy") + f("ry"))) }
            "rect" -> Path().apply {
                val r = if (a.containsKey("rx")) f("rx") else f("ry")
                addRoundRect(RoundRect(f("x"), f("y"), f("x") + f("width"), f("y") + f("height"), CornerRadius(r, r)))
            }
            "line" -> Path().apply { moveTo(f("x1"), f("y1")); lineTo(f("x2"), f("y2")) }
            else -> a["points"]?.let { raw ->
                val n = raw.trim().split(Regex("[ ,]+")).mapNotNull { it.toFloatOrNull() }
                if (n.size < 4) null else Path().apply {
                    moveTo(n[0], n[1])
                    for (i in 2 until n.size - 1 step 2) lineTo(n[i], n[i + 1])
                    if (m.groupValues[1] == "polygon") close()
                }
            }
        }
    }.toList()
}

@Composable
fun LucideIcon(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = LocalContentColor.current,
    label: String? = null,
    stroke: Float = 1.8f,
) {
    val context = LocalContext.current
    val shapes = remember(name) { Lucide.get(context, name) }
    val sem = if (label != null) Modifier.semantics { contentDescription = label; role = Role.Image } else Modifier
    Canvas(modifier.then(sem).size(size)) {
        val k = this.size.minDimension / 24f
        withTransform({ scale(k, k, androidx.compose.ui.geometry.Offset.Zero) }) {
            for (p in shapes) drawPath(p, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
