package com.deutschklinik.app.feature.film

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.deutschklinik.app.AppGraph
import com.deutschklinik.app.net.AppJson
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.AppConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * Loads, caches, and draws baked Scene Format v1 assets (`assets/scene/bilder.json`, `tiere.json`, `sets/<name>.json`,
 * per-film `assets/film/<base>/art.json`, and inline `sceneData.things`), with automatic QuickJS fallback for any
 * unbaked website canvas drawings (`tiere.js`, `bilder.js`, `bewegung.js`).
 */
class BakedAssets(
    private val g: AppGraph,
    private val scope: CoroutineScope,
    private val onAssetReady: () -> Unit = {},
) {
    private val cacheDir = File(g.context.cacheDir, "scene-assets").apply { mkdirs() }
    private val manifestLock = Mutex()
    private val manifests = ConcurrentHashMap<String, JsonObject>()
    private val bitmaps = ConcurrentHashMap<String, Bitmap>()
    private val loadingImages = ConcurrentHashMap.newKeySet<String>()
    private val failedImages = ConcurrentHashMap.newKeySet<String>()
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val srcRect = Rect()
    private val dstRect = RectF()
    private val replay = CanvasReplay()

    // Cached QuickJS fallback ops for unbaked THINGS / BILDER / ICONS
    private val jsThingOps = ConcurrentHashMap<String, String>()
    private val jsBildOps = ConcurrentHashMap<String, String>()
    private val jsIconOps = ConcurrentHashMap<String, String>()
    private val jsPending = ConcurrentHashMap.newKeySet<String>()
    @Volatile var jsFallback: JsCanvasEngine? = null

    fun manifest(name: String): JsonObject? = manifests[name]

    /** Preloads shared manifests (`bilder`, `tiere`), per-film `art.json` (if `art`), inline `things`, and set manifests. */
    suspend fun prepare(base: String, art: Boolean, sets: List<String>, inlineThings: JsonObject = JsonObject(emptyMap())) {
        coroutineScope {
            val bJob = async { loadManifest("bilder") }
            val tJob = async { loadManifest("tiere") }
            val artJob = if (art) async { loadOwnArt(base) } else null
            val bMan = bJob.await()
            val tMan = tJob.await()
            val own = artJob?.await()

            if (own != null) {
                val dir = "../film/$base/"
                if (bMan != null) {
                    val merged = mergeSubMap(bMan, "pictures", own["pictures"] as? JsonObject, dir)
                    manifests["bilder"] = merged
                }
                if (tMan != null) {
                    val merged = mergeSubMap(tMan, "things", own["things"] as? JsonObject, dir)
                    manifests["tiere"] = merged
                }
                (own["sets"] as? JsonObject)?.forEach { (setName, el) ->
                    val m = el as? JsonObject ?: return@forEach
                    val items = m["items"] as? JsonObject ?: JsonObject(emptyMap())
                    val prefixedItems = JsonObject(items.mapValues { (_, itEl) ->
                        val itObj = itEl as? JsonObject ?: return@mapValues itEl
                        val f = itObj.str("file") ?: return@mapValues itObj
                        JsonObject(itObj.toMutableMap().apply { put("file", JsonPrimitive(dir + f)) })
                    })
                    manifests["sets/$setName"] = JsonObject(m.toMutableMap().apply { put("items", prefixedItems) })
                }
            }
            if (inlineThings.isNotEmpty()) {
                val curT = manifests["tiere"]
                if (curT != null) {
                    val prevThings = (curT["things"] as? JsonObject)?.toMutableMap() ?: LinkedHashMap()
                    for ((k, v) in inlineThings) prevThings[k] = v
                    manifests["tiere"] = JsonObject(curT.toMutableMap().apply { put("things", JsonObject(prevThings)) })
                }
            }

            sets.distinct().filter { it.isNotBlank() && it != "a1" && it != "a2studio" && it != "laundry" }
                .map { s -> async { loadSet(s) } }
                .awaitAll()
        }
    }

    suspend fun loadSet(name: String): JsonObject? {
        manifests["sets/$name"]?.let { m ->
            preloadSetImages(m)
            return m
        }
        val loaded = loadManifest("sets/$name") ?: return null
        preloadSetImages(loaded)
        return loaded
    }

    /** Preloads images referenced by a scene JSON (`preloadFilm` in `baked.js`). */
    fun preloadReferenced(rawDataJson: String, sets: List<String>) {
        scope.launch(Dispatchers.IO) {
            val names = Regex(""""([\w.-]+)"""").findAll(rawDataJson).map { it.groupValues[1] }.toHashSet()
            val bPics = (manifests["bilder"]?.get("pictures") as? JsonObject)
            val tThings = (manifests["tiere"]?.get("things") as? JsonObject)
            val toFetch = ArrayList<String>()
            bPics?.forEach { (n, el) ->
                if (n in names) (el as? JsonObject)?.str("file")?.let(toFetch::add)
            }
            tThings?.forEach { (n, el) ->
                if (n in names) {
                    val o = el as? JsonObject ?: return@forEach
                    o.str("file")?.let(toFetch::add)
                    (o["wheels"] as? JsonObject)?.str("file")?.let(toFetch::add)
                }
            }
            for (s in sets) {
                manifests["sets/$s"]?.let { m -> toFetch.addAll(setFiles(m)) }
            }
            toFetch.distinct().forEach { fetchBitmapAsync(it) }
        }
    }

    fun setFiles(m: JsonObject): List<String> =
        (m["items"] as? JsonObject)?.values?.mapNotNull { (it as? JsonObject)?.str("file") } ?: emptyList()

    private suspend fun preloadSetImages(m: JsonObject) = coroutineScope {
        setFiles(m).distinct().map { f -> async(Dispatchers.IO) { loadBitmapSync(f) } }.awaitAll()
    }

    /** Returns cached bitmap for a manifest relative path (`file`), or kicks off an async download and returns null. */
    fun bitmap(file: String): Bitmap? {
        bitmaps[file]?.let { return it }
        if (file !in failedImages) fetchBitmapAsync(file)
        return null
    }

    fun hasPicture(name: String): Boolean =
        (manifests["bilder"]?.get("pictures") as? JsonObject)?.containsKey(name) == true

    fun hasThing(kind: String): Boolean =
        (manifests["tiere"]?.get("things") as? JsonObject)?.containsKey(kind) == true

    fun thingHalfSizeMetres(kind: String, s: Float): Pair<Float, Float>? {
        val t = manifests["tiere"] ?: return null
        val ppm = t.flt("pxPerMetre") ?: return null
        val e = (t["things"] as? JsonObject)?.get(kind) as? JsonObject ?: return null
        val sz = e.fltList("size")
        if (sz.size < 2 || ppm <= 0f) return null
        return (sz[0] / ppm / 2f * s) to (sz[1] / ppm / 2f * s)
    }

    /* ---------- Frame helpers & drawing (`baked.js`) ---------- */

    fun loopFrame(e: JsonObject, t: Float): Int {
        val loop = e.flt("loop") ?: return 0
        val frames = e.intVal("frames") ?: 1
        if (loop <= 0f || frames <= 1) return 0
        val k = ((t % loop) + loop) % loop
        return min(frames - 1, floor((k / loop) * frames + 1e-6f).toInt().coerceAtLeast(0))
    }

    fun stateFrame(e: JsonObject, v: Float): Int {
        val vals = e.fltList("values")
        if (vals.isEmpty()) return 0
        var best = 0
        var bestDiff = abs(vals[0] - v)
        for (i in 1 until vals.size) {
            val d = abs(vals[i] - v)
            if (d < bestDiff) { best = i; bestDiff = d }
        }
        return best
    }

    fun drawCell(c: Canvas, bmp: Bitmap, fw: Int, fh: Int, cols: Int, index: Int, dx: Float, dy: Float, dw: Float, dh: Float, alpha: Float = 1f) {
        val col = if (cols > 0) index % cols else 0
        val row = if (cols > 0) index / cols else 0
        srcRect.set(col * fw, row * fh, (col + 1) * fw, (row + 1) * fh)
        dstRect.set(dx, dy, dx + dw, dy + dh)
        bitmapPaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        c.drawBitmap(bmp, srcRect, dstRect, bitmapPaint)
    }

    fun drawPicture(c: Canvas, name: String, t: Float, x: Float, y: Float, w: Float, h: Float, alpha: Float = 1f): Boolean {
        val b = manifests["bilder"]
        val e = (b?.get("pictures") as? JsonObject)?.get(name) as? JsonObject
        if (b != null && e != null) {
            val file = e.str("file")
            val bmp = file?.let { bitmap(it) }
            if (bmp != null) {
                val frame = b.intList("frame")
                val fw = frame.getOrElse(0) { bmp.width }
                val fh = frame.getOrElse(1) { bmp.height }
                val frames = e.intVal("frames") ?: 1
                val cols = e.intVal("cols") ?: frames
                drawCell(c, bmp, fw, fh, cols, loopFrame(e, t), x, y, w, h, alpha)
                return true
            }
        }
        // Fallback: unbaked JS picture (`bilder.js`)
        val ops = jsBildOps[name]
        if (ops != null) {
            if (ops.isEmpty()) return false
            c.save()
            c.translate(x, y)
            c.scale(w / 320f, h / 200f)
            replay.replay(c, ops)
            c.restore()
            return true
        }
        requestJsBild(name, t)
        return false
    }

    fun drawIcon(c: Canvas, name: String, x: Float, y: Float, w: Float, h: Float, alpha: Float = 1f): Boolean {
        val icons = manifests["bilder"]?.get("icons") as? JsonObject
        val file = (icons?.get("files") as? JsonObject)?.str(name)
        if (file != null) {
            val bmp = bitmap(file)
            if (bmp != null) {
                dstRect.set(x, y, x + w, y + h)
                bitmapPaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
                c.drawBitmap(bmp, null, dstRect, bitmapPaint)
                return true
            }
        }
        val ops = jsIconOps[name]
        if (ops != null) {
            if (ops.isEmpty()) return false
            c.save()
            c.translate(x, y)
            c.scale(w / 56f, h / 56f)
            replay.replay(c, ops)
            c.restore()
            return true
        }
        requestJsIcon(name)
        return false
    }

    fun drawThing(c: Canvas, kind: String, x: Float, y: Float, s: Float, rot: Float = 0f, k: Float = 1f, t: Float = 0f, alpha: Float = 1f): Boolean {
        val tm = manifests["tiere"]
        val e = (tm?.get("things") as? JsonObject)?.get(kind) as? JsonObject
        if (tm != null && e != null) {
            val file = e.str("file")
            val bmp = file?.let { bitmap(it) }
            if (bmp != null) {
                val ppm = tm.flt("pxPerMetre") ?: 200f
                val sc = (s / ppm) * k
                val centre = e.fltList("centre")
                val size = e.fltList("size")
                if (centre.size >= 2 && size.size >= 2) {
                    c.save()
                    c.translate(x, y)
                    if (rot != 0f) c.rotate((rot * 180.0 / PI).toFloat())
                    val dx = -centre[0] * sc
                    val dy = -centre[1] * sc
                    val dw = size[0] * sc
                    val dh = size[1] * sc
                    if (e.flt("loop") != null) {
                        val frame = e.intList("frame")
                        val fw = frame.getOrElse(0) { size[0].toInt() }
                        val fh = frame.getOrElse(1) { size[1].toInt() }
                        val frames = e.intVal("frames") ?: 1
                        val cols = e.intVal("cols") ?: frames
                        drawCell(c, bmp, fw, fh, cols, loopFrame(e, t), dx, dy, dw, dh, alpha)
                    } else {
                        dstRect.set(dx, dy, dx + dw, dy + dh)
                        bitmapPaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
                        c.drawBitmap(bmp, null, dstRect, bitmapPaint)
                    }
                    c.restore()
                    return true
                }
            }
        }
        // Fallback: unbaked JS thing (`tiere.js`)
        val ops = jsThingOps[kind]
        if (ops != null) {
            if (ops.isEmpty()) return false
            c.save()
            c.translate(x, y)
            if (rot != 0f) c.rotate((rot * 180.0 / PI).toFloat())
            val sc = (s / 100f) * k
            c.scale(sc, sc)
            replay.replay(c, ops)
            c.restore()
            return true
        }
        requestJsThing(kind)
        return false
    }

    fun drawAnimal(
        c: Canvas,
        kind: String,
        state: String,
        running: Boolean,
        t: Float,
        hop: Float,
        left: Boolean,
        raise: Float,
        spin: Float,
        fx: Float,
        fy: Float,
        s: Float,
        alpha: Float = 1f,
    ): Boolean {
        val tm = manifests["tiere"] ?: return false
        val kObj = (tm["kinds"] as? JsonObject)?.get(kind) as? JsonObject ?: return false
        val states = kObj["states"] as? JsonObject ?: return false
        var st = (states[state] ?: states["idle"]) as? JsonObject ?: return false
        st.str("same")?.let { same ->
            val target = if (running) st.str("running") ?: same else same
            st = (states[target] as? JsonObject) ?: st
        }
        val bmp = st.str("file")?.let { bitmap(it) } ?: return false
        val ppm = tm.flt("pxPerMetre") ?: 200f
        val sc = s / ppm
        if (raise <= 0.001f) {
            (kObj["shadow"] as? JsonObject)?.let { sh ->
                shadowPaint.color = replay.parseColor(sh.str("color") ?: "rgba(0,0,0,0.2)")
                shadowPaint.alpha = ((shadowPaint.alpha * alpha).toInt()).coerceIn(0, 255)
                val rx = (sh.flt("rx") ?: 0.2f) * s
                val ry = (sh.flt("ry") ?: 0.06f) * s
                dstRect.set(fx - rx, fy - ry, fx + rx, fy + ry)
                c.drawOval(dstRect, shadowPaint)
            }
        }
        val hopLift = (kObj["hop"] as? JsonObject)?.flt("lift") ?: 0.2f
        val lift = sin(PI * hop).toFloat() * hopLift * s + raise * s
        val frames = st.intVal("frames") ?: 1
        val cols = st.intVal("cols") ?: frames
        val idx = if (st.str("advance") == "distance") {
            val norm = (((spin / (2.0 * PI)) % 1.0) + 1.0) % 1.0
            floor(norm * frames + 1e-6).toInt() % frames
        } else loopFrame(st, t)
        val frame = kObj.intList("frame")
        val foot = kObj.fltList("foot")
        if (frame.size < 2 || foot.size < 2) return false
        c.save()
        c.translate(fx, fy - lift)
        if (left) c.scale(-1f, 1f)
        drawCell(c, bmp, frame[0], frame[1], cols, idx, -foot[0] * sc, -foot[1] * sc, frame[0] * sc, frame[1] * sc, alpha)
        c.restore()
        return true
    }

    fun drawBirds(c: Canvas, dt: Float, x0: Float, y: Float, xOf: (Float) -> Float, gy1: Float, z: Float): Boolean {
        val tm = manifests["tiere"] ?: return false
        val bd = tm["birds"] as? JsonObject ?: return false
        val bmp = bd.str("file")?.let { bitmap(it) } ?: return false
        val flock = bd["flock"] as? JsonObject ?: return false
        val ppm = tm.flt("pxPerMetre") ?: 200f
        val sc = z / ppm
        val count = flock.intVal("count") ?: 0
        val start = flock.flt("start") ?: 0f
        val speed = flock.flt("speed") ?: 1f
        val gap = flock.flt("gap") ?: 0.3f
        val jitter = flock.fltList("jitter")
        val rows = flock.fltList("rows")
        val bob = flock.fltList("bob")
        val phase = flock.flt("phase") ?: 0f
        val flapRate = flock.flt("flapRate") ?: 1f
        val anchor = bd.fltList("anchor")
        val frame = bd.intList("frame")
        val frames = bd.intVal("frames") ?: 1
        val cols = bd.intVal("cols") ?: frames
        if (anchor.size < 2 || frame.size < 2) return false
        for (i in 0 until count) {
            val wx = x0 + start + dt * speed + i * gap + sin(i * jitter.getOrElse(0) { 0f }).toFloat() * jitter.getOrElse(1) { 0f }
            val wy = y + sin(i * rows.getOrElse(0) { 0f }).toFloat() * rows.getOrElse(1) { 0f } +
                sin(dt * bob.getOrElse(0) { 0f } + i).toFloat() * bob.getOrElse(1) { 0f }
            val fr = loopFrame(bd, dt + (i * phase) / flapRate)
            drawCell(c, bmp, frame[0], frame[1], cols, fr, xOf(wx) - anchor[0] * sc, gy1 - wy * z - anchor[1] * sc, frame[0] * sc, frame[1] * sc)
        }
        return true
    }

    fun drawPack(c: Canvas, fill: Float, shake: Float, fx: Float, fy: Float, s: Float, t: Float): Boolean {
        val tm = manifests["tiere"] ?: return false
        val p = tm["pack"] as? JsonObject ?: return false
        val bmp = p.str("file")?.let { bitmap(it) } ?: return false
        val ppm = tm.flt("pxPerMetre") ?: 200f
        val sc = s / ppm
        val sh = p["shake"] as? JsonObject
        val rot = (sh?.flt("amp") ?: 0f) * shake * sin((sh?.flt("w") ?: 12f) * t).toFloat()
        val frame = p.intList("frame")
        val foot = p.fltList("foot")
        val frames = p.intVal("frames") ?: 1
        val cols = p.intVal("cols") ?: frames
        if (frame.size < 2 || foot.size < 2) return false
        c.save()
        c.translate(fx, fy)
        if (rot != 0f) c.rotate((rot * 180.0 / PI).toFloat())
        drawCell(c, bmp, frame[0], frame[1], cols, stateFrame(p, fill), -foot[0] * sc, -foot[1] * sc, frame[0] * sc, frame[1] * sc)
        c.restore()
        return true
    }

    fun release() {
        replay.release()
        bitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        bitmaps.clear()
    }

    /* ---------- Network + disk cache ---------- */

    private suspend fun loadManifest(name: String): JsonObject? = manifestLock.withLock {
        manifests[name]?.let { return it }
        val url = "${AppConfig.SITE}/assets/scene/$name.json"
        val file = File(cacheDir, "m_${hashKey(name)}.json")
        val text = attempt {
            val s = g.http.getText(url)
            withContext(Dispatchers.IO) { file.writeText(s) }
            s
        }.getOrNull() ?: withContext(Dispatchers.IO) { if (file.exists()) file.readText() else null } ?: return null
        val obj = runCatching { AppJson.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        manifests[name] = obj
        obj
    }

    private suspend fun loadOwnArt(base: String): JsonObject? {
        val url = "${AppConfig.SITE}/assets/film/$base/art.json"
        val file = File(cacheDir, "art_${hashKey(base)}.json")
        val text = attempt {
            val s = g.http.getText(url)
            withContext(Dispatchers.IO) { file.writeText(s) }
            s
        }.getOrNull() ?: withContext(Dispatchers.IO) { if (file.exists()) file.readText() else null } ?: return null
        return runCatching { AppJson.parseToJsonElement(text) as? JsonObject }.getOrNull()
    }

    private fun resolveAssetUrl(relPath: String): String {
        if (relPath.startsWith("http://") || relPath.startsWith("https://")) return relPath
        val base = URI("${AppConfig.SITE}/assets/scene/")
        return base.resolve(relPath).toString()
    }

    private fun fetchBitmapAsync(file: String) {
        if (!loadingImages.add(file)) return
        scope.launch(Dispatchers.IO) {
            try {
                val bmp = loadBitmapSync(file)
                if (bmp != null) withContext(Dispatchers.Main) { onAssetReady() }
                else failedImages.add(file)
            } finally {
                loadingImages.remove(file)
            }
        }
    }

    private suspend fun loadBitmapSync(file: String): Bitmap? {
        bitmaps[file]?.let { return it }
        val disk = File(cacheDir, "img_${hashKey(file)}.bin")
        val bytes = withContext(Dispatchers.IO) {
            if (disk.exists() && disk.length() > 0L) disk.readBytes() else null
        } ?: attempt {
            val data = g.http.get(resolveAssetUrl(file)).body
            withContext(Dispatchers.IO) {
                val tmp = File(cacheDir, "img_${hashKey(file)}.part")
                tmp.writeBytes(data)
                if (!tmp.renameTo(disk)) { tmp.copyTo(disk, overwrite = true); tmp.delete() }
            }
            data
        }.getOrNull() ?: return null
        val decoded = withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } ?: return null
        bitmaps.putIfAbsent(file, decoded)
        return bitmaps[file]
    }

    private fun requestJsThing(kind: String) {
        val eng = jsFallback ?: return
        if (!jsPending.add("t:$kind")) return
        scope.launch(Dispatchers.Default) {
            val ops = runCatching { eng.drawThing(kind, 100f) }.getOrDefault("")
            jsThingOps[kind] = ops
            if (ops.isNotEmpty()) withContext(Dispatchers.Main) { onAssetReady() }
        }
    }

    private fun requestJsBild(name: String, t: Float) {
        val eng = jsFallback ?: return
        if (!jsPending.add("b:$name")) return
        scope.launch(Dispatchers.Default) {
            val ops = runCatching { eng.drawBild(name, t) }.getOrDefault("")
            jsBildOps[name] = ops
            if (ops.isNotEmpty()) withContext(Dispatchers.Main) { onAssetReady() }
        }
    }

    private fun requestJsIcon(name: String) {
        val eng = jsFallback ?: return
        if (!jsPending.add("i:$name")) return
        scope.launch(Dispatchers.Default) {
            val ops = runCatching { eng.drawIcon(name) }.getOrDefault("")
            jsIconOps[name] = ops
            if (ops.isNotEmpty()) withContext(Dispatchers.Main) { onAssetReady() }
        }
    }

    private fun mergeSubMap(baseObj: JsonObject, key: String, extra: JsonObject?, dir: String): JsonObject {
        if (extra == null || extra.isEmpty()) return baseObj
        val merged = ((baseObj[key] as? JsonObject)?.toMutableMap() ?: LinkedHashMap())
        for ((k, el) in extra) {
            val o = el as? JsonObject ?: continue
            val m = o.toMutableMap()
            o.str("file")?.let { m["file"] = JsonPrimitive(dir + it) }
            (o["wheels"] as? JsonObject)?.let { w ->
                val wm = w.toMutableMap()
                w.str("file")?.let { wm["file"] = JsonPrimitive(dir + it) }
                m["wheels"] = JsonObject(wm)
            }
            merged[k] = JsonObject(m)
        }
        return JsonObject(baseObj.toMutableMap().apply { put(key, JsonObject(merged)) })
    }

    private fun hashKey(s: String): String {
        val md = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
        return md.take(12).joinToString("") { "%02x".format(it) }
    }
}

internal fun JsonObject.fltList(key: String): List<Float> =
    (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull?.toFloat() } ?: emptyList()

internal fun JsonObject.intList(key: String): List<Int> =
    (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.let { p -> p.intOrNull ?: p.doubleOrNull?.toInt() } } ?: emptyList()
