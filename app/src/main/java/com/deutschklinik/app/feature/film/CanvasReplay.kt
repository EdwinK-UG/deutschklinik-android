package com.deutschklinik.app.feature.film

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@Serializable
data class OffscreenRecording(val id: Int, val ver: Int, val w: Int, val h: Int, val ops: String)

@Serializable
data class JsActorLayout(
    val visible: Boolean = true,
    val x: Float = 0f,
    val y: Float = 0f,
    val w: Float = 0f,
    val h: Float = 0f,
    val hasBox: Boolean = false,
    val clip: List<Float>? = null,
    val body: List<Float>? = null,
)

@Serializable
data class RecordedFrame(
    val bg: String = "",
    val fg: String = "",
    val offscreens: List<OffscreenRecording> = emptyList(),
    val layouts: Map<String, JsActorLayout> = emptyMap(),
    val holdOpa: Boolean = false,
)

/** Replays tab-delimited Canvas 2D commands emitted by `assets/js/canvas-recorder.js` onto an Android [Canvas]. */
class CanvasReplay {
    private data class DrawState(
        var fillColor: Int = Color.BLACK,
        var fillShader: Shader? = null,
        var strokeColor: Int = Color.BLACK,
        var strokeShader: Shader? = null,
        var lineWidth: Float = 1f,
        var lineCap: Paint.Cap = Paint.Cap.BUTT,
        var lineJoin: Paint.Join = Paint.Join.MITER,
        var textSize: Float = 10f,
        var typeface: Typeface = Typeface.SANS_SERIF,
        var textAlign: Paint.Align = Paint.Align.LEFT,
        var textBaseline: String = "alphabetic",
        var alpha: Float = 1f,
        var dash: FloatArray? = null,
    )

    private data class CachedOffscreen(val ver: Int, val bitmap: Bitmap)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    private val rectF = RectF()
    private val matrix = Matrix()
    private val tempMatrix = Matrix()
    private val colorCache = HashMap<String, Int>(256)
    private val shaders = HashMap<Int, Shader>(64)
    private val offscreens = HashMap<Int, CachedOffscreen>(8)

    fun updateOffscreens(list: List<OffscreenRecording>, onBakedVillage: ((Canvas, String, Float, Float, Float, Float) -> Unit)? = null) {
        for (rec in list) {
            val prev = offscreens[rec.id]
            if (prev != null && prev.ver == rec.ver && prev.bitmap.width == rec.w && prev.bitmap.height == rec.h) continue
            val bmp = if (prev != null && prev.bitmap.width == rec.w && prev.bitmap.height == rec.h) {
                prev.bitmap.eraseColor(Color.TRANSPARENT); prev.bitmap
            } else {
                prev?.bitmap?.recycle()
                Bitmap.createBitmap(rec.w.coerceAtLeast(1), rec.h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            }
            replay(Canvas(bmp), rec.ops, onBakedVillage, allowClear = true)
            offscreens[rec.id] = CachedOffscreen(rec.ver, bmp)
        }
    }

    fun release() {
        offscreens.values.forEach { it.bitmap.recycle() }
        offscreens.clear()
        shaders.clear()
    }

    fun replay(
        canvas: Canvas,
        ops: String,
        onBakedVillage: ((Canvas, String, Float, Float, Float, Float) -> Unit)? = null,
        allowClear: Boolean = false,
    ) {
        if (ops.isEmpty()) return
        val stack = ArrayList<DrawState>(16)
        var st = DrawState()
        path.reset()
        val rootSave = canvas.save()
        val baseMatrix = Matrix()
        canvas.getMatrix(baseMatrix)
        var saveDepth = 0

        try {
        var start = 0
        val len = ops.length
        while (start < len) {
            var end = ops.indexOf('\n', start)
            if (end < 0) end = len
            if (end > start) {
                val line = ops.substring(start, end)
                val parts = line.split('\t')
                when (parts[0]) {
                    "S" -> {
                        stack.add(st.copy())
                        canvas.save()
                        saveDepth++
                    }
                    "R" -> {
                        if (stack.isNotEmpty()) st = stack.removeAt(stack.lastIndex)
                        if (saveDepth > 0) { canvas.restore(); saveDepth-- }
                    }
                    "T" -> canvas.translate(parts.f(1), parts.f(2))
                    "K" -> canvas.scale(parts.f(1), parts.f(2))
                    "O" -> canvas.rotate((parts.f(1) * 180.0 / PI).toFloat())
                    "M" -> {
                        val a = parts.f(1); val b = parts.f(2); val c = parts.f(3)
                        val d = parts.f(4); val e = parts.f(5); val f = parts.f(6)
                        matrix.setValues(floatArrayOf(a, c, e, b, d, f, 0f, 0f, 1f))
                        tempMatrix.set(baseMatrix)
                        tempMatrix.preConcat(matrix)
                        canvas.setMatrix(tempMatrix)
                    }
                    "BP" -> path.reset()
                    "CP" -> path.close()
                    "MV" -> path.moveTo(parts.f(1), parts.f(2))
                    "LN" -> {
                        if (path.isEmpty) path.moveTo(parts.f(1), parts.f(2))
                        else path.lineTo(parts.f(1), parts.f(2))
                    }
                    "QD" -> path.quadTo(parts.f(1), parts.f(2), parts.f(3), parts.f(4))
                    "BZ" -> path.cubicTo(parts.f(1), parts.f(2), parts.f(3), parts.f(4), parts.f(5), parts.f(6))
                    "RC" -> path.addRect(parts.f(1), parts.f(2), parts.f(1) + parts.f(3), parts.f(2) + parts.f(4), Path.Direction.CW)
                    "RR" -> {
                        val x = parts.f(1); val y = parts.f(2); val w = parts.f(3); val h = parts.f(4)
                        val r = min(parts.f(5), min(abs(w), abs(h)) / 2f).coerceAtLeast(0f)
                        rectF.set(x, y, x + w, y + h)
                        path.addRoundRect(rectF, r, r, Path.Direction.CW)
                    }
                    "AR" -> {
                        val x = parts.f(1); val y = parts.f(2); val r = parts.f(3)
                        val sa = parts.f(4); val ea = parts.f(5); val ccw = parts.getOrNull(6) == "1"
                        addArc(x, y, r, r, 0f, sa, ea, ccw)
                    }
                    "EL" -> {
                        val x = parts.f(1); val y = parts.f(2); val rx = parts.f(3); val ry = parts.f(4)
                        val rot = parts.f(5); val sa = parts.f(6); val ea = parts.f(7); val ccw = parts.getOrNull(8) == "1"
                        addArc(x, y, rx, ry, rot, sa, ea, ccw)
                    }
                    "FL" -> {
                        path.fillType = if (parts.getOrNull(1) == "1") Path.FillType.EVEN_ODD else Path.FillType.WINDING
                        applyFill(st)
                        canvas.drawPath(path, fillPaint)
                    }
                    "ST" -> {
                        applyStroke(st)
                        canvas.drawPath(path, strokePaint)
                    }
                    "CL" -> {
                        path.fillType = if (parts.getOrNull(1) == "1") Path.FillType.EVEN_ODD else Path.FillType.WINDING
                        canvas.clipPath(path)
                    }
                    "FR" -> {
                        applyFill(st)
                        val x = parts.f(1); val y = parts.f(2)
                        canvas.drawRect(x, y, x + parts.f(3), y + parts.f(4), fillPaint)
                    }
                    "SR" -> {
                        applyStroke(st)
                        val x = parts.f(1); val y = parts.f(2)
                        canvas.drawRect(x, y, x + parts.f(3), y + parts.f(4), strokePaint)
                    }
                    "CR" -> {
                        // Compose Canvas layers start freshly transparent each frame; on Android hardware-accelerated
                        // views PorterDuff.CLEAR without an offscreen layer paints solid black over underlying layers.
                        // Only run PorterDuff.CLEAR when replaying onto software offscreen bitmaps (`allowClear = true`).
                        if (allowClear) {
                            val x = parts.f(1); val y = parts.f(2); val w = parts.f(3); val h = parts.f(4)
                            val p = Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR) }
                            canvas.drawRect(x, y, x + w, y + h, p)
                        }
                    }
                    "FT" -> drawText(canvas, st, fill = true, x = parts.f(1), y = parts.f(2), maxW = parts.getOrNull(3)?.toFloatOrNull(), text = parts.getOrNull(4).orEmpty())
                    "TX" -> drawText(canvas, st, fill = false, x = parts.f(1), y = parts.f(2), maxW = parts.getOrNull(3)?.toFloatOrNull(), text = parts.getOrNull(4).orEmpty())
                    "FS" -> {
                        val v = parts.getOrNull(1).orEmpty()
                        if (v.startsWith("@")) { st.fillShader = shaders[v.substring(1).toIntOrNull()] }
                        else { st.fillShader = null; st.fillColor = parseColor(v) }
                    }
                    "SS" -> {
                        val v = parts.getOrNull(1).orEmpty()
                        if (v.startsWith("@")) { st.strokeShader = shaders[v.substring(1).toIntOrNull()] }
                        else { st.strokeShader = null; st.strokeColor = parseColor(v) }
                    }
                    "LW" -> st.lineWidth = parts.f(1).coerceAtLeast(0f)
                    "LC" -> st.lineCap = when (parts.getOrNull(1)) { "round" -> Paint.Cap.ROUND; "square" -> Paint.Cap.SQUARE; else -> Paint.Cap.BUTT }
                    "LJ" -> st.lineJoin = when (parts.getOrNull(1)) { "round" -> Paint.Join.ROUND; "bevel" -> Paint.Join.BEVEL; else -> Paint.Join.MITER }
                    "GA" -> st.alpha = parts.f(1).coerceIn(0f, 1f)
                    "TA" -> st.textAlign = when (parts.getOrNull(1)) { "center" -> Paint.Align.CENTER; "right", "end" -> Paint.Align.RIGHT; else -> Paint.Align.LEFT }
                    "TB" -> st.textBaseline = parts.getOrNull(1) ?: "alphabetic"
                    "FN" -> parseFont(parts.getOrNull(1).orEmpty(), st)
                    "LD" -> {
                        st.dash = if (parts.size <= 1) null else {
                            val raw = FloatArray(parts.size - 1) { parts.f(it + 1).coerceAtLeast(0.0001f) }
                            if (raw.size == 1) floatArrayOf(raw[0], raw[0]) else raw
                        }
                    }
                    "LG" -> {
                        val id = parts.getOrNull(1)?.toIntOrNull()
                        if (id != null && parts.size >= 8) {
                            val stops = parseStops(parts, 6)
                            if (stops.first.size >= 2) {
                                shaders[id] = LinearGradient(parts.f(2), parts.f(3), parts.f(4), parts.f(5), stops.first, stops.second, Shader.TileMode.CLAMP)
                            }
                        }
                    }
                    "RG" -> {
                        val id = parts.getOrNull(1)?.toIntOrNull()
                        if (id != null && parts.size >= 10) {
                            val stops = parseStops(parts, 8)
                            val r1 = parts.f(7).coerceAtLeast(0.001f)
                            if (stops.first.size >= 2) {
                                shaders[id] = RadialGradient(parts.f(5), parts.f(6), r1, stops.first, stops.second, Shader.TileMode.CLAMP)
                            }
                        }
                    }
                    "DI" -> {
                        val id = parts.getOrNull(1)?.toIntOrNull()
                        val bmp = id?.let { offscreens[it]?.bitmap }
                        if (bmp != null) {
                            bitmapPaint.alpha = (st.alpha * 255f).roundToInt().coerceIn(0, 255)
                            val x = parts.f(3); val y = parts.f(4); val w = parts.f(5); val h = parts.f(6)
                            rectF.set(x, y, x + w, y + h)
                            canvas.drawBitmap(bmp, null, rectF, bitmapPaint)
                        }
                    }
                    "BV" -> {
                        onBakedVillage?.invoke(canvas, parts.getOrNull(1) ?: "back", parts.f(2), parts.f(3), parts.f(4), parts.f(5))
                    }
                }
            }
            start = end + 1
        }
        } finally {
            canvas.restoreToCount(rootSave)
        }
    }

    private fun addArc(cx: Float, cy: Float, rx: Float, ry: Float, rotRad: Float, saRad: Float, eaRad: Float, ccw: Boolean) {
        if (rx <= 0f || ry <= 0f) return
        val twoPi = (2.0 * PI).toFloat()
        var sweep = eaRad - saRad
        if (ccw) {
            if (sweep <= -twoPi + 1e-4f) sweep = -twoPi
            else {
                while (sweep > 0f) sweep -= twoPi
                if (sweep == 0f && eaRad != saRad) sweep = -twoPi
            }
        } else {
            if (sweep >= twoPi - 1e-4f) sweep = twoPi
            else {
                while (sweep < 0f) sweep += twoPi
                if (sweep == 0f && eaRad != saRad) sweep = twoPi
            }
        }
        val full = abs(sweep) >= twoPi - 1e-4f
        if (rotRad == 0f) {
            rectF.set(cx - rx, cy - ry, cx + rx, cy + ry)
            if (full) path.addOval(rectF, if (ccw) Path.Direction.CCW else Path.Direction.CW)
            else path.arcTo(rectF, (saRad * 180.0 / PI).toFloat(), (sweep * 180.0 / PI).toFloat(), path.isEmpty)
        } else {
            val p = Path()
            rectF.set(-rx, -ry, rx, ry)
            if (full) p.addOval(rectF, if (ccw) Path.Direction.CCW else Path.Direction.CW)
            else p.arcTo(rectF, (saRad * 180.0 / PI).toFloat(), (sweep * 180.0 / PI).toFloat(), true)
            tempMatrix.reset()
            tempMatrix.postRotate((rotRad * 180.0 / PI).toFloat())
            tempMatrix.postTranslate(cx, cy)
            p.transform(tempMatrix)
            if (full || path.isEmpty) path.addPath(p) else {
                val sx = cx + rx * cos(saRad) * cos(rotRad) - ry * sin(saRad) * sin(rotRad)
                val sy = cy + rx * cos(saRad) * sin(rotRad) + ry * sin(saRad) * cos(rotRad)
                path.lineTo(sx, sy)
                path.addPath(p)
            }
        }
    }

    private fun applyFill(st: DrawState) {
        fillPaint.shader = st.fillShader
        if (st.fillShader == null) {
            val baseAlpha = Color.alpha(st.fillColor)
            val combined = ((baseAlpha * st.alpha).roundToInt()).coerceIn(0, 255)
            fillPaint.color = (combined shl 24) or (st.fillColor and 0x00FFFFFF)
        } else {
            fillPaint.color = Color.WHITE
            fillPaint.alpha = (st.alpha * 255f).roundToInt().coerceIn(0, 255)
        }
    }

    private fun applyStroke(st: DrawState) {
        strokePaint.shader = st.strokeShader
        if (st.strokeShader == null) {
            val baseAlpha = Color.alpha(st.strokeColor)
            val combined = ((baseAlpha * st.alpha).roundToInt()).coerceIn(0, 255)
            strokePaint.color = (combined shl 24) or (st.strokeColor and 0x00FFFFFF)
        } else {
            strokePaint.color = Color.WHITE
            strokePaint.alpha = (st.alpha * 255f).roundToInt().coerceIn(0, 255)
        }
        strokePaint.strokeWidth = st.lineWidth
        strokePaint.strokeCap = st.lineCap
        strokePaint.strokeJoin = st.lineJoin
        strokePaint.pathEffect = st.dash?.let { DashPathEffect(it, 0f) }
    }

    private fun drawText(canvas: Canvas, st: DrawState, fill: Boolean, x: Float, y: Float, maxW: Float?, text: String) {
        if (text.isEmpty()) return
        val paint = if (fill) { applyFill(st); fillPaint } else { applyStroke(st); strokePaint }
        // Tiny stage-metre text sizes (e.g. 0.12px under scale(z, z)) need scaled draw to avoid Android hinting issues
        val scaleUp = if (st.textSize < 4f) 100f else 1f
        paint.textSize = st.textSize * scaleUp
        paint.typeface = st.typeface
        paint.textAlign = st.textAlign
        val fm = paint.fontMetrics
        val dy = when (st.textBaseline) {
            "middle" -> -(fm.ascent + fm.descent) / 2f
            "top", "hanging" -> -fm.ascent
            "bottom", "ideographic" -> -fm.descent
            else -> 0f
        }
        val measured = paint.measureText(text) / scaleUp
        val sx = if (maxW != null && maxW > 0f && measured > maxW) maxW / measured else 1f
        if (scaleUp != 1f || sx != 1f) {
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(sx / scaleUp, 1f / scaleUp)
            canvas.drawText(text, 0f, dy, paint)
            canvas.restore()
        } else {
            canvas.drawText(text, x, y + dy, paint)
        }
    }

    private fun parseFont(font: String, st: DrawState) {
        val m = FONT_PX.find(font)
        if (m != null) st.textSize = m.groupValues[1].toFloatOrNull() ?: 12f
        val bold = font.contains("bold", ignoreCase = true) || FONT_WEIGHT.find(font)?.groupValues?.get(1)?.toIntOrNull()?.let { it >= 600 } == true
        val italic = font.contains("italic", ignoreCase = true)
        val base = when {
            font.contains("Fraunces", ignoreCase = true) || font.contains("Newsreader", ignoreCase = true) || font.contains("serif", ignoreCase = true) && !font.contains("sans-serif", ignoreCase = true) -> Typeface.SERIF
            font.contains("mono", ignoreCase = true) -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        st.typeface = Typeface.create(base, style)
    }

    private fun parseStops(parts: List<String>, from: Int): Pair<IntArray, FloatArray> {
        val count = (parts.size - from) / 2
        val colors = IntArray(count)
        val positions = FloatArray(count)
        for (i in 0 until count) {
            positions[i] = parts.f(from + i * 2).coerceIn(0f, 1f)
            colors[i] = parseColor(parts[from + i * 2 + 1])
        }
        return colors to positions
    }

    fun parseColor(raw: String): Int = colorCache.getOrPut(raw) {
        val s = raw.trim()
        if (s.equals("transparent", ignoreCase = true)) return@getOrPut Color.TRANSPARENT
        if (s.startsWith("#")) {
            val h = s.substring(1)
            return@getOrPut when (h.length) {
                3 -> {
                    val r = h[0].digitToIntOrNull(16) ?: 0; val g = h[1].digitToIntOrNull(16) ?: 0; val b = h[2].digitToIntOrNull(16) ?: 0
                    Color.rgb(r * 17, g * 17, b * 17)
                }
                4 -> {
                    val r = h[0].digitToIntOrNull(16) ?: 0; val g = h[1].digitToIntOrNull(16) ?: 0; val b = h[2].digitToIntOrNull(16) ?: 0; val a = h[3].digitToIntOrNull(16) ?: 15
                    Color.argb(a * 17, r * 17, g * 17, b * 17)
                }
                6 -> (0xFF000000.toInt()) or (h.toLongOrNull(16)?.toInt() ?: 0)
                8 -> {
                    // CSS hex is #RRGGBBAA; Android ARGB is 0xAARRGGBB.
                    val v = h.toLongOrNull(16) ?: 0L
                    val rr = ((v shr 24) and 0xFF).toInt()
                    val gg = ((v shr 16) and 0xFF).toInt()
                    val bb = ((v shr 8) and 0xFF).toInt()
                    val aa = (v and 0xFF).toInt()
                    Color.argb(aa, rr, gg, bb)
                }
                else -> Color.BLACK
            }
        }
        val m = RGBA_RE.find(s)
        if (m != null) {
            val r = (m.groupValues[1].toFloatOrNull() ?: 0f).roundToInt().coerceIn(0, 255)
            val g = (m.groupValues[2].toFloatOrNull() ?: 0f).roundToInt().coerceIn(0, 255)
            val b = (m.groupValues[3].toFloatOrNull() ?: 0f).roundToInt().coerceIn(0, 255)
            val a = m.groupValues[4].takeIf { it.isNotEmpty() }?.toFloatOrNull()?.let { (it * 255f).roundToInt().coerceIn(0, 255) } ?: 255
            return@getOrPut Color.argb(a, r, g, b)
        }
        try { Color.parseColor(s) } catch (_: Exception) { Color.BLACK }
    }

    private fun List<String>.f(i: Int): Float = getOrNull(i)?.toFloatOrNull() ?: 0f

    companion object {
        private val FONT_PX = Regex("""(\d+(?:\.\d+)?)px""")
        private val FONT_WEIGHT = Regex("""\b([1-9]00)\b""")
        private val RGBA_RE = Regex("""rgba?\(\s*([\d.]+)\s*,\s*([\d.]+)\s*,\s*([\d.]+)(?:\s*,\s*([\d.]+))?\s*\)""")
    }
}
