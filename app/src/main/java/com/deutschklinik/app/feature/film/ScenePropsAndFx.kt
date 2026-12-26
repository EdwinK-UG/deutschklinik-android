package com.deutschklinik.app.feature.film

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.deutschklinik.app.state.AppConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

data class StageRect(val x: Float, val y: Float, val w: Float, val h: Float, val who: String? = null)

class PropMove(
    val from: Map<String, Float>,
    val to: Map<String, Float>,
    val path: List<Pair<Float, Float>>?,
    val pathLens: FloatArray?,
    val still: Boolean,
    val t0: Float,
    val dur: Float,
    val arc: Float,
    val linear: Boolean,
    var done: Boolean = false,
)

class PropMorph(
    val from: String,
    val to: String,
    val isPic: Boolean,
    val fx: String,
    val stamp: String,
    val t0: Float,
    val dur: Float,
)

class StageProp(val id: String, val t0: Float) {
    var thing: String? = null
    var word: String? = null
    var pic: String? = null
    var x: Float = 0f
    var y: Float = 0f
    var d: Float = 0f
    var rot: Float = 0f
    var s: Float = 1f
    var alpha: Float = 1f
    var glow: Float = 0f
    var bob: Float = 0f
    var tone: String? = null
    var flip: Boolean = false
    var look: String = "wood"
    var on: String? = null
    var w: Float = 1f
    var free: Boolean = false
    var labels: List<String> = emptyList()
    var vis: Float = 0f
    var show: Boolean = false
    var ph: Float = Random.nextFloat() * (2f * PI.toFloat())
    var sure: Float? = null
    var nx: Float = 0f
    var ny: Float = 0f
    var wordWidthM: Float = 0.6f
    var mv: PropMove? = null
    var mo: PropMorph? = null
}

data class TapeMark(val x: Float, val t: String, val flag: Boolean = false, val t0: Float = -9f)
data class TapeArc(val from: Float, val to: Float, val t: String?, val t0: Float)

class StageTape(
    val from: Float,
    val to: Float,
    val d: Float,
    var marks: MutableList<TapeMark>,
    var lit: Int?,
    var u: Float,
    val look: String,
    var now: Float?,
    var arc: TapeArc?,
)

data class PopBurst(val x: Float, val y: Float, val d: Float, val t0: Float, val r: Float, val seed: Float)
data class RiderLink(val propId: String, val dx: Float)

class AnimalState(val key: String, val kind: String) {
    val ringRadius: Float = when (kind) { "dog" -> 0.42f; "cat" -> 0.30f; else -> 0.20f }
    val walkSpeed: Float = when (kind) { "dog" -> 1.6f; "cat" -> 1.0f; else -> 1.4f }
    val runSpeed: Float = when (kind) { "dog" -> 3.6f; "cat" -> 3.2f; else -> 3.4f }
    var x: Float = 0f
    var d: Float = 0.15f
    var left: Boolean = false
    var show: Boolean = false
    var tx: Float? = null
    var speed: Float = 1f
    var running: Boolean = false
    var t: Float = Random.nextFloat() * 10f
    var hop: Float = 0f
    var spin: Float = 0f
    var alpha: Float = 0f
    var mood: String = "idle"
    var raise: Float = 0f
}

class RingState(val targetKey: String, var caseKind: String, var k: Float = 0f, var want: Float = 1f, var pulse: Float = 1f)
data class BirdsState(val x: Float, val y: Float, val t0: Float)
class PackState(val x: Float, val d: Float, var fill: Float = 0f, var shake: Float = 0f)
class FlyerState(val thing: String, var x: Float, var y: Float, var d: Float, var alpha: Float = 1f, var done: Boolean = false)

data class ClipSpec(val name: String, val url: String, val t0: Float, val rate: Float, val xFrom: Float, val xTo: Float)

/**
 * Holds and renders all Scene Format v1 props, morphs, floor tape/band, bursts, rain, tint, dimming,
 * animals, case rings, birds, and backpack (`requisiten.js` + `tiere.js`).
 */
class PropsFxEngine(
    private val assets: BakedAssets,
    private val setRenderer: SetRenderer,
    private val roomy: Boolean,
) {
    val props = LinkedHashMap<String, StageProp>()
    var tape: StageTape? = null
    val bursts = ArrayList<PopBurst>()
    val riders = LinkedHashMap<String, RiderLink>()

    var dim: Float = 0f
    var rain: Float = 0f
    var rainBack: Boolean = false
    var tint: Float = 0f
    var tintTone: String? = null

    val animals = LinkedHashMap<String, AnimalState>()
    val rings = ArrayList<RingState>()
    var birds: BirdsState? = null
    var pack: PackState? = null
    val flyers = ArrayList<FlyerState>()
    var heldBy: String? = null
    var heldThing: String? = null

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rectF = RectF()
    private val path = Path()

    private data class RainDrop(val u: Float, val v: Float, val sp: Float)
    private val drops: List<RainDrop> = List(240) { i ->
        if (roomy) {
            fun h(k: Int): Float {
                val q = sin(i * 12.9898 + k * 78.233) * 43758.5453
                return (q - floor(q)).toFloat()
            }
            RainDrop(h(1), h(2), 0.8f + h(3) * 0.45f)
        } else {
            RainDrop(((i * 0.6180339) % 1.0).toFloat(), ((i * 0.7548776) % 1.0).toFloat(), (0.8 + ((i * 0.3819) % 1.0) * 0.45).toFloat())
        }
    }

    fun clear(actors: Collection<ActorState>) {
        props.values.forEach { it.mv?.done = true; it.mo = null }
        props.clear()
        tape = null
        dim = 0f; rain = 0f; rainBack = false; tint = 0f; tintTone = null
        bursts.clear(); riders.clear()
        rings.clear(); birds = null; pack = null; flyers.clear()
        heldBy = null; heldThing = null
        for (a in animals.values) { a.raise = 0f; a.mood = "idle"; a.show = false; a.alpha = 0f; a.tx = null }
        for (a in actors) { a.ghost = 0f; a.sit = false }
    }

    fun where(p: StageProp, actors: Map<String, ActorState>, t: Float): Quad {
        var x = p.x; var d = p.d; var y = p.y; var flip = p.flip
        val a = p.on?.let { actors[it] }
        if (a != null) {
            x = a.x + if (a.left) -p.x else p.x
            d = a.d + if (p.d != 0f) p.d else 0.02f
            flip = if (a.left) !p.flip else p.flip
        }
        p.mv?.let { mv ->
            if (mv.arc != 0f) {
                val k = ((t - mv.t0) / mv.dur).coerceIn(0f, 1f)
                val e = if (mv.linear) k else ease(k)
                y += sin(PI * e).toFloat() * mv.arc
            }
        }
        if (p.bob != 0f) y += sin(t * 2.4f + p.ph) * p.bob
        return Quad(x, y, d, flip)
    }

    data class Quad(val x: Float, val y: Float, val d: Float, val flip: Boolean)

    private fun halfSizeM(p: StageProp): Pair<Float, Float> {
        p.thing?.let { kind ->
            assets.thingHalfSizeMetres(kind, p.s)?.let { return it }
        }
        if (p.pic != null) return (BUB_W * p.s) to (BUB_H * p.s)
        return if (p.word != null) (p.wordWidthM / 2f * p.s) to (0.13f * p.s) else (0.2f * p.s) to (0.2f * p.s)
    }

    private fun screenBox(
        p: StageProp,
        actors: Map<String, ActorState>,
        setName: String,
        setState: Map<String, Any?>,
        camX: Float,
        camZ: Float,
        gy: Float,
        wCss: Float,
        t: Float,
    ): StageRect? {
        val w = where(p, actors, t)
        val f = setRenderer.foot(setName, w.x, w.d, camX, camZ, gy, wCss, setState)
        val s = camZ * f.k; val k = p.s; val cx = f.x; val cy = f.y - w.y * s
        if (p.pic != null) {
            val rx = BUB_W * s * k; val ry = BUB_H * s * k
            return StageRect(cx - rx, cy - ry, rx * 2f, ry * 2f)
        }
        if (p.word == null) return null
        val px = max(12f, 0.15f * s) * k
        if (p.look == "flag") {
            val cw = max(0f, p.wordWidthM * s * k - px); val pole = 1.05f * s * k
            return StageRect(cx, cy - pole, cw, pole)
        }
        if (p.look == "slot") {
            val sw = p.w * s * k; val sh = 0.36f * s * k; val lab = max(11f, 0.12f * s) * k * 1.55f
            return StageRect(cx - sw / 2f, cy - sh / 2f - lab, sw, sh + lab)
        }
        val pw = p.wordWidthM * s * k; val ph = px * 1.9f
        return StageRect(cx - pw / 2f, cy - ph / 2f, pw, ph)
    }

    fun step(
        t: Float,
        dt: Float,
        actors: Map<String, ActorState>,
        setName: String,
        setState: Map<String, Any?>,
        camX: Float,
        camZ: Float,
        baseX: Float,
        baseK: Float,
        gy: Float,
        wCss: Float,
        hCss: Float,
    ) {
        // Animals & held item
        heldBy?.let { by ->
            heldThing?.let { th ->
                val a = animals[by]; val item = animals[th]
                if (a != null && item != null) {
                    item.x = a.x + if (a.left) -0.5f else 0.5f
                    item.d = a.d + 0.01f
                    item.left = a.left
                }
            }
        }
        for (a in animals.values) {
            a.t += dt
            a.alpha += ((if (a.show) 1f else 0f) - a.alpha) * min(1f, dt * 6f)
            a.hop = max(0f, a.hop - dt * 2.4f)
            val tx = a.tx
            if (tx != null) {
                val dir = if (tx >= a.x) 1f else -1f
                val mv = a.speed * dt
                if (abs(tx - a.x) <= mv) { a.x = tx; a.tx = null; a.running = false }
                else a.x += dir * mv
                if (a.kind == "ball") a.spin += dir * mv / 0.12f
            }
        }
        val rIter = rings.iterator()
        while (rIter.hasNext()) {
            val r = rIter.next()
            r.k += (r.want - r.k) * min(1f, dt * 5f)
            r.pulse = max(0f, r.pulse - dt * 1.5f)
            if (r.want <= 0f && r.k <= 0.02f) rIter.remove()
        }
        pack?.let { it.shake = max(0f, it.shake - dt * 2.5f) }

        // Props vis, nudge, move, morph
        val m = Platz.margin(wCss)
        for (p in props.values) {
            p.vis += ((if (p.show) 1f else 0f) - p.vis) * min(1f, dt * 9f)
            if ((p.word != null || p.pic != null) && !p.free) {
                val b = screenBox(p, actors, setName, setState, camX, camZ, gy, wCss, t)
                val (tx, ty) = if (b != null) {
                    val inPic = b.x < wCss && b.x + b.w > 0f && b.y < hCss && b.y + b.h > 0f
                    if (!inPic && abs(where(p, actors, t).x - baseX) > 3.1f / max(0.1f, baseK)) 0f to 0f
                    else fitOffset(b.x, b.w, wCss, m) to fitOffset(b.y, b.h, hCss, m)
                } else 0f to 0f
                val e = if (p.vis < 0.05f) 1f else min(1f, max(dt, 0.016f) * 8f)
                p.nx += (tx - p.nx) * e
                p.ny += (ty - p.ny) * e
            } else {
                p.nx = 0f; p.ny = 0f
            }
            val mv = p.mv
            if (mv != null && !mv.done) {
                val k = ((t - mv.t0) / mv.dur).coerceIn(0f, 1f)
                val e = if (mv.linear) k else ease(k)
                if (mv.path != null && mv.pathLens != null && mv.path.size > 1) {
                    val pts = mv.path; val lens = mv.pathLens
                    val n = lens.lastIndex; val q = e * lens[n]
                    var j = 1; while (j < n && lens[j] < q) j++
                    val u = (q - lens[j - 1]) / max(1e-6f, lens[j] - lens[j - 1])
                    val (ax, ay) = pts[j - 1]; val (bx, by) = pts[j]
                    p.x = ax + (bx - ax) * u; p.y = ay + (by - ay) * u
                    if (!mv.still) {
                        val back = bx < ax - 1e-3f
                        val lean = (-atan2((by - ay).toDouble(), (abs(bx - ax) + 0.02f).toDouble()).toFloat() * 0.5f).coerceIn(-0.5f, 0.5f)
                        if (abs(bx - ax) > 0.02f) p.flip = back
                        val targetRot = if (k >= 1f) 0f else if (p.flip) -lean else lean
                        p.rot += (targetRot - p.rot) * if (k >= 1f) 1f else 0.18f
                    }
                }
                for ((f, target) in mv.to) {
                    val start = mv.from[f] ?: 0f
                    val v = start + (target - start) * e
                    when (f) {
                        "x" -> p.x = v; "y" -> p.y = v; "d" -> p.d = v; "rot" -> p.rot = v
                        "s" -> p.s = v; "alpha" -> p.alpha = v; "glow" -> p.glow = v; "w" -> p.w = v
                    }
                }
                if (k >= 1f) mv.done = true
            }
            val mo = p.mo
            if (mo != null && t - mo.t0 >= mo.dur) {
                if (mo.isPic) p.pic = mo.to else p.word = mo.to
                p.mo = null
            }
        }
        // Riders move with their prop (e.g. Lena & Opa in boat on Pilot Ch 97)
        for ((who, link) in riders) {
            val a = actors[who]; val p = props[link.propId]
            if (a != null && p != null) {
                val px = where(p, actors, t).x
                a.x = px + link.dx
                a.tx = null
                a.bob = if (p.mv?.done == false && a.y != 0f) 0.01f * sin(px * 8f + link.dx) else 0f
            }
        }
        bursts.removeAll { (t - it.t0) >= 0.6f }
    }

    fun occupied(
        actors: Map<String, ActorState>,
        setName: String,
        setState: Map<String, Any?>,
        camX: Float,
        camZ: Float,
        gy: Float,
        wCss: Float,
        t: Float,
    ): List<StageRect> {
        val out = ArrayList<StageRect>()
        for (p in props.values) {
            if (!p.show || p.vis < 0.5f || p.alpha < 0.3f) continue
            val w = where(p, actors, t)
            val f = setRenderer.foot(setName, w.x, w.d, camX, camZ, gy, wCss, setState)
            val s = camZ * f.k
            val (hw, hh) = halfSizeM(p)
            out.add(StageRect(f.x + p.nx - hw * s, f.y + p.ny - w.y * s - hh * s, hw * 2f * s, hh * 2f * s, "prop:${p.id}"))
        }
        return out
    }

    /** Computes `S.low` and `S.high` for `roomy` camera tilt (`requisiten.js:354`). */
    fun roomyBounds(
        actors: Map<String, ActorState>,
        setName: String,
        setState: Map<String, Any?>,
        camX: Float,
        camZ: Float,
        gy: Float,
        wCss: Float,
        t: Float,
    ): Pair<Float?, List<Triple<Float, Float, Float>>> {
        var low: Float? = null
        val high = ArrayList<Triple<Float, Float, Float>>()
        for (p in props.values) {
            if (!p.show || p.alpha < 0.3f) continue
            val b = screenBox(p, actors, setName, setState, camX, camZ, gy, wCss, t)
            if (b == null) {
                val q = where(p, actors, t)
                val y = q.y - max(0f, q.d) * 0.55f
                if (y < 0f) low = min(low ?: 9f, y - 0.05f)
            } else if (p.pic != null) {
                high.add(Triple(where(p, actors, t).x, b.w / camZ, (gy - b.y) / camZ))
            } else {
                low = min(low ?: 9f, (gy - b.y - b.h) / camZ - 0.05f)
            }
        }
        return low to high
    }

    /* ---------- Drawing: `propsb` (behind people) & `props` (in front of fg) ---------- */

    fun drawBackProps(
        c: Canvas,
        actors: Map<String, ActorState>,
        setName: String,
        setState: Map<String, Any?>,
        camX: Float,
        camZ: Float,
        gy: Float,
        wCss: Float,
        t: Float,
        dpr: Float,
    ) {
        if (!roomy) return
        c.save(); c.scale(dpr, dpr)
        props.values.filter { it.vis > 0.01f && where(it, actors, t).d <= -0.35f }
            .sortedBy { where(it, actors, t).d }
            .forEach { drawProp(c, it, actors, setName, setState, camX, camZ, gy, wCss, t) }
        c.restore()
    }

    fun drawFxLayer(
        c: Canvas,
        backHalf: Boolean,
        actors: Map<String, ActorState>,
        setName: String,
        setState: Map<String, Any?>,
        camX: Float,
        camZ: Float,
        gy: Float,
        wCss: Float,
        t: Float,
        dpr: Float,
    ) {
        c.save(); c.scale(dpr, dpr)
        // Rings
        for (r in rings) {
            val targetA = actors[r.targetKey]
            val targetAn = animals[r.targetKey]
            val (fx, fy, fk, rad, al) = when {
                targetA != null -> {
                    val f = setRenderer.foot(setName, targetA.x, targetA.d, camX, camZ, gy, wCss, setState)
                    Tuple5(f.x, f.y, f.k, 0.48f, if (targetA.show) 1f else 0f)
                }
                targetAn != null -> {
                    val f = setRenderer.foot(setName, targetAn.x, targetAn.d, camX, camZ, gy, wCss, setState)
                    Tuple5(f.x, f.y, f.k, targetAn.ringRadius, targetAn.alpha)
                }
                else -> continue
            }
            val a = r.k * al
            if (a <= 0.01f) continue
            val col = CASE_COLORS[r.caseKind]?.second ?: 0xFFD48A12.toInt()
            val s = camZ * fk
            val rx = rad * s * (1f + 0.1f * sin(PI * r.pulse).toFloat())
            val ry = rx * 0.3f
            strokePaint.color = col
            strokePaint.alpha = (a * 230f).roundToInt().coerceIn(0, 255)
            strokePaint.strokeWidth = max(2f, 0.03f * s)
            rectF.set(fx - rx, fy - ry, fx + rx, fy + ry)
            c.drawArc(rectF, if (backHalf) 180f else 0f, 180f, false, strokePaint)
            if (!backHalf) {
                val badge = r.caseKind.uppercase()
                fillPaint.color = col
                fillPaint.alpha = (a * 255f).roundToInt().coerceIn(0, 255)
                val br = max(9f, 0.11f * s)
                c.drawCircle(fx, fy + ry, br, fillPaint)
                textPaint.color = Color.WHITE
                textPaint.alpha = fillPaint.alpha
                textPaint.textSize = br * 1.25f
                textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textPaint.textAlign = Paint.Align.CENTER
                val fm = textPaint.fontMetrics
                c.drawText(badge, fx, fy + ry - (fm.ascent + fm.descent) / 2f, textPaint)
            }
        }
        if (!backHalf) {
            // Animals + backpack sorted by d
            val drawables = ArrayList<Pair<Float, () -> Unit>>()
            for (an in animals.values) {
                if (an.alpha <= 0.02f) continue
                drawables.add(an.d to {
                    val f = setRenderer.foot(setName, an.x, an.d, camX, camZ, gy, wCss, setState)
                    val st = when {
                        an.running -> "run"
                        an.tx != null -> "walk"
                        an.mood != "idle" -> an.mood
                        else -> "idle"
                    }
                    assets.drawAnimal(c, an.kind, st, an.running, an.t, an.hop, an.left, an.raise, an.spin, f.x, f.y, camZ * f.k, an.alpha)
                })
            }
            pack?.let { pk ->
                drawables.add(pk.d to {
                    val f = setRenderer.foot(setName, pk.x, pk.d, camX, camZ, gy, wCss, setState)
                    assets.drawPack(c, pk.fill, pk.shake, f.x, f.y, camZ * f.k, t)
                })
            }
            drawables.sortBy { it.first }
            drawables.forEach { it.second() }
            for (fl in flyers) {
                if (fl.alpha <= 0.02f) continue
                val f = setRenderer.foot(setName, fl.x, fl.d, camX, camZ, gy, wCss, setState)
                assets.drawThing(c, fl.thing, f.x, f.y - fl.y * camZ * f.k, camZ * f.k, alpha = fl.alpha)
            }
            birds?.let { bd ->
                val gy1 = setRenderer.foot(setName, 0f, -1f, camX, camZ, gy, wCss, setState).y
                assets.drawBirds(c, t - bd.t0, bd.x, bd.y, { wx -> wCss / 2f + (wx - camX) * camZ }, gy1, camZ)
            }
        }
        c.restore()
    }

    fun drawFrontProps(
        c: Canvas,
        actors: Map<String, ActorState>,
        setName: String,
        setState: Map<String, Any?>,
        camX: Float,
        camZ: Float,
        gy: Float,
        wCss: Float,
        hCss: Float,
        t: Float,
        dpr: Float,
    ) {
        c.save(); c.scale(dpr, dpr)
        val labels = ArrayList<StageRect>()
        tape?.let { drawTape(c, it, setName, setState, camX, camZ, gy, wCss, t, top = false, labels = labels) }
        props.values.filter { it.vis > 0.01f && (!roomy || where(it, actors, t).d > -0.35f) }
            .sortedBy { where(it, actors, t).d }
            .forEach { drawProp(c, it, actors, setName, setState, camX, camZ, gy, wCss, t) }
        tape?.let { drawTape(c, it, setName, setState, camX, camZ, gy, wCss, t, top = true, labels = labels) }

        for (b in bursts) drawBurst(c, b, setName, setState, camX, camZ, gy, wCss, t)
        if (rain > 0.005f) drawRain(c, camZ, wCss, hCss, t)
        if ((tintTone == "wish" || tintTone == "future") && tint > 0.005f) {
            val isWish = tintTone == "wish"
            val r = if (isWish) 170 else 175
            val g = if (isWish) 120 else 225
            val b = 255
            val maxR = hypot(wCss / 2f, hCss / 2f).coerceAtLeast(1f)
            fillPaint.shader = RadialGradient(
                wCss / 2f, hCss / 2f, maxR,
                intArrayOf(Color.argb((0.06f * tint * 255f).roundToInt().coerceIn(0, 255), r, g, b), Color.argb((0.50f * tint * 255f).roundToInt().coerceIn(0, 255), r, g, b)),
                floatArrayOf(0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, 0f, wCss, hCss, fillPaint)
            fillPaint.shader = null
            if (!isWish) {
                fillPaint.color = Color.argb((0.08f * tint * 255f).roundToInt().coerceIn(0, 255), 255, 255, 255)
                c.drawRect(0f, 0f, wCss, hCss, fillPaint)
            }
        }
        if (dim > 0.001f) {
            fillPaint.color = Color.argb((0.8f * dim * 255f).roundToInt().coerceIn(0, 255), 8, 12, 28)
            c.drawRect(0f, 0f, wCss, hCss, fillPaint)
        }
        c.restore()
    }

    private fun drawProp(
        c: Canvas,
        p: StageProp,
        actors: Map<String, ActorState>,
        setName: String,
        setState: Map<String, Any?>,
        camX: Float,
        camZ: Float,
        gy: Float,
        wCss: Float,
        t: Float,
    ) {
        val w = where(p, actors, t)
        val f = setRenderer.foot(setName, w.x, w.d, camX, camZ, gy, wCss, setState)
        val s = camZ * f.k
        val cx = f.x + p.nx
        val cy = f.y + p.ny - w.y * s
        val popScale = 0.4f + 0.6f * p.vis
        val totalAlpha = (p.alpha * p.vis).coerceIn(0f, 1f)
        if (totalAlpha <= 0.01f) return

        c.save()
        c.translate(cx, cy)
        if (p.rot != 0f) c.rotate((p.rot * 180.0 / PI).toFloat())
        val sc = p.s * popScale
        c.scale(if (w.flip) -sc else sc, sc)
        when {
            p.thing != null -> {
                assets.drawThing(c, p.thing!!, 0f, 0f, s, 0f, 1f, t, totalAlpha)
                if (p.glow > 0f && p.tone != "ghost") {
                    assets.drawThing(c, p.thing!!, 0f, 0f, s, 0f, 1f, t, totalAlpha * min(1f, p.glow) * 0.5f)
                }
            }
            p.word != null -> drawWord(c, p, s, t, totalAlpha)
            p.pic != null -> drawPic(c, p, s, t, totalAlpha)
        }
        c.restore()
    }

    private fun drawWord(c: Canvas, p: StageProp, s: Float, t: Float, alpha: Float) {
        val word = p.word.orEmpty()
        if (p.look == "slot") {
            val px = max(11f, 0.12f * s); val w = p.w * s; val h = 0.36f * s
            rectF.set(-w / 2f, -h / 2f, w / 2f, h / 2f)
            fillPaint.color = Color.argb((0.22f * alpha * 255f).roundToInt(), 255, 248, 220)
            c.drawRoundRect(rectF, h * 0.22f, h * 0.22f, fillPaint)
            strokePaint.color = Color.parseColor("#E0A92A")
            strokePaint.strokeWidth = max(2f, 0.025f * s)
            strokePaint.pathEffect = DashPathEffect(floatArrayOf(px * 0.5f, px * 0.3f), 0f)
            c.drawRoundRect(rectF, h * 0.22f, h * 0.22f, strokePaint)
            strokePaint.pathEffect = null
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textPaint.textSize = px; textPaint.textAlign = Paint.Align.CENTER
            val label = SceneMarkup.plain(word)
            val tw = textPaint.measureText(label) + px
            rectF.set(-tw / 2f, -h / 2f - px * 1.55f, tw / 2f, -h / 2f - px * 0.2f)
            fillPaint.color = Color.parseColor("#E0A92A")
            c.drawRoundRect(rectF, px * 0.3f, px * 0.3f, fillPaint)
            textPaint.color = Color.parseColor("#FFFCF6")
            val fm = textPaint.fontMetrics
            c.drawText(label, 0f, -h / 2f - px * 0.85f - (fm.ascent + fm.descent) / 2f, textPaint)
            p.wordWidthM = w / s
            return
        }
        val px = max(12f, 0.15f * s)
        val mo = p.mo
        val k = if (mo != null) ((t - mo.t0) / mo.dur).coerceIn(0f, 1f) else 0f
        val layoutA = measureWord(mo?.from ?: word, px)
        val layoutB = mo?.let { measureWord(it.to, px) }
        val fk = if (mo != null && mo.fx == "fold") {
            when {
                k < 0.45f -> 1f - 0.9f * ease(k / 0.45f)
                k < 0.55f -> 0.1f
                else -> 0.1f + 0.9f * ease((k - 0.55f) / 0.45f)
            }
        } else 1f
        val w = when {
            layoutB == null -> layoutA.totalW
            mo.fx in setOf("shave", "grow", "cork") -> layoutA.totalW + (layoutB.totalW - layoutA.totalW) * ease(min(1f, k * 1.4f))
            mo.fx == "fold" -> (if (k < 0.5f) layoutA.totalW else layoutB.totalW) * fk
            else -> if (k < 0.5f) layoutA.totalW else layoutB.totalW
        }
        p.wordWidthM = (w + px * 1.2f) / s
        val pw = w + px * 1.2f; val ph = px * 1.9f
        val aInt = (alpha * 255f).roundToInt().coerceIn(0, 255)
        rectF.set(-pw / 2f, -ph / 2f, pw / 2f, ph / 2f)
        when (p.look) {
            "paper" -> { fillPaint.color = Color.argb(aInt, 255, 253, 246); c.drawRoundRect(rectF, px * 0.2f, px * 0.2f, fillPaint) }
            "stone" -> {
                fillPaint.color = Color.argb(aInt, 169, 173, 178)
                c.drawRoundRect(rectF, px * 0.35f, px * 0.35f, fillPaint)
            }
            "iron" -> {
                fillPaint.color = Color.argb(aInt, 198, 208, 218)
                c.drawRoundRect(rectF, px * 0.3f, px * 0.3f, fillPaint)
                strokePaint.color = Color.argb(aInt, 93, 104, 115); strokePaint.strokeWidth = max(1f, px * 0.07f)
                c.drawRoundRect(rectF, px * 0.3f, px * 0.3f, strokePaint)
            }
            "magnet" -> {
                fillPaint.color = Color.argb(aInt, 208, 54, 43)
                c.drawRoundRect(rectF, px * 0.3f, px * 0.3f, fillPaint)
            }
            "flag" -> {
                val pole = 1.05f * s; val cw = layoutA.totalW + px * 1.6f; val ch = px * 2.0f; val top = -pole
                fillPaint.color = Color.argb(aInt, 91, 58, 34)
                c.drawRect(-max(1.5f, 0.02f * s), top, max(1.5f, 0.02f * s), 0f, fillPaint)
                rectF.set(0f, top + ch * 0.1f, cw, top + ch * 1.1f)
                fillPaint.color = Color.argb(aInt, 255, 253, 246)
                c.drawRect(rectF, fillPaint)
                drawRuns(c, layoutA, px * 0.4f, top + ch * 0.6f, px, "paper", alpha)
                p.wordWidthM = (cw + px) / s
                return
            }
            else -> { // wood
                fillPaint.color = Color.argb(aInt, 224, 181, 122)
                c.drawRoundRect(rectF, px * 0.25f, px * 0.25f, fillPaint)
                fillPaint.color = Color.argb((aInt * 0.55f).roundToInt(), 122, 79, 44)
                c.drawRect(-pw / 2f, ph / 2f - 3f, pw / 2f, ph / 2f, fillPaint)
            }
        }
        val activeLayout = if (mo != null && k >= 0.5f && layoutB != null) layoutB else layoutA
        c.save()
        if (mo != null && mo.fx == "fold") c.scale(max(0.02f, fk), 1f)
        else if (mo != null && (mo.fx == "flip" || mo.fx == "stamp")) {
            val at = if (mo.fx == "stamp") 0.55f else 0f
            val kf = ((k - at) / (1f - at)).coerceIn(0f, 1f)
            c.scale(1f, max(0.02f, abs(cos(kf * PI)).toFloat()))
        }
        drawRuns(c, activeLayout, -activeLayout.totalW / 2f, 0f, px, p.look, alpha)
        c.restore()
    }

    private data class MeasuredRun(val run: SceneMarkup.Run, val x: Float, val w: Float)
    private data class WordLayout(val runs: List<MeasuredRun>, val totalW: Float)

    private fun measureWord(word: String, px: Float): WordLayout {
        textPaint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        textPaint.textSize = px
        val pad = px * 0.18f
        var x = 0f
        val list = SceneMarkup.runs(word).map { r ->
            val w = textPaint.measureText(r.text) + if (r.kind != null) pad * 2f else 0f
            MeasuredRun(r, x, w).also { x += w }
        }
        return WordLayout(list, x)
    }

    private fun drawRuns(c: Canvas, layout: WordLayout, x0: Float, y: Float, px: Float, look: String, alpha: Float) {
        val pad = px * 0.18f; val h = px * 1.25f
        val aInt = (alpha * 255f).roundToInt().coerceIn(0, 255)
        textPaint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        textPaint.textSize = px; textPaint.textAlign = Paint.Align.LEFT
        val fm = textPaint.fontMetrics
        val textY = y - (fm.ascent + fm.descent) / 2f + px * 0.04f
        for (m in layout.runs) {
            val rx = x0 + m.x
            rectF.set(rx, y - h / 2f, rx + m.w, y + h / 2f)
            when (m.run.kind) {
                "e" -> { fillPaint.color = withAlpha(0xFFF2C94C.toInt(), aInt); c.drawRoundRect(rectF, px * 0.22f, px * 0.22f, fillPaint) }
                "v" -> { fillPaint.color = withAlpha(0xFF2A2F3A.toInt(), aInt); c.drawRoundRect(rectF, px * 0.22f, px * 0.22f, fillPaint) }
                "k" -> { fillPaint.color = withAlpha(WISH_COLOR, aInt); c.drawRoundRect(rectF, px * 0.22f, px * 0.22f, fillPaint) }
                "t" -> { strokePaint.color = withAlpha(0xFF2A2F3A.toInt(), aInt); strokePaint.strokeWidth = max(1f, px * 0.07f); c.drawRoundRect(rectF, px * 0.22f, px * 0.22f, strokePaint) }
                else -> CASE_COLORS[m.run.kind]?.let { (bg, _) ->
                    fillPaint.color = withAlpha(bg, aInt); c.drawRoundRect(rectF, px * 0.22f, px * 0.22f, fillPaint)
                }
            }
            val ink = when {
                m.run.kind == "v" || m.run.kind == "k" -> 0xFFFFFCF6.toInt()
                CASE_COLORS[m.run.kind] != null -> CASE_COLORS[m.run.kind]!!.second
                look == "stone" -> 0xFF2F3338.toInt()
                else -> 0xFF3A2414.toInt()
            }
            textPaint.color = withAlpha(ink, aInt)
            c.drawText(m.run.text, rx + if (m.run.kind != null) pad else 0f, textY, textPaint)
        }
    }

    private fun drawPic(c: Canvas, p: StageProp, s: Float, t: Float, alpha: Float) {
        val mo = p.mo
        val mk = if (mo != null) ((t - mo.t0) / mo.dur).coerceIn(0f, 1f) else 0f
        val name = if (mo != null) (if (mk < 0.5f) mo.from else mo.to) else p.pic.orEmpty()
        if (p.look == "photo") {
            val bw = 1.12f * s; val bh = bw * 0.625f
            c.save()
            if (mo != null) c.scale(1f, max(0.03f, abs(cos(PI * mk)).toFloat()))
            fillPaint.color = withAlpha(0xFFFFFDF6.toInt(), (alpha * 255f).roundToInt())
            c.drawRect(-bw / 2f, -bh / 2f, bw / 2f, bh / 2f, fillPaint)
            if (name.isNotEmpty()) {
                c.clipRect(-bw / 2f, -bh / 2f, bw / 2f, bh / 2f)
                assets.drawPicture(c, name, t - p.t0, -bw / 2f, -bh / 2f, bw, bh, alpha)
            }
            c.restore()
            return
        }
        val rx = BUB_W * s; val ry = BUB_H * s
        val wish = p.tone == "wish"
        val guess = p.tone == "guess"
        val gs = when {
            !guess -> 0f
            p.sure == null -> 1f
            else -> 1f - ease(((t - p.sure!!) / 0.6f).coerceIn(0f, 1f))
        }
        c.save()
        if (mo != null) c.scale(1f, max(0.03f, abs(cos(PI * mk)).toFloat()))
        rectF.set(-rx, -ry, rx, ry)
        fillPaint.color = if (wish) Color.argb((0.92f * alpha * 255f).roundToInt(), 240, 228, 255)
        else Color.argb(((0.94f - 0.45f * gs) * alpha * 255f).roundToInt(), 250, 252, 255)
        c.drawOval(rectF, fillPaint)
        strokePaint.color = withAlpha(if (wish) WISH_COLOR else if (guess) 0xFF5D6B7C.toInt() else 0xFF8A95A3.toInt(), (alpha * 255f).roundToInt())
        strokePaint.strokeWidth = max(1.5f, 0.025f * s) * (1f + 0.4f * gs)
        if (gs > 0.02f) strokePaint.pathEffect = DashPathEffect(floatArrayOf(max(4f, 0.06f * s) * gs + 0.01f, max(3f, 0.04f * s) * gs), 0f)
        c.drawOval(rectF, strokePaint)
        strokePaint.pathEffect = null

        if (name.isNotEmpty()) {
            c.save()
            path.reset()
            rectF.set(-rx * 0.93f, -ry * 0.9f, rx * 0.93f, ry * 0.9f)
            path.addOval(rectF, Path.Direction.CW)
            c.clipPath(path)
            val bw = rx * if (p.look == "full") 2.16f else 1.55f
            val bh = bw * 0.625f
            assets.drawPicture(c, name, t - p.t0, -bw / 2f, -bh / 2f, bw, bh, alpha * (1f - 0.5f * gs))
            c.restore()
        }
        if (guess) {
            val bk = if (p.sure == null) 0f else ((t - p.sure!!) / 0.6f).coerceIn(0f, 1f)
            val ok = bk >= 0.5f
            val br = max(9f, 0.14f * s)
            c.save()
            c.translate(rx * 0.72f, -ry * 0.65f)
            c.scale(max(0.05f, abs(cos(PI * bk)).toFloat()), 1f)
            fillPaint.color = withAlpha(if (ok) 0xFF2F9E5B.toInt() else 0xFF2F7FD1.toInt(), (alpha * 255f).roundToInt())
            c.drawCircle(0f, 0f, br, fillPaint)
            textPaint.color = Color.WHITE; textPaint.textAlign = Paint.Align.CENTER
            textPaint.textSize = br * 1.3f; textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            val fm = textPaint.fontMetrics
            c.drawText(if (ok) "✓" else "?", 0f, -(fm.ascent + fm.descent) / 2f, textPaint)
            c.restore()
        }
        c.restore()
    }

    private fun drawBurst(c: Canvas, b: PopBurst, setName: String, setState: Map<String, Any?>, camX: Float, camZ: Float, gy: Float, wCss: Float, t: Float) {
        val k = (t - b.t0) / 0.6f
        if (k >= 1f || k < 0f) return
        val f = setRenderer.foot(setName, b.x, b.d, camX, camZ, gy, wCss, setState)
        val s = camZ * f.k; val cx = f.x; val cy = f.y - b.y * s
        val e = 1f - (1f - k) * (1f - k)
        val aInt = ((1f - k) * 255f).roundToInt().coerceIn(0, 255)
        strokePaint.color = withAlpha(WISH_COLOR, aInt)
        strokePaint.strokeWidth = max(1.5f, 0.03f * s * (1f - k))
        val rx = b.r * s * (0.8f + 0.7f * e); val ry = b.r * s * (0.6f + 0.5f * e)
        rectF.set(cx - rx, cy - ry, cx + rx, cy + ry)
        c.drawOval(rectF, strokePaint)
        fillPaint.color = withAlpha(0xFFFBF6FF.toInt(), aInt)
        val starR = max(2f, 0.05f * s)
        for (i in 0 until 14) {
            val ang = b.seed + (i * 2.0 * PI / 14.0)
            val rr = b.r * s * (0.6f + 1.1f * e) * (0.8f + 0.3f * sin(i * 7.3).toFloat())
            val sx = cx + cos(ang).toFloat() * rr
            val sy = cy + sin(ang).toFloat() * rr * 0.8f + e * 0.15f * s
            c.drawCircle(sx, sy, starR, fillPaint)
        }
    }

    private fun drawRain(c: Canvas, z: Float, wCss: Float, hCss: Float, t: Float) {
        val n = (drops.size * min(1f, rain)).toInt()
        val len = 0.22f * z
        val dir = if (rainBack) -1f else 1f
        strokePaint.color = Color.argb(158, 214, 226, 242)
        strokePaint.strokeWidth = max(1f, 0.012f * z)
        strokePaint.strokeCap = Paint.Cap.ROUND
        for (i in 0 until n) {
            val q = drops[i]
            val mod = (((q.v + dir * t * 0.9f * q.sp) % 1f) + 1f) % 1f
            val y = mod * (hCss + len) - len
            val x = q.u * (wCss + 0.3f * hCss) - 0.15f * hCss + (y / max(1f, hCss)) * 0.15f * hCss
            c.drawLine(x, y, x - len * 0.18f, y + len, strokePaint)
        }
    }

    private fun drawTape(
        c: Canvas,
        tapeObj: StageTape,
        setName: String,
        setState: Map<String, Any?>,
        camX: Float,
        camZ: Float,
        gy: Float,
        wCss: Float,
        t: Float,
        top: Boolean,
        labels: MutableList<StageRect>,
    ) {
        val x1 = tapeObj.from + (tapeObj.to - tapeObj.from) * tapeObj.u
        if (x1 <= tapeObj.from + 0.01f) return
        val a = setRenderer.foot(setName, tapeObj.from, tapeObj.d, camX, camZ, gy, wCss, setState)
        val b = setRenderer.foot(setName, x1, tapeObj.d, camX, camZ, gy, wCss, setState)
        val s = camZ * a.k

        if (tapeObj.look == "band") {
            val h = max(7f, 0.1f * s)
            if (!top) {
                val endF = setRenderer.foot(setName, tapeObj.to, tapeObj.d, camX, camZ, gy, wCss, setState)
                val now = tapeObj.now ?: ((tapeObj.from + tapeObj.to) / 2f)
                val n = setRenderer.foot(setName, now, tapeObj.d, camX, camZ, gy, wCss, setState)
                val span = max(1f, endF.x - a.x)
                val atNow = ((n.x - a.x) / span).coerceIn(0.05f, 0.95f)
                fillPaint.shader = LinearGradient(
                    a.x, 0f, a.x + span, 0f,
                    intArrayOf(0x40A5743F, 0xFFF2C94C.toInt(), 0xFFFFFCEB.toInt(), 0xE6CDEBFF.toInt(), 0x4DCDEBFF),
                    floatArrayOf(0f, max(0f, atNow - 0.03f), atNow, min(1f, atNow + 0.04f), 1f),
                    Shader.TileMode.CLAMP,
                )
                rectF.set(a.x, a.y - h / 2f, b.x, a.y + h / 2f)
                c.drawRoundRect(rectF, h / 2f, h / 2f, fillPaint)
                fillPaint.shader = null
                if (now <= x1) {
                    val pr = 1f + 0.12f * sin(t * 3f)
                    fillPaint.color = 0xFFFFFDF2.toInt()
                    rectF.set(n.x - h * 1.5f * pr, n.y - h * 0.9f * pr, n.x + h * 1.5f * pr, n.y + h * 0.9f * pr)
                    c.drawOval(rectF, fillPaint)
                    strokePaint.color = 0xFFE0A92A.toInt(); strokePaint.strokeWidth = 2f
                    c.drawOval(rectF, strokePaint)
                }
            } else {
                tapeObj.marks.forEachIndexed { idx, mk ->
                    if (mk.x <= x1 + 0.01f) drawTapeMark(c, tapeObj, mk, idx, s, setRenderer.foot(setName, mk.x, tapeObj.d, camX, camZ, gy, wCss, setState), wCss, t, labels)
                }
            }
            return
        }
        if (top) return
        val h = max(5f, 0.075f * s)
        fillPaint.color = 0xFFF2C94C.toInt()
        c.drawRect(a.x, a.y - h / 2f, b.x, a.y + h / 2f, fillPaint)
        strokePaint.color = 0xFFB8902E.toInt(); strokePaint.strokeWidth = 1f
        c.drawRect(a.x, a.y - h / 2f, b.x, a.y + h / 2f, strokePaint)
        strokePaint.color = Color.argb(190, 42, 47, 58)
        var x = ceil(tapeObj.from * 10f) / 10f
        while (x <= x1) {
            val px = setRenderer.foot(setName, x, tapeObj.d, camX, camZ, gy, wCss, setState).x
            val big = abs(x * 2f - (x * 2f).roundToInt()) < 0.01f
            c.drawLine(px, a.y - h / 2f, px, a.y - h / 2f + h * if (big) 0.75f else 0.4f, strokePaint)
            x += 0.1f
        }
        fillPaint.color = 0xFFD9B24A.toInt()
        c.drawCircle(b.x, b.y, h * 0.9f, fillPaint)
        tapeObj.marks.forEachIndexed { idx, mk ->
            if (mk.x <= x1) drawTapeMark(c, tapeObj, mk, idx, s, setRenderer.foot(setName, mk.x, tapeObj.d, camX, camZ, gy, wCss, setState), wCss, t, labels)
        }
    }

    private fun drawTapeMark(
        c: Canvas,
        tapeObj: StageTape,
        mk: TapeMark,
        idx: Int,
        s: Float,
        f: StageFoot,
        wCss: Float,
        t: Float,
        labels: MutableList<StageRect>,
    ) {
        val lit = tapeObj.lit == idx
        val dimmed = tapeObj.lit != null && !lit
        val px = max(13f, 0.17f * s) * if (lit) 1.2f else 1f
        val post0 = (if (mk.flag) 0.75f else 0.42f) * s
        val pop = if (mk.t0 > 0f) ((t - mk.t0) / 0.35f).coerceIn(0f, 1f) else 1f
        val sc = if (pop < 1f) 0.4f + 0.6f * ease(pop) + sin(PI * pop).toFloat() * 0.12f else 1f
        val aInt = if (dimmed) 140 else 255

        textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textPaint.textSize = px; textPaint.textAlign = Paint.Align.CENTER
        val tw = textPaint.measureText(mk.t) + px * 0.9f
        val bh = px * 1.5f
        val mg = Platz.margin(wCss)
        val lx = fitOffset(f.x - tw / 2f, tw, wCss, mg)
        var box = StageRect(f.x - tw / 2f + lx, f.y - post0 - bh, tw, bh)
        var lift = 0f
        repeat(6) {
            val hit = labels.firstOrNull { q -> q.x < box.x + box.w + 3f && box.x < q.x + q.w + 3f && q.y < box.y + box.h + 2f && box.y < q.y + q.h + 2f }
            if (hit != null) {
                val dy = box.y + box.h + 3f - hit.y
                lift += dy
                box = box.copy(y = box.y - dy)
            }
        }
        labels.add(box)
        val post = post0 + lift
        c.save()
        c.translate(f.x, f.y)
        c.scale(sc, sc)
        strokePaint.color = Color.argb(aInt, 42, 47, 58); strokePaint.strokeWidth = max(2f, 0.02f * s)
        c.drawLine(0f, 0f, 0f, -post, strokePaint)
        rectF.set(lx - tw / 2f, -post - bh, lx + tw / 2f, -post)
        fillPaint.color = withAlpha(if (lit) 0xFFF2C94C.toInt() else 0xFFFFFCF6.toInt(), aInt)
        c.drawRoundRect(rectF, bh * 0.3f, bh * 0.3f, fillPaint)
        strokePaint.strokeWidth = 1.5f
        c.drawRoundRect(rectF, bh * 0.3f, bh * 0.3f, strokePaint)
        textPaint.color = Color.argb(aInt, 42, 47, 58)
        val fm = textPaint.fontMetrics
        c.drawText(mk.t, lx, -post - bh / 2f - (fm.ascent + fm.descent) / 2f + 1f, textPaint)
        c.restore()
    }

    private fun fitOffset(x: Float, size: Float, lim: Float, m: Float): Float =
        if (size > lim - 2f * m) (lim - size) / 2f - x
        else max(m - x, min(0f, lim - m - x - size))

    private fun ease(k: Float): Float = k * k * (3f - 2f * k)
    private fun withAlpha(argb: Int, a: Int): Int = (a.coerceIn(0, 255) shl 24) or (argb and 0x00FFFFFF)

    private data class Tuple5(val a: Float, val b: Float, val c: Float, val d: Float, val e: Float)

    companion object {
        private const val BUB_W = 0.62f
        private const val BUB_H = 0.46f
        private const val WISH_COLOR = 0xFF9B6EE8.toInt()
        private val CASE_COLORS = mapOf(
            "n" to (0xFFFCF0D9.toInt() to 0xFFB8730A.toInt()),
            "a" to (0xFFDCF3EF.toInt() to 0xFF0B8579.toInt()),
            "d" to (0xFFEFE6FD.toInt() to 0xFF7C3AED.toInt()),
            "g" to (0xFFE6EBF1.toInt() to 0xFF4B5D73.toInt()),
        )
    }
}

/** Soft stage spotlight (`grammatik/buehne/licht.js`) using an offscreen layer so `DstOut` never punches through the window. */
@Composable
fun SpotlightLayer(
    controller: SceneController,
    modifier: Modifier = Modifier,
) {
    ComposeCanvas(
        modifier
            .fillMaxSize()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    ) {
        val _t = controller.frameTick
        val k = controller.spotK
        val radius = controller.spotR
        if (k < 0.01f || radius <= 1f) return@ComposeCanvas
        val d = density
        val px = controller.spotX * d; val py = controller.spotY * d; val pr = radius * d
        drawRect(ComposeColor(28, 20, 12, (0.30f * k * 255f).roundToInt().coerceIn(0, 255)))
        drawOval(
            brush = Brush.radialGradient(
                0.35f to ComposeColor.Black,
                1f to ComposeColor.Transparent,
                center = Offset(px, py),
                radius = pr * 1.15f,
            ),
            topLeft = Offset(px - pr, py - pr * 1.15f),
            size = Size(pr * 2f, pr * 2.3f),
            blendMode = BlendMode.DstOut,
        )
        drawRect(
            brush = Brush.radialGradient(
                0f to ComposeColor(255, 236, 190, (0.10f * k * 255f).roundToInt().coerceIn(0, 255)),
                1f to ComposeColor.Transparent,
                center = Offset(px, py),
                radius = pr * 0.9f,
            ),
            topLeft = Offset(px - pr, py - pr * 1.2f),
            size = Size(pr * 2f, pr * 2.4f),
        )
    }
}

/** Optional silent MP4 clip overlay inside a scene (`grammatik/buehne/filmclip.js`). */
@Composable
fun FilmClipLayer(
    clip: ClipSpec?,
    sceneTimeProvider: () -> Float,
    paused: Boolean,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var texView by remember { mutableStateOf<TextureView?>(null) }

    DisposableEffect(clip?.url) {
        if (clip == null) {
            player?.release(); player = null
            onDispose {}
        } else {
            val exo = ExoPlayer.Builder(ctx).build().apply {
                volume = 0f
                setPlaybackSpeed(clip.rate.coerceIn(0.25f, 4f))
                setMediaItem(MediaItem.fromUri(Uri.parse(clip.url)))
                prepare()
            }
            texView?.let(exo::setVideoTextureView)
            player = exo
            onDispose {
                exo.clearVideoSurface()
                exo.release()
                if (player === exo) player = null
            }
        }
    }

    LaunchedEffect(clip, paused, player) {
        val p = player ?: return@LaunchedEffect
        if (clip == null) return@LaunchedEffect
        while (true) {
            val wantMs = ((sceneTimeProvider() - clip.t0) * clip.rate * 1000f).toLong().coerceAtLeast(0L)
            if (paused) {
                if (p.isPlaying) p.pause()
            } else {
                val dur = p.duration
                if (dur > 0L && wantMs >= dur - 40L) {
                    if (p.isPlaying) p.pause()
                } else {
                    if (abs(wantMs - p.currentPosition) > 350L) p.seekTo(wantMs)
                    if (!p.isPlaying && p.playbackState == Player.STATE_READY) p.play()
                }
            }
            kotlinx.coroutines.delay(100)
        }
    }

    if (clip != null) {
        AndroidView(
            factory = { c -> TextureView(c).also { texView = it; player?.setVideoTextureView(it) } },
            update = { tv -> texView = tv; player?.setVideoTextureView(tv) },
            modifier = modifier.fillMaxSize(),
        )
    }
}
