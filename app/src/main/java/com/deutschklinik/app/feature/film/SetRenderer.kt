package com.deutschklinik.app.feature.film

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class StageFoot(val x: Float, val y: Float, val k: Float)

data class SetView(
    val wPx: Float,
    val hPx: Float,
    val zPx: Float,
    val camX: Float,
    val ty: Float,
    val t: Float,
    val dpr: Float,
)

/**
 * Draws baked Scene Format v1 sets (`baked.js:drawSet` + `signWords`) onto an Android [Canvas],
 * and computes exact world-to-stage foot perspective (`foot`) matching all 6 shared sets + custom sets.
 */
class SetRenderer(private val assets: BakedAssets) {
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val srcRect = Rect()
    private val dstRect = RectF()
    private val colorParser = CanvasReplay()

    /** World `(wx, d)` to stage CSS coordinates `(x, y, k)` (`dorf`, `see`, `werkstatt`, `wohnung`, `redaktion`, `bahnhof`, `kulisse`). */
    fun foot(setName: String, wx: Float, d: Float, camX: Float, camZ: Float, gy: Float, wCss: Float, state: Map<String, Any?>): StageFoot {
        val hz = gy - 1.05f * camZ
        var y = if (d >= 0f) gy + d * 0.55f * camZ else gy + (gy - hz) * max(-1f, d / 2.6f)
        val k = if (d < 0f) 1f + d * 0.06f else 1f
        when (setName) {
            "dorf", "a1", "a2studio", "laundry" -> {
                val bx = 1.55f; val half = 0.95f; val rise = 0.16f
                if (abs(wx - bx) < half && d > -0.25f && d < 0.25f) {
                    y -= rise * camZ * sin(PI * (wx - bx + half) / (2.0 * half)).toFloat()
                }
            }
            "see" -> {
                val br = (state["bridge"] as? Number)?.toFloat() ?: 1f
                val bx = -7.2f; val half = 0.85f; val rise = 0.14f
                if (br > 0.5f && abs(wx - bx) < half && d > -0.3f && d < 0.3f) {
                    y -= rise * camZ * sin(PI * (wx - bx + half) / (2.0 * half)).toFloat()
                }
            }
        }
        return StageFoot(x = wCss / 2f + (wx - camX) * camZ, y = y, k = k)
    }

    /** Fallback wall + floor (`sets/kulisse.js`) while a baked set manifest/image is still loading. */
    fun drawFallbackBackdrop(c: Canvas, wPx: Float, hPx: Float, zPx: Float, ty: Float) {
        val gy = hPx * 0.8f + ty * zPx
        val hz = gy - 1.05f * zPx
        val wallBottom = gy + (gy - hz) * max(-1f, -1.7f / 2.6f)
        fillPaint.color = Color.parseColor("#EFE4CF")
        c.drawRect(0f, 0f, wPx, hPx, fillPaint)
        fillPaint.color = Color.parseColor("#C9A77C")
        c.drawRect(0f, wallBottom, wPx, hPx, fillPaint)
    }

    /** Draws `back` or `front` phase of a baked set (`baked.js:drawSet`). Returns false if any bitmap is still loading. */
    fun drawSet(c: Canvas, m: JsonObject, view: SetView, state: Map<String, Any?>, phase: String): Boolean {
        val phaseNames = m.strList(phase)
        val items = m["items"] as? JsonObject ?: return false
        for (name in phaseNames) {
            val it = items[name] as? JsonObject ?: continue
            val file = it.str("file")
            if (file != null && assets.bitmap(file) == null) return false
        }

        val w = view.wPx; val h = view.hPx; val z = view.zPx
        val ppm = m.flt("pxPerMetre") ?: 200f
        val sc = z / ppm
        val gy = h * 0.8f + view.ty * z
        val mWidth = m.flt("width") ?: 0f
        val mCamX = m.flt("camX") ?: 0f
        val mGroundY = m.flt("groundY") ?: 0f
        val depth = m["depth"] as? JsonObject
        val depthFront = depth?.flt("front") ?: 0.55f
        val depthBack = depth?.flt("back") ?: 1.05f
        val depthBackDepth = depth?.flt("backDepth") ?: 2.6f

        fun sx(ix: Float, p: Float): Float = w / 2f + (ix - mWidth / 2f) * sc + (mCamX - view.camX) * p * z
        fun sy(iy: Float): Float = gy + (iy - mGroundY) * sc
        fun yd(d: Float): Float = if (d >= 0f) gy + d * depthFront * z else gy + depthBack * z * max(-1f, d / depthBackDepth)
        fun sway(it: JsonObject): Float {
            val sw = it["sway"] as? JsonObject ?: return 0f
            return (sw.flt("amp") ?: 0f) * sin((sw.flt("w") ?: 1f) * view.t).toFloat() * z
        }

        fun drawImageItem(it: JsonObject, dx: Float, dy: Float, alpha: Float) {
            val file = it.str("file") ?: return
            val bmp = assets.bitmap(file) ?: return
            val x = sx(it.flt("x") ?: 0f, it.flt("parallax") ?: 1f) + dx
            val y = sy(it.flt("y") ?: 0f) + dy
            val dw = (it.flt("w") ?: bmp.width.toFloat()) * sc
            val dh = (it.flt("h") ?: bmp.height.toFloat()) * sc
            bitmapPaint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
            val ext = it.str("extend")
            if (ext == "up" && y > 0f) {
                srcRect.set(0, 0, bmp.width, 1)
                dstRect.set(x, 0f, x + dw, y + 1f)
                c.drawBitmap(bmp, srcRect, dstRect, bitmapPaint)
            }
            if (ext == "down" && y + dh < h) {
                srcRect.set(0, (bmp.height - 1).coerceAtLeast(0), bmp.width, bmp.height)
                dstRect.set(x, y + dh - 1f, x + dw, h + 1f)
                c.drawBitmap(bmp, srcRect, dstRect, bitmapPaint)
            }
            dstRect.set(x, y, x + dw, y + dh)
            c.drawBitmap(bmp, null, dstRect, bitmapPaint)
        }

        fun drawSheet(it: JsonObject, index: Int, dx: Float, dy: Float, alpha: Float) {
            val file = it.str("file") ?: return
            val bmp = assets.bitmap(file) ?: return
            val frame = it.intList("frame")
            if (frame.size < 2) return
            val frames = it.intVal("frames") ?: 1
            val cols = it.intVal("cols") ?: frames
            val x = sx(it.flt("x") ?: 0f, it.flt("parallax") ?: 1f) + dx
            val y = sy(it.flt("y") ?: 0f) + dy
            assets.drawCell(c, bmp, frame[0], frame[1], cols, index, x, y, frame[0] * sc, frame[1] * sc, alpha)
        }

        for (name in phaseNames) {
            val it = items[name] as? JsonObject ?: continue
            val whenKey = it.str("when")
            if (whenKey != null && state[whenKey] == null) continue
            val fadeKey = it.str("fade")
            val alpha = if (fadeKey != null) ((state[fadeKey] as? Number)?.toFloat() ?: 0f).coerceIn(0f, 1f) else 1f
            if (alpha <= 0.001f) continue

            when (it.str("type")) {
                "image" -> drawImageItem(it, sway(it), 0f, alpha)
                "states" -> {
                    val stKey = it.str("state").orEmpty()
                    val vals = it.fltList("values")
                    val v = (state[stKey] as? Number)?.toFloat() ?: vals.firstOrNull() ?: 0f
                    drawSheet(it, assets.stateFrame(it, v), 0f, 0f, alpha)
                }
                "loop" -> {
                    val hopObj = it["hop"] as? JsonObject
                    val hopVal = hopObj?.str("state")?.let { (state[it] as? Number)?.toFloat() } ?: 0f
                    val hop = if (hopObj != null && hopVal > 0f) sin(PI * min(1f, hopVal)).toFloat() * (hopObj.flt("lift") ?: 0f) * z else 0f
                    drawSheet(it, assets.loopFrame(it, view.t), 0f, -hop, alpha)
                }
                "shavings" -> {
                    val sweep = (state["sweep"] as? Number)?.toFloat()
                    if (sweep == null) {
                        drawImageItem(it, 0f, 0f, alpha)
                    } else {
                        val originX = it.flt("originX") ?: 0f
                        val ox = sx(originX, 1f)
                        val arc = it.fltList("arc")
                        val saDeg = (arc.getOrElse(0) { 0f } * 180.0 / PI).toFloat()
                        val sweepDeg = ((arc.getOrElse(1) { (2 * PI).toFloat() } - arc.getOrElse(0) { 0f }) * 180.0 / PI).toFloat()
                        strokePaint.color = colorParser.parseColor(it.str("stroke") ?: "#C99A5B")
                        strokePaint.strokeWidth = (it.flt("lineWidth") ?: 0.01f) * z
                        strokePaint.strokeCap = Paint.Cap.ROUND
                        var sweptCount = 0
                        (it["items"] as? JsonArray)?.forEach { qEl ->
                            val q = qEl as? JsonArray ?: return@forEach
                            val qx = (q.getOrNull(0) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: return@forEach
                            if (qx < sweep) { sweptCount++; return@forEach }
                            val qd = (q.getOrNull(1) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0f
                            val qa = (q.getOrNull(2) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0f
                            val qs = (q.getOrNull(3) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0.05f
                            c.save()
                            c.translate(ox + qx * z, yd(qd))
                            c.rotate((qa * 180.0 / PI).toFloat())
                            dstRect.set(-qs * z, -qs * 0.45f * z, qs * z, qs * 0.45f * z)
                            c.drawArc(dstRect, saDeg, sweepDeg, false, strokePaint)
                            c.restore()
                        }
                        (it["pile"] as? JsonObject)?.let { pile ->
                            val rxArr = pile.fltList("rx"); val ryArr = pile.fltList("ry")
                            val px = ox + (sweep + (pile.flt("dx") ?: 0f)) * z
                            val py = yd(pile.flt("d") ?: 0f)
                            val prx = (rxArr.getOrElse(0) { 0.1f } + sweptCount * rxArr.getOrElse(1) { 0.01f }) * z
                            val pry = (ryArr.getOrElse(0) { 0.05f } + sweptCount * ryArr.getOrElse(1) { 0.005f }) * z
                            fillPaint.color = colorParser.parseColor(pile.str("color") ?: "#D9B24A")
                            dstRect.set(px - prx, py - pry, px + prx, py + pry)
                            c.drawArc(dstRect, 180f, 180f, true, fillPaint)
                        }
                    }
                }
                "pivot" -> {
                    val v = (state[it.str("state").orEmpty()] as? Number)?.toFloat()
                    val hideAbove = it.flt("hideAbove") ?: Float.MAX_VALUE
                    if (v != null && v <= hideAbove) {
                        val bmp = it.str("file")?.let { f -> assets.bitmap(f) }
                        val pivot = it.fltList("pivot")
                        val ang = it["angle"] as? JsonObject
                        if (bmp != null && pivot.size >= 2 && ang != null) {
                            val px = sx(pivot[0], it.flt("parallax") ?: 1f) + v * z
                            val py = sy(pivot[1])
                            val aRad = (ang.flt("base") ?: 0f) + (ang.flt("amp") ?: 0f) * sin((ang.flt("w") ?: 1f) * view.t).toFloat() - (ang.flt("baked") ?: 0f)
                            bitmapPaint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
                            c.save()
                            c.translate(px, py)
                            c.rotate((aRad * 180.0 / PI).toFloat())
                            val ix = (it.flt("x") ?: 0f) - pivot[0]
                            val iy = (it.flt("y") ?: 0f) - pivot[1]
                            val iw = it.flt("w") ?: bmp.width.toFloat()
                            val ih = it.flt("h") ?: bmp.height.toFloat()
                            dstRect.set(ix * sc, iy * sc, (ix + iw) * sc, (iy + ih) * sc)
                            c.drawBitmap(bmp, null, dstRect, bitmapPaint)
                            c.restore()
                        }
                    }
                }
                "sprites" -> {
                    val bmp = it.str("file")?.let { f -> assets.bitmap(f) }
                    val anchor = it.fltList("anchor")
                    val wrap = it.flt("wrap") ?: 20f
                    val rise = it.flt("rise") ?: 1f
                    val bakedScale = it.flt("bakedScale") ?: 1f
                    val parallax = it.flt("parallax") ?: 1f
                    val ix = it.flt("x") ?: 0f; val iy = it.flt("y") ?: 0f
                    val iw = it.flt("w") ?: (bmp?.width?.toFloat() ?: 0f)
                    val ih = it.flt("h") ?: (bmp?.height?.toFloat() ?: 0f)
                    if (bmp != null && anchor.size >= 2) {
                        bitmapPaint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
                        (it["items"] as? JsonArray)?.forEach { spEl ->
                            val sp = spEl as? JsonArray ?: return@forEach
                            val x0 = (sp.getOrNull(0) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0f
                            val y0 = (sp.getOrNull(1) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0f
                            val s = (sp.getOrNull(2) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 1f
                            val v = (sp.getOrNull(3) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0f
                            val mod = (((x0 + view.t * v + wrap / 2f) % wrap) + wrap) % wrap
                            val wx = mod - wrap / 2f
                            val k = s / bakedScale
                            val ax = sx(anchor[0], parallax) + wx * z
                            val ay = sy(anchor[1]) - y0 * rise * z
                            val rx = ax + (ix - anchor[0]) * sc * k
                            val ry = ay + (iy - anchor[1]) * sc * k
                            dstRect.set(rx, ry, rx + iw * sc * k, ry + ih * sc * k)
                            c.drawBitmap(bmp, null, dstRect, bitmapPaint)
                        }
                    }
                }
                "clock" -> {
                    val v = (state[it.str("state").orEmpty()] as? Number)?.toFloat() ?: 0f
                    val centre = it.fltList("centre")
                    if (centre.size >= 2) {
                        val cx = sx(centre[0], it.flt("parallax") ?: 1f)
                        val cy = sy(centre[1])
                        val r = (it.flt("r") ?: 0.2f) * z
                        val col = colorParser.parseColor(it.str("color") ?: "#2A2F3A")
                        strokePaint.color = col
                        strokePaint.strokeCap = Paint.Cap.ROUND
                        val hands = it["hands"] as? JsonObject
                        val hAngle = (((v / 60f) % 12f) / 12f) * (2.0 * PI) - PI / 2.0
                        val mAngle = ((v % 60f) / 60f) * (2.0 * PI) - PI / 2.0
                        for ((key, ang) in listOf("hour" to hAngle, "minute" to mAngle)) {
                            val ho = hands?.get(key) as? JsonObject ?: continue
                            strokePaint.strokeWidth = max((ho.flt("minWidth") ?: 1f) * view.dpr, (ho.flt("width") ?: 0.02f) * z)
                            val len = r * (ho.flt("len") ?: 0.6f)
                            c.drawLine(cx, cy, cx + cos(ang).toFloat() * len, cy + sin(ang).toFloat() * len, strokePaint)
                        }
                        (it["pin"] as? JsonObject)?.let { pin ->
                            fillPaint.color = col
                            c.drawCircle(cx, cy, max((pin.flt("minRadius") ?: 1.5f) * view.dpr, (pin.flt("radius") ?: 0.02f) * z), fillPaint)
                        }
                    }
                }
                "particles" -> {
                    val fromName = it.str("from")
                    val fromObj = fromName?.let { n -> items[n] as? JsonObject }
                    val origin = it.fltList("origin")
                    if (origin.size >= 2) {
                        val lx = sx(origin[0], it.flt("parallax") ?: 1f) + (fromObj?.let { sway(it) } ?: 0f)
                        val ly = sy(origin[1])
                        val spread = it.flt("spread") ?: 1f
                        val drift = it.fltList("drift")
                        val drop = it.flt("drop") ?: 0f
                        val rgbParts = it.str("rgb").orEmpty().split(',').mapNotNull { p -> p.trim().toIntOrNull() }
                        val rr = rgbParts.getOrElse(0) { 255 }; val gg = rgbParts.getOrElse(1) { 245 }; val bb = rgbParts.getOrElse(2) { 220 }
                        val baseAlpha = it.flt("alpha") ?: 0.5f
                        val minRad = (it.flt("minRadius") ?: 1f) * view.dpr
                        val rad = max(minRad, (it.flt("radius") ?: 0.01f) * z)
                        (it["items"] as? JsonArray)?.forEach { pEl ->
                            val pt = pEl as? JsonArray ?: return@forEach
                            val u0 = (pt.getOrNull(0) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0f
                            val vv = (pt.getOrNull(1) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0.5f
                            val ph = (pt.getOrNull(2) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0f
                            val sp = (pt.getOrNull(3) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0.1f
                            val u = (((u0 + view.t * sp) % 1f) + 1f) % 1f
                            val px = lx + (vv - 0.5f) * spread * z * u + sin(view.t * drift.getOrElse(0) { 1f } + ph).toFloat() * drift.getOrElse(1) { 0f } * z
                            val py = ly + drop * z + u * (gy - ly)
                            val aInt = (baseAlpha * sin(PI * u).toFloat() * alpha * 255f).roundToInt().coerceIn(0, 255)
                            fillPaint.color = Color.argb(aInt, rr, gg, bb)
                            c.drawCircle(px, py, rad, fillPaint)
                        }
                    }
                }
            }
        }
        return true
    }

    /** Draws workshop sign picture and marked text (`baked.js:signWords`). */
    fun drawSignWords(c: Canvas, m: JsonObject, view: SetView, state: Map<String, Any?>) {
        val items = m["items"] as? JsonObject ?: return
        val it = items["sign"] as? JsonObject ?: return
        val signText = state["sign"] as? String ?: return
        val board = it["board"] as? JsonObject ?: return
        val centre = board.fltList("centre")
        val tObj = it["text"] as? JsonObject ?: return
        if (centre.size < 2) return

        val ppm = m.flt("pxPerMetre") ?: 200f
        val sc = view.zPx / ppm
        val gy = view.hPx * 0.8f + view.ty * view.zPx
        val mWidth = m.flt("width") ?: 0f
        val mCamX = m.flt("camX") ?: 0f
        val mGroundY = m.flt("groundY") ?: 0f
        val parallax = it.flt("parallax") ?: 1f

        val cx = view.wPx / 2f + (centre[0] - mWidth / 2f) * sc + (mCamX - view.camX) * parallax * view.zPx
        val cy = gy + (centre[1] - mGroundY) * sc
        val bh = (board.flt("h") ?: 0.5f) * view.zPx
        val x = cx; val y = cy - bh / 2f

        val boxParent = tObj["box"] as? JsonObject ?: return
        var box = boxParent["withoutPic"] as? JsonObject ?: return
        val signPic = state["signPic"] as? String
        if (!signPic.isNullOrBlank()) {
            val pObj = it["pic"] as? JsonObject
            if (pObj != null) {
                val ps = (pObj.flt("scale") ?: 0.004f) * view.zPx
                val pl = (pObj.flt("left") ?: 0f) * view.zPx
                val pt = (pObj.flt("top") ?: 0f) * view.zPx
                if (assets.drawPicture(c, signPic, view.t, x + pl, y + pt, 160f * ps, 100f * ps)) {
                    (boxParent["withPic"] as? JsonObject)?.let { box = it }
                }
            }
        }
        if (signText.isBlank()) return

        val tw = (box.flt("w") ?: 1f) * view.zPx
        val tcx = x + (box.flt("cx") ?: 0f) * view.zPx
        val words = signText.split(' ').filter { it.isNotEmpty() }
        var fs = (tObj.flt("size") ?: 0.14f) * view.zPx
        val colors = tObj.strList("colors")
        val colNorm = colorParser.parseColor(colors.getOrElse(0) { "#2A2F3A" })
        val colBold = colorParser.parseColor(colors.getOrElse(1) { "#2F7D5B" })
        val fit = tObj.flt("fit") ?: 0.92f
        val shrink = tObj.flt("shrink") ?: 0.92f

        fun isBold(wd: String) = wd.startsWith("{v:") || wd.startsWith("{t:")
        fun clean(wd: String) = SceneMarkup.plain(wd)
        fun width(ws: List<String>): Float {
            var sum = 0f
            for (wd in ws) {
                textPaint.typeface = Typeface.create(Typeface.SERIF, if (isBold(wd)) Typeface.BOLD else Typeface.NORMAL)
                textPaint.textSize = fs
                sum += textPaint.measureText(clean(wd) + " ")
            }
            return sum
        }

        var lines = listOf(words)
        if (words.size > 1 && width(words) > tw * 0.88f) {
            var best = 1; var bd = Float.MAX_VALUE
            for (i in 1 until words.size) {
                val d = abs(width(words.subList(0, i)) - width(words.subList(i, words.size)))
                if (d < bd) { bd = d; best = i }
            }
            lines = listOf(words.subList(0, best), words.subList(best, words.size))
        }
        while ((lines.maxOfOrNull(::width) ?: 0f) > tw * fit && fs > 6f) fs *= shrink

        val yObj = tObj["y"] as? JsonObject
        val yOne = yObj?.flt("one") ?: 0.5f
        val yTwo = yObj?.fltList("two") ?: listOf(0.36f, 0.68f)
        textPaint.textAlign = Paint.Align.LEFT
        lines.forEachIndexed { li, ln ->
            var tx = tcx - width(ln) / 2f
            val yy = y + bh * (if (lines.size == 1) yOne else yTwo.getOrElse(li) { 0.5f })
            for (wd in ln) {
                val b = isBold(wd)
                val s = clean(wd)
                textPaint.typeface = Typeface.create(Typeface.SERIF, if (b) Typeface.BOLD else Typeface.NORMAL)
                textPaint.textSize = fs
                textPaint.color = if (b) colBold else colNorm
                val fm = textPaint.fontMetrics
                c.drawText(s, tx, yy - (fm.ascent + fm.descent) / 2f, textPaint)
                tx += textPaint.measureText("$s ")
            }
        }
    }
}
