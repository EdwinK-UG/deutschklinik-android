package com.deutschklinik.app.feature.film

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.deutschklinik.app.AppGraph
import com.deutschklinik.app.state.AppConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

enum class StageMode { Idle, Watch, Practice }

data class CaptionState(
    val who: String,
    val speakerName: String,
    val speakerColor: androidx.compose.ui.graphics.Color,
    val parts: List<String>,
    val ends: List<Float>,
    val partIndex: Int,
    val gloss: String?,
    val lineId: String?,
)

data class PracticePromptState(
    val item: PracticeItem? = null,
    val index: Int = 0,
    val total: Int = 0,
    val lead: String = "",
    val promptText: String = "",
    val verdictKind: String = "", // "" | "ok" | "no"
    val verdictText: String = "",
    val busy: Boolean = false,
    val finished: Boolean = false,
    val score: Int = 0,
    val asked: Int = 0,
    // Choice state
    val eliminatedOptions: Set<Int> = emptySet(),
    val filledPick: String? = null,
    // Order / regie state
    val tileMode: Boolean = false,
    val tileOrder: List<Int> = emptyList(),
    val slots: List<Int?> = emptyList(),
    val fixedSlots: Map<Int, Int> = emptyMap(),
    val selectedSlot: Int? = null,
    val settledTokens: List<StripToken> = emptyList(),
    val stripClamp: Boolean = false,
    val stripSlip: Boolean = false,
    val stripBadIdx: Int = -1,
    // Type state
    val typedText: String = "",
)

/**
 * Complete Scene Format v1 runtime (`szene.js` + `stage.js` + `regie.js` + `practice.js`).
 * Drives sets, QuickJS A1/A2 canvas stages, cast, dual voice-gated audio, props, spotlight,
 * chalkboard, bubbles, detail visualCues, and post-film practice from scene data alone.
 */
class SceneController(
    val g: AppGraph,
    val desc: FilmDescriptor,
    initialLang: String,
    private val testSceneData: SceneData? = null,
    private val testCastFetcher: (suspend (String) -> ByteArray)? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var lang by mutableStateOf(initialLang)
    var loading by mutableStateOf(true)
    var loadError by mutableStateOf<String?>(null)
    var startVisible by mutableStateOf(true)
    var startReady by mutableStateOf(false)
    var startTitle by mutableStateOf(desc.title)
    var startText by mutableStateOf(desc.story)

    var mode by mutableStateOf(StageMode.Idle)
    var paused by mutableStateOf(false); private set
    var muted by mutableStateOf(false)
    var ccEnabled by mutableStateOf(g.prefs.getString("buehne_cc", "on") != "off")
    var fullscreen by mutableStateOf(false)

    var sceneData by mutableStateOf<SceneData?>(null)
    var currentAct by mutableIntStateOf(-1)
    var actNames = mutableStateListOf<String>()

    // Stage geometry in CSS dp (1 stage unit = 1 dp)
    var stageW by mutableFloatStateOf(360f)
    var stageH by mutableFloatStateOf(270f)
    var dpr by mutableFloatStateOf(2f)
    var z0Px by mutableFloatStateOf(90f)

    // Camera state
    var camX by mutableFloatStateOf(0f)
    var camK by mutableFloatStateOf(1f)
    var camTy by mutableFloatStateOf(0f)
    var tilt by mutableFloatStateOf(0f)
    var baseCamX: Float = 0f
    var baseCamK: Float = 1f
    var baseCamTy: Float = 0f

    // Scene clock (plain field read inside Canvas draw phase to avoid 60 Hz recompositions) & draw invalidation tick
    var sceneTime: Float = 0f
    var frameTick by mutableIntStateOf(0)
    private var gen = 0
    private var cutAt = -9f
    private var runJob: Job? = null
    private var tickerJob: Job? = null

    // Active set & mutable set state map (`set.V`)
    var activeSet by mutableStateOf(desc.set)
    val setState = mutableStateMapOf<String, Any?>()

    // Actors
    val actors = LinkedHashMap<String, ActorState>()
    val actorList = mutableStateListOf<ActorState>()
    var jsLayouts by mutableStateOf<Map<String, JsActorLayout>>(emptyMap())

    // Overlays
    var caption by mutableStateOf<CaptionState?>(null)
    var bubble by mutableStateOf(BubbleState())
    var board by mutableStateOf<BoardActiveState?>(null)
    var detailOps by mutableStateOf("")
    var merkCard by mutableStateOf<Pair<String, String>?>(null)
    var vowelWheel by mutableStateOf<WheelOverlayState?>(null)
    var articleLamps by mutableStateOf<List<LampItemState>>(emptyList())
    var activeClip by mutableStateOf<ClipSpec?>(null)
    var practiceUi by mutableStateOf(PracticePromptState())

    // Spotlight state (`licht.js`) — plain fields drawn via `frameTick` to avoid 60 Hz recompositions
    var spotK: Float = 0f
    var spotX: Float = 0f
    var spotY: Float = 0f
    var spotR: Float = 0f
    private var spotWho: List<String> = emptyList()
    private var spotHasPos = false

    // Roomy tilt overlap tracking (`S.over`)
    var overBubble: Triple<Float, Float, Float>? = null
    var overBoard: Triple<Float, Float, Float>? = null

    // Active line tracking for `progress()`
    private data class ActiveLine(
        val id: String,
        val who: String,
        val plainText: String,
        val t0: Float,
        val readingDur: Float,
        val voiced: Boolean,
    )
    private var activeLine: ActiveLine? = null

    // Clock waits & tweens
    private class WaitItem(val at: Float?, val cond: (() -> Boolean)?, val gen: Int, val deferred: CompletableDeferred<Unit>)
    private class TweenItem(val get: () -> Float, val set: (Float) -> Unit, val a: Float, val b: Float, val t0: Float, val dur: Float, val linear: Boolean, val deferred: CompletableDeferred<Unit>)
    private val waits = ArrayList<WaitItem>()
    private val tweens = ArrayList<TweenItem>()

    // Subsystems
    val assets = BakedAssets(g, scope) { frameTick++ }
    val setRenderer = SetRenderer(assets)
    val propsFx = PropsFxEngine(assets, setRenderer, desc.roomy)
    val castLoader = CastLoader(g, scope, desc.base, desc.clothes.toSet(), desc.sprites.toSet(), testCastFetcher)
    val audio = SceneAudio(
        g = g,
        scope = scope,
        base = desc.base,
        onRequestPause = { p -> updatePaused(p) },
        isPaused = { paused },
        isMuted = { muted },
        onMute = { toggleMute() },
    )

    // QuickJS engine for A1/A2 canvas stages, `detailbilder.js`, and unbaked JS props/pictures
    var jsEngine: JsCanvasEngine? = null; private set
    var jsFrame by mutableStateOf<RecordedFrame?>(null); private set
    private var jsStageReady = false
    private var jsStepBusy = false
    private var lastDetailKey = ""
    private var detailBusy = false

    // Practice user input continuations
    private var pendingChoice: CompletableDeferred<Int>? = null
    private var pendingOrder: CompletableDeferred<List<Int>>? = null
    private var pendingType: CompletableDeferred<String>? = null

    // Callback so OpeningVideoCard pauses when this film starts playing, and chapter page focuses hero film
    var onWillPlay: (() -> Unit)? = null
    var onFocusHero: (() -> Unit)? = null

    init {
        for (key in desc.cast) {
            val info = SceneCastTable.CAST[key] ?: continue
            val a = ActorState(key, info, isSprite = key in desc.sprites)
            actors[key] = a
            actorList.add(a)
        }
        load()
    }

    /** Loads cues, baked manifests, optional QuickJS drawing scripts, and cast. */
    fun load() {
        abortAll()
        loading = true
        loadError = null
        startReady = false
        startVisible = true
        val targetLang = lang
        scope.launch {
            try {
                // Preload cast immediately in parallel with cues
                castLoader.preload(desc.cast)

                val data = testSceneData ?: run {
                    val tag = sceneTagFor(desc, targetLang)
                    val cues = g.films.fetchFilmAudio(desc.chapter, desc.edition)
                        ?: g.films.fetchFilmAudio(desc.chapter, desc.edition, force = true)
                    if (cues == null) null else parseSceneCues(tag, cues)
                }
                if (data == null) {
                    loading = false
                    loadError = if (!g.account.signedIn && !g.site.openAccess) SceneUi.t(targetLang, "signin")
                    else SceneUi.t(targetLang, "none")
                    return@launch
                }
                sceneData = data
                actNames.clear()
                actNames.addAll(data.acts.map { it.name })
                startTitle = data.startTitle ?: data.title ?: desc.title
                startText = data.startText ?: desc.story
                audio.registerSounds(data.sounds)

                // Register animals
                propsFx.animals.clear()
                for ((k, kind) in data.animals) {
                    propsFx.animals[k] = AnimalState(k, kind)
                }

                // Load baked manifests + images (dorf needed for hybrid A1/A2 village too)
                val allSets = buildList {
                    if (desc.kind == FilmKind.A1 || desc.kind == FilmKind.A2) add("dorf")
                    else add(desc.set)
                    addAll(desc.sets)
                    data.filmSet?.let(::add)
                    data.acts.mapNotNull { it.set }.forEach(::add)
                }.distinct()
                assets.prepare(desc.base, desc.art, allSets, data.things)
                assets.preloadReferenced(data.rawDataJson, allSets)

                // Initialize QuickJS engine if A1, A2, or `details == true` (or unbaked JS fallback)
                val needA1 = desc.kind == FilmKind.A1
                val needA2 = desc.kind == FilmKind.A2
                val needDetails = desc.details || data.visualCues.isNotEmpty()
                if (needA1 || needA2 || needDetails) {
                    initJsEngine(needA1, needA2, needDetails, data)
                }

                // Apply initial set & filmStart pose
                clearAll()
                useSet(data.filmSet)
                if (data.camStart != null) {
                    camX = data.camStart
                    baseCamX = data.camStart
                }
                runStepList(data.filmStart)
                if (data.camStart != null) {
                    camX = data.camStart
                    baseCamX = data.camStart
                }

                // Wait for first character before enabling Watch / Play along (`stage.js:689`)
                val firstKey = desc.cast.firstOrNull()
                if (firstKey != null) {
                    castLoader.need(listOf(firstKey)) {}
                }
                stepJsOnce(0f)
                loading = false
                startReady = true
                frameTick++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Film", "Failed loading film ch=${desc.chapter}", e)
                loading = false
                loadError = SceneUi.t(targetLang, "none")
            }
        }
    }

    private suspend fun initJsEngine(needA1: Boolean, needA2: Boolean, needDetails: Boolean, data: SceneData) {
        val eng = JsCanvasEngine { path -> g.context.assets.open(path).bufferedReader().use { it.readText() } }
        val a1Js = if (needA1 || needA2) g.films.fetchSiteScript("grammatik/a1/drawing.js") else null
        val opaHandsJs = if (needA2) g.films.fetchSiteScript("grammatik/a2/opa-hands.js") else null
        val a2Js = if (needA2) g.films.fetchSiteScript("grammatik/a2/drawing.js") else null
        val detailJs = if (needDetails) g.films.fetchSiteScript("grammatik/buehne/detailbilder.js") else null
        eng.start(
            a1DrawingJs = a1Js,
            a2OpaHandsJs = opaHandsJs,
            a2DrawingJs = a2Js,
            detailBilderJs = detailJs,
            useBakedVillage = needA1 || needA2,
            reducedMotion = false,
        )
        val w = stageW.roundToInt().coerceAtLeast(320)
        val h = stageH.roundToInt().coerceAtLeast(200)
        if (needA1 && desc.rawFilmJson != null) {
            eng.initA1Stage(desc.rawFilmJson, data.rawDataJson, w, h, dpr)
            jsStageReady = true
        } else if (needA2 && desc.rawFilmJson != null) {
            eng.initA2Stage(desc.rawFilmJson, data.rawDataJson, w, h, dpr)
            jsStageReady = true
        }
        jsEngine?.close()
        jsEngine = eng
        assets.jsFallback = eng
    }

    fun updateStageSize(wCss: Float, hCss: Float, density: Float) {
        val nw = wCss.coerceAtLeast(1f)
        val nh = hCss.coerceAtLeast(1f)
        val ndpr = density.coerceIn(1f, 2f)
        val changed = abs(nw - stageW) > 1f || abs(nh - stageH) > 1f || abs(ndpr - dpr) > 0.05f
        stageW = nw; stageH = nh; dpr = ndpr
        val z0 = (desc.z0 ?: 2.75).toFloat()
        z0Px = min((nh * 0.8f) / z0, nw / desc.minW.toFloat()).coerceAtLeast(10f)
        if (changed && jsStageReady) {
            scope.launch {
                runCatching { jsEngine?.resizeStage(nw.roundToInt(), nh.roundToInt(), ndpr) }
                stepJsOnce(0f)
            }
        }
    }

    fun effectiveCamX(): Float {
        val edge = desc.edge?.toFloat() ?: 0f
        if (edge <= 0f) return camX
        val half = stageW / (2f * z0Px * camK)
        val lim = max(0f, edge - half)
        return camX.coerceIn(-lim, lim)
    }

    fun effectiveCamZ(): Float = z0Px * camK
    fun effectiveTy(): Float = camTy + tilt
    fun groundY(): Float = stageH * 0.8f + effectiveTy() * effectiveCamZ()

    fun bodyRect(a: ActorState): StageRect {
        jsLayouts[a.key]?.body?.takeIf { it.size >= 4 }?.let { b ->
            return StageRect(b[0], b[1], b[2], b[3], a.key)
        }
        val f = setRenderer.foot(activeSet, a.x, a.d, effectiveCamX(), effectiveCamZ(), groundY(), stageW, setState)
        val scale = effectiveCamZ() * f.k
        val h = a.info.m * scale * 0.86f
        val hs = if (desc.roomy && a.sit) h * 0.78f else h
        return StageRect(f.x - h * 0.2f, f.y - hs - a.y * scale, h * 0.4f, hs, a.key)
    }

    fun occupiedRects(): List<StageRect> {
        val out = ArrayList<StageRect>()
        for (a in actorList) {
            if (a.show && (jsLayouts[a.key]?.visible ?: true)) out.add(bodyRect(a))
        }
        out.addAll(propsFx.occupied(actors, activeSet, setState, effectiveCamX(), effectiveCamZ(), groundY(), stageW, sceneTime))
        return out
    }

    fun minVisibleActorTopY(): Float {
        var minY = stageH * 0.6f
        for (a in actorList) {
            if (a.show && (jsLayouts[a.key]?.visible ?: true)) {
                minY = min(minY, bodyRect(a).y)
            }
        }
        return minY
    }

    /* ---------- Frame tick (`stage.js:frame`) ---------- */

    /** Starts or stops the 60 Hz frame ticker on demand so idle/paused stages do zero work. */
    fun setTickerActive(active: Boolean) {
        if (active) {
            if (tickerJob?.isActive == true) return
            tickerJob = scope.launch {
                var lastNanos = System.nanoTime()
                while (true) {
                    delay(16)
                    val now = System.nanoTime()
                    val dt = ((now - lastNanos) / 1_000_000_000.0).toFloat()
                    lastNanos = now
                    if (!startVisible && !paused && mode != StageMode.Idle) {
                        onFrame(dt)
                    } else if (tweens.isNotEmpty() || waits.isNotEmpty()) {
                        onFrame(dt)
                    }
                }
            }
        } else {
            tickerJob?.cancel()
            tickerJob = null
        }
    }

    fun onFrame(dtRaw: Float) {
        val dt = dtRaw.coerceIn(0f, 0.25f)
        if (!paused) {
            sceneTime += dt
            stepTweens()
            stepActors(dt)
            stepWaits()
        }
        if (desc.roomy) stepTilt(if (paused) 0f else dt)
        stepCaptionPart()
        stepBoardProgress()
        stepSpotlight(if (paused) 0f else dt)
        propsFx.step(
            t = sceneTime,
            dt = if (paused) 0f else dt,
            actors = actors,
            setName = activeSet,
            setState = setState,
            camX = effectiveCamX(),
            camZ = effectiveCamZ(),
            baseX = baseCamX,
            baseK = baseCamK,
            gy = groundY(),
            wCss = stageW,
            hCss = stageH,
        )
        audio.stepAmb(if (paused) 0f else dt, active = mode != StageMode.Idle, isSpeaking = activeLine != null)
        if (jsStageReady) stepJsOnce(if (paused) 0f else dt)
        if (desc.details || sceneData?.visualCues?.isNotEmpty() == true) stepDetailCard()
        frameTick++
    }

    private fun stepTweens() {
        val finished = ArrayList<CompletableDeferred<Unit>>(2)
        val it = tweens.iterator()
        while (it.hasNext()) {
            val tw = it.next()
            val k = ((sceneTime - tw.t0) / tw.dur).coerceIn(0f, 1f)
            val e = if (tw.linear) k else k * k * (3f - 2f * k)
            tw.set(tw.a + (tw.b - tw.a) * e)
            if (k >= 1f) {
                it.remove()
                finished.add(tw.deferred)
            }
        }
        for (d in finished) d.complete(Unit)
    }

    private fun stepActors(dt: Float) {
        for (a in actorList) {
            val tx = a.tx ?: continue
            val dir = if (tx >= a.x) 1f else -1f
            val mv = a.speed * dt
            if (abs(tx - a.x) <= mv) {
                a.x = tx; a.tx = null; a.walking = false; a.running = false
            } else {
                a.x += dir * mv
            }
        }
        val lHop = (setState["lambHop"] as? Number)?.toFloat() ?: 0f
        if (lHop > 0f) setState["lambHop"] = max(0f, lHop - dt * 2.2f)
    }

    private fun stepWaits() {
        val snapshot = waits.toList()
        for (w in snapshot) {
            if (w.gen != gen) {
                waits.remove(w)
                w.deferred.completeExceptionally(SceneAbort())
            } else if ((w.at != null && sceneTime >= w.at) || (w.cond != null && w.cond.invoke())) {
                waits.remove(w)
                w.deferred.complete(Unit)
            }
        }
    }

    private fun stepTilt(dt: Float) {
        val z = effectiveCamZ()
        val (low, high) = propsFx.roomyBounds(actors, activeSet, setState, effectiveCamX(), z, groundY(), stageW, sceneTime)
        val faces = buildList {
            for (a in actorList) if (a.show) add(bodyRect(a))
            for ((hx, hw, htop) in high) {
                val fx = setRenderer.foot(activeSet, hx, 0f, effectiveCamX(), z, groundY(), stageW, setState).x
                add(StageRect(fx - hw / 2f * z, groundY() - htop * z, hw * z, 1f))
            }
        }
        var want = 0f
        for (ov in listOfNotNull(overBubble, overBoard)) {
            val (ox, ow, ob) = ov
            for (f in faces) {
                if (f.x < ox + ow && f.x + f.w > ox) {
                    want = max(want, (ob + 7f - f.y) / z + tilt)
                }
            }
        }
        val most = max(0f, min(min(0.6f, (0.2f * stageH - 8f) / z), min(if (low == null) 9f else 0.2f * stageH / z + low - 0.02f, 3.88f - 0.8f * stageH / z - camTy)))
        want = want.coerceIn(0f, most)
        if (!paused && dt > 0f) {
            val delta = ((want - tilt) * min(1f, dt * 4f)).coerceIn(-dt * 0.9f, dt * 0.9f)
            tilt += delta
        }
    }

    private fun stepSpotlight(dt: Float) {
        val on = spotWho.mapNotNull { actors[it] }.filter { a ->
            if (!a.show) return@filter false
            if (!desc.roomy) return@filter true
            val r = bodyRect(a)
            r.x + r.w > 0f && r.x < stageW
        }
        val targetK = if (on.isNotEmpty()) 1f else 0f
        spotK += (targetK - spotK) * min(1f, dt * 3f)
        if (spotK < 0.01f) { spotHasPos = false; return }
        if (on.isNotEmpty()) {
            val rs = on.map(::bodyRect)
            val x0 = rs.minOf { it.x }; val x1 = rs.maxOf { it.x + it.w }; val tall = rs.maxOf { it.h }
            val tx = (x0 + x1) / 2f
            val ty = rs.minOf { it.y } + tall * 0.42f
            val tr = max(tall * 0.78f, (x1 - x0) / 2f + tall * 0.35f)
            if (!spotHasPos) {
                spotX = tx; spotY = ty; spotR = tr; spotHasPos = true
            } else {
                val e = min(1f, dt * 4f)
                spotX += (tx - spotX) * e; spotY += (ty - spotY) * e; spotR += (tr - spotR) * e
            }
        }
    }

    private fun stepJsOnce(dt: Float) {
        val eng = jsEngine ?: return
        if (!jsStageReady || jsStepBusy) return
        jsStepBusy = true
        val stateJson = buildStateJson()
        val actorsJson = buildActorsJson()
        val cx = effectiveCamX(); val cz = effectiveCamZ(); val ty = effectiveTy(); val t = sceneTime
        scope.launch {
            try {
                val frame = eng.stepStage(cx, cz, ty, t, dt, stateJson, actorsJson)
                jsFrame = frame
                if (frame.layouts.isNotEmpty()) jsLayouts = frame.layouts
                actors["opa"]?.holding = frame.holdOpa
            } catch (e: Exception) {
                Log.w("Film", "JS stage step failed", e)
            } finally {
                jsStepBusy = false
            }
        }
    }

    private fun stepDetailCard() {
        val data = sceneData ?: return
        val ln = activeLine
        if (mode != StageMode.Watch || ln == null) {
            if (detailOps.isNotEmpty()) detailOps = ""
            lastDetailKey = ""
            return
        }
        val kind = data.visualCues[ln.id]
        if (kind.isNullOrEmpty()) {
            if (detailOps.isNotEmpty()) detailOps = ""
            lastDetailKey = ""
            return
        }
        val p = lineProgress()
        val bucket = (p * 40f).toInt()
        val key = "${ln.id}:$kind:$bucket"
        if (key == lastDetailKey || detailBusy) return
        val eng = jsEngine ?: return
        lastDetailKey = key
        detailBusy = true
        val textsJson = data.visualTexts[kind]?.toString()
        scope.launch {
            try {
                val ops = eng.drawDetail(kind, ln.id, p, ln.plainText, textsJson)
                detailOps = ops
            } catch (_: Exception) {
                detailOps = ""
            } finally {
                detailBusy = false
            }
        }
    }

    private fun buildStateJson(): String {
        val map = LinkedHashMap<String, JsonElement>()
        for ((k, v) in setState) {
            when (v) {
                null -> map[k] = JsonNull
                is Boolean -> map[k] = JsonPrimitive(v)
                is Number -> map[k] = JsonPrimitive(v)
                is String -> map[k] = JsonPrimitive(v)
                else -> map[k] = JsonPrimitive(v.toString())
            }
        }
        return JsonObject(map).toString()
    }

    private fun buildActorsJson(): String {
        val list = actorList.map { a ->
            JsonObject(
                mapOf(
                    "key" to JsonPrimitive(a.key),
                    "x" to JsonPrimitive(a.x),
                    "d" to JsonPrimitive(a.d),
                    "left" to JsonPrimitive(a.left),
                    "show" to JsonPrimitive(a.show),
                    "clean" to JsonPrimitive(castLoader.isReady(a.key)),
                )
            )
        }
        return JsonArray(list).toString()
    }

    /* ---------- Progress, Captions & Board sync ---------- */

    fun lineProgress(): Float {
        val l = activeLine ?: return 0f
        val timing = sceneData?.timing ?: emptyMap()
        if (l.voiced) {
            val dur = audio.durationSec()
            if (dur > 0f) return saidProgress(timing, l.id, (audio.currentTimeSec() / dur).coerceIn(0f, 1f))
            return if (audio.hasError()) 1f else 0f
        }
        return ((sceneTime - l.t0) / max(0.01f, l.readingDur)).coerceIn(0f, 1f)
    }

    private fun showCaption(who: String, text: String, gloss: String?, lineId: String?) {
        val (name, color) = SceneCastTable.speakerDisplay(who, lang)
        val parts = SceneMarkup.subtitleParts(text)
        val total = parts.sumOf { SceneMarkup.plain(it).length }.coerceAtLeast(1)
        var run = 0
        val ends = parts.map { p -> run += SceneMarkup.plain(p).length; run.toFloat() / total }
        caption = CaptionState(who, name, color, parts, ends, 0, gloss, lineId)
    }

    private fun stepCaptionPart() {
        val cap = caption ?: return
        val ln = activeLine ?: return
        if (cap.lineId == null || cap.lineId != ln.id || cap.parts.size < 2) return
        val p = lineProgress()
        val idx = cap.ends.indexOfFirst { p < it - 0.02f }.let { if (it < 0) cap.parts.lastIndex else it }
        if (idx > cap.partIndex) caption = cap.copy(partIndex = idx)
    }

    private fun stepBoardProgress() {
        val b = board ?: return
        val ln = activeLine
        val p = if (ln != null && ln.id == b.lineId) lineProgress() else b.progress
        if (abs(p - b.progress) > 0.05f || (p >= 1f && b.progress < 1f)) {
            board = b.copy(progress = p)
        }
    }

    /* ---------- Public controls (`Order of Work 3e`) ---------- */

    fun switchLanguage(nextLang: String) {
        if (nextLang == lang) return
        lang = nextLang
        load()
    }

    fun updatePaused(p: Boolean) {
        if (paused == p) return
        paused = p
        audio.onPauseChanged(p)
    }

    fun togglePlayPause() {
        if (mode == StageMode.Idle) {
            val data = sceneData ?: return
            val target = currentAct.coerceIn(0, (data.acts.lastIndex).coerceAtLeast(0))
            watch(target)
        } else {
            updatePaused(!paused)
        }
    }

    fun toggleMute() {
        muted = !muted
        if (muted) audio.stopVoice()
    }

    fun toggleCc() {
        ccEnabled = !ccEnabled
        g.prefs.edit { putString("buehne_cc", if (ccEnabled) "on" else "off") }
    }

    fun onAppBackgrounded() {
        if (mode != StageMode.Idle && !paused) updatePaused(true)
        audio.silenceAll()
    }

    fun prevAct() {
        val target = (currentAct - 1).coerceAtLeast(0)
        watch(target)
    }

    fun nextAct() {
        val maxIdx = (sceneData?.acts?.lastIndex ?: 0).coerceAtLeast(0)
        val target = (currentAct + 1).coerceAtMost(maxIdx)
        watch(target)
    }

    fun startWatchFromOverlay() {
        startVisible = false
        onWillPlay?.invoke()
        onFocusHero?.invoke()
        watch(0)
    }

    fun startPracticeFromOverlay() {
        startVisible = false
        onWillPlay?.invoke()
        onFocusHero?.invoke()
        practise(0)
    }

    fun toggleWatchPractice() {
        onFocusHero?.invoke()
        if (mode == StageMode.Practice) watch(0) else practise(0)
    }

    fun watch(fromAct: Int = 0) {
        val data = sceneData ?: return
        onWillPlay?.invoke()
        startVisible = false
        abortAll()
        clearAll()
        mode = StageMode.Watch
        updatePaused(false)
        val myGen = gen
        runJob = scope.launch {
            try {
                for (i in fromAct until data.acts.size) {
                    currentAct = i
                    clearAll()
                    cutAt = sceneTime
                    val act = data.acts[i]
                    if (act.set != null) useSet(act.set)
                    applyCast(act.cast)
                    val needed = (act.cast + act.need).distinct().filter { actors.containsKey(it) }
                    if (needed.isNotEmpty()) castLoader.need(needed) { checkAlive(myGen) }
                    checkAlive(myGen)
                    for (beat in act.beats) {
                        executeBeat(beat, myGen)
                        checkAlive(myGen)
                    }
                    waitSec(0.5f, myGen)
                }
                currentAct = data.acts.size
                mode = StageMode.Idle
                showCaption("elisa", SceneUi.t(lang, "turn"), null, null)
            } catch (_: SceneAbort) {
                // Clean jump/cancel
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Film", "Watch playback error", e)
            }
        }
    }

    /* ---------- Director & Step Vocabulary (`regie.js`) ---------- */

    private fun useSet(name: String?) {
        val data = sceneData ?: return
        val other = !name.isNullOrEmpty() && name != desc.set
        activeSet = if (other) name!! else desc.set
        setState.clear()
        val defaults = if (other) {
            (assets.manifest("sets/$name")?.get("state") as? JsonObject) ?: JsonObject(emptyMap())
        } else {
            data.setStart
        }
        for ((k, v) in defaults) {
            setState[k] = decodeStateVal(k, v, data)
        }
    }

    private fun decodeStateVal(key: String, el: JsonElement, data: SceneData): Any? {
        if (el is JsonNull) return null
        val p = el as? JsonPrimitive ?: return el.toString()
        p.booleanOrNull?.let { return it }
        p.doubleOrNull?.let { return if (p.intOrNull != null && !p.content.contains('.')) p.intOrNull else it.toFloat() }
        val s = p.content
        return if (key == "sign" && s.isNotEmpty()) data.signs[s] ?: s else s
    }

    private fun clearAll() {
        bubble = BubbleState()
        board = null
        detailOps = ""
        merkCard = null
        vowelWheel = null
        articleLamps = emptyList()
        activeClip = null
        activeLine = null
        spotWho = emptyList()
        overBubble = null
        overBoard = null
        propsFx.clear(actorList)
        audio.stopAmb()
        useSet(null)
    }

    private fun applyCast(showKeys: List<String>) {
        val set = showKeys.toSet()
        for (a in actorList) {
            a.tx = null; a.walking = false; a.running = false
            if (a.key !in set) a.show = false
        }
    }

    private suspend fun runStepList(steps: List<JsonObject>) {
        if (steps.isEmpty()) return
        executeBeat(steps, gen)
    }

    private suspend fun executeBeat(steps: List<JsonObject>, myGen: Int) = coroutineScope {
        val running = ArrayList<Job>()
        for (stepObj in steps) {
            checkAlive(myGen)
            executeStep(stepObj, myGen, running, this)
        }
        for (j in running) j.join()
    }

    private suspend fun executeStep(stepObj: JsonObject, myGen: Int, running: MutableList<Job>, beatScope: CoroutineScope) {
        val entry = stepObj.entries.firstOrNull() ?: return
        val k = entry.key
        val v = entry.value
        val data = sceneData ?: return

        when (k) {
            "say" -> {
                val id = if (v is JsonPrimitive) v.content else (v as? JsonObject)?.str("id") ?: return
                sayLines(listOf(id), myGen)
            }
            "line" -> {
                val o = v as? JsonObject ?: return
                val id = o.str("id") ?: return
                val who = o.str("who") ?: data.lines[id]?.who
                val text = when (val tv = o["text"]) {
                    is JsonPrimitive -> if (tv.booleanOrNull == true) data.lines[id]?.text else tv.content
                    else -> null
                }
                showBubbleFromObj(o, who, text, data)
                sayLines(listOf(id), myGen)
            }
            "bubble" -> {
                if (v is JsonPrimitive && v.booleanOrNull == false) {
                    bubble = BubbleState()
                } else if (v is JsonPrimitive && v.content == "pop") {
                    if (bubble.on) {
                        audio.playSfx("plopp", isSpeaking = activeLine != null)
                        bubble = bubble.copy(popAt = sceneTime)
                        running.add(beatScope.launch {
                            try { waitSec(0.35f, myGen); bubble = BubbleState() } catch (_: SceneAbort) {}
                        })
                    }
                } else if (v is JsonObject) {
                    val text = v.str("text")
                    showBubbleFromObj(v, v.str("who"), text, data)
                }
            }
            "place" -> {
                val o = v as? JsonObject ?: return
                for ((w, pEl) in o) {
                    val p = pEl as? JsonObject ?: continue
                    val actor = actors[w]
                    if (actor != null) {
                        p.flt("x")?.let { actor.x = it }
                        p.flt("d")?.let { actor.d = it }
                        p.flt("y")?.let { actor.y = it } ?: run { actor.y = 0f }
                        actor.bob = 0f
                        p.bool("left")?.let { actor.left = it }
                        actor.show = p.bool("show") ?: true
                        actor.tx = null; actor.walking = false; actor.running = false
                    } else {
                        propsFx.animals[w]?.let { an ->
                            p.flt("x")?.let { an.x = it }
                            p.flt("d")?.let { an.d = it }
                            p.bool("left")?.let { an.left = it }
                            an.show = p.bool("show") ?: true
                            an.tx = null; an.running = false
                        }
                    }
                }
            }
            "walk", "run" -> {
                val isRun = k == "run"
                val o = v as? JsonObject ?: return
                for ((w, xEl) in o) {
                    val targetX = (xEl as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: continue
                    val actor = actors[w]
                    if (actor != null) {
                        running.add(beatScope.launch {
                            actor.tx = targetX
                            actor.runWalk = isRun
                            actor.speed = if (isRun) 2.2f else if (actor.info.kid) 0.95f else 1.0f
                            actor.left = targetX < actor.x
                            actor.walking = !isRun; actor.running = isRun; actor.show = true
                            waitUntil({ actor.tx == null }, myGen)
                        })
                    } else {
                        propsFx.animals[w]?.let { an ->
                            running.add(beatScope.launch {
                                an.tx = targetX; an.running = isRun
                                an.speed = if (isRun) an.runSpeed else an.walkSpeed
                                an.left = targetX < an.x; an.show = true
                                waitUntil({ an.tx == null }, myGen)
                            })
                        }
                    }
                }
            }
            "turn" -> {
                val o = v as? JsonObject ?: return
                for ((w, bEl) in o) {
                    val left = (bEl as? JsonPrimitive)?.booleanOrNull ?: continue
                    actors[w]?.left = left
                    propsFx.animals[w]?.left = left
                }
            }
            "face" -> {
                val o = v as? JsonObject ?: return
                for ((w, fEl) in o) {
                    val f = (fEl as? JsonPrimitive)?.content ?: continue
                    actors[w]?.face = f
                }
            }
            "calm" -> {
                (v as? JsonArray)?.forEach { wEl ->
                    (wEl as? JsonPrimitive)?.content?.let { actors[it]?.face = "happy" }
                }
            }
            "trig" -> {
                val o = v as? JsonObject ?: return
                for ((w, tEl) in o) {
                    val gName = (tEl as? JsonPrimitive)?.content ?: continue
                    actors[w]?.fireTrigger(gName, sceneTime)
                }
            }
            "sit" -> {
                val o = v as? JsonObject ?: return
                for ((w, sEl) in o) {
                    actors[w]?.sit = (sEl as? JsonPrimitive)?.booleanOrNull == true
                }
            }
            "cam" -> {
                val arr = v as? JsonArray ?: return
                val x = (arr.getOrNull(0) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: camX
                val ck = (arr.getOrNull(1) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 1f
                var dur = (arr.getOrNull(2) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 1.2f
                val ty = (arr.getOrNull(3) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0f
                if (abs(ck - camK) > 0.01f) dur = 0.001f // S.zoom == false: framing change is a cut
                if (dur <= 0.02f && abs(x - camX) > 1.5f) cutAt = sceneTime
                baseCamX = x; baseCamK = ck; baseCamTy = ty
                if (dur <= 0.02f) {
                    camX = x; camK = ck; camTy = ty
                } else {
                    running.add(beatScope.launch {
                        coroutineScope {
                            val j1 = async { tweenFloat({ camX }, { camX = it }, x, dur) }
                            val j2 = async { tweenFloat({ camK }, { camK = it }, ck, dur) }
                            val j3 = async { tweenFloat({ camTy }, { camTy = it }, ty, dur) }
                            awaitAll(j1, j2, j3)
                        }
                    })
                }
            }
            "wait" -> {
                val sec = (v as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: return
                waitSec(sec, myGen)
            }
            "set" -> {
                val o = v as? JsonObject ?: return
                for ((part, valEl) in o) {
                    if (valEl is JsonObject) {
                        valEl.flt("from")?.let { setState[part] = it }
                        val to = valEl.flt("to") ?: continue
                        val dur = (valEl.flt("dur") ?: 0.001f).coerceAtLeast(0.001f)
                        val lin = valEl.str("ease") == "linear"
                        running.add(beatScope.launch {
                            tweenFloat({ (setState[part] as? Number)?.toFloat() ?: 0f }, { setState[part] = it }, to, dur, lin)
                        })
                    } else if (part == "developPrint" && (valEl as? JsonPrimitive)?.intOrNull?.let { it > 0 } == true) {
                        val num = valEl.intOrNull!!
                        setState["developPrint"] = num
                        val mask = 1 shl (num - 1)
                        val prevMask = (setState["printMask"] as? Number)?.toInt() ?: 0
                        if ((prevMask and mask) == 0) {
                            setState["printMask"] = prevMask or mask
                            setState["prints"] = ((setState["prints"] as? Number)?.toInt() ?: 0) + 1
                        }
                    } else {
                        setState[part] = decodeStateVal(part, valEl, data)
                    }
                }
            }
            "sfx" -> {
                val name = (v as? JsonPrimitive)?.content ?: return
                audio.playSfx(name, isSpeaking = activeLine != null)
            }
            "amb" -> {
                val o = v as? JsonObject ?: return
                val levels = LinkedHashMap<String, Float>()
                for ((n, lEl) in o) (lEl as? JsonPrimitive)?.doubleOrNull?.toFloat()?.let { levels[n] = it }
                audio.setAmb(levels)
            }
            "card" -> {
                if (v is JsonPrimitive && v.booleanOrNull == false) merkCard = null
                else if (v is JsonPrimitive) {
                    val body = data.cards[v.content].orEmpty()
                    merkCard = data.cards["merkTitle"].orEmpty() to body
                }
            }
            "wheel" -> {
                val key = (v as? JsonPrimitive)?.content ?: return
                val w = data.wheels[key] ?: return
                if (w.size >= 4) {
                    bubble = BubbleState()
                    vowelWheel = WheelOverlayState(w[0], w[1], w[2], w[3], w.getOrNull(4), turned = false)
                    running.add(beatScope.launch {
                        try {
                            waitSec(0.7f, myGen)
                            audio.playSfx("click")
                            vowelWheel = vowelWheel?.copy(turned = true)
                            waitSec(0.5f, myGen)
                        } catch (_: SceneAbort) {}
                    })
                }
            }
            "lamps" -> {
                val on = (v as? JsonPrimitive)?.booleanOrNull == true
                articleLamps = if (on) data.lamps.map { row -> LampItemState(row.getOrElse(0) { "" }, row.getOrElse(1) { "" }, false) } else emptyList()
            }
            "lamp" -> {
                val idx = (v as? JsonPrimitive)?.intOrNull ?: return
                val row = data.lamps.getOrNull(idx) ?: return
                val from = row.getOrElse(1) { "" }; val to = row.getOrElse(2) { from }
                running.add(beatScope.launch {
                    try {
                        waitSec(0.22f, myGen)
                        val cur = articleLamps.toMutableList()
                        if (idx in cur.indices) {
                            cur[idx] = cur[idx].copy(text = to, lit = to != from)
                            articleLamps = cur
                            audio.playSfx(if (to != from) "click" else "tick")
                        }
                    } catch (_: SceneAbort) {}
                })
            }
            "ring" -> {
                val o = v as? JsonObject ?: return
                for ((w, cEl) in o) {
                    val cKind = (cEl as? JsonPrimitive)?.content ?: continue
                    val existing = propsFx.rings.firstOrNull { it.targetKey == w }
                    if (existing == null) propsFx.rings.add(RingState(w, cKind))
                    else { existing.caseKind = cKind; existing.want = 1f; existing.pulse = 1f }
                }
            }
            "ringsOff" -> propsFx.rings.forEach { it.want = 0f }
            "hop" -> {
                (v as? JsonPrimitive)?.content?.let { propsFx.animals[it]?.hop = 1f }
            }
            "mood" -> {
                val o = v as? JsonObject ?: return
                for ((w, mEl) in o) (mEl as? JsonPrimitive)?.content?.let { propsFx.animals[w]?.mood = it }
            }
            "hold" -> {
                val o = v as? JsonObject ?: return
                for ((by, tEl) in o) {
                    val th = (tEl as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
                    if (th != null) {
                        propsFx.heldBy = by; propsFx.heldThing = th
                        propsFx.animals[th]?.raise = 0.42f
                    } else if (propsFx.heldBy == by) {
                        propsFx.heldThing?.let { propsFx.animals[it]?.raise = 0f }
                        propsFx.heldBy = null; propsFx.heldThing = null
                    }
                }
            }
            "birds" -> {
                val o = v as? JsonObject ?: return
                propsFx.birds = if (o.bool("on") == true) BirdsState(o.flt("x") ?: 0f, o.flt("y") ?: 2.2f, sceneTime) else null
            }
            "pack" -> {
                propsFx.pack = if (v is JsonObject) PackState(v.flt("x") ?: 0f, v.flt("d") ?: 0f) else null
            }
            "chase" -> {
                val o = v as? JsonObject ?: return
                running.add(beatScope.launch { runChase(o, myGen) })
            }
            "cues" -> {
                val arr = v as? JsonArray ?: return
                running.add(beatScope.launch {
                    var tCur = 0f
                    var boundLine: ActiveLine? = null
                    var fromIdx = 0
                    val beforeLine = activeLine
                    val inner = ArrayList<Job>()
                    for (pairEl in arr) {
                        val pair = pairEl as? JsonArray ?: continue
                        val atEl = pair.getOrNull(0) as? JsonPrimitive ?: continue
                        val s2 = pair.getOrNull(1) as? JsonObject ?: continue
                        val atNum = atEl.doubleOrNull?.toFloat()
                        if (atNum != null) {
                            if (atNum > tCur) waitSec(atNum - tCur, myGen)
                            tCur = max(tCur, atNum)
                        } else {
                            val word = atEl.content
                            if (boundLine == null) {
                                waitUntil({ activeLine != null && activeLine !== beforeLine }, myGen)
                                boundLine = activeLine
                            }
                            val bl = boundLine
                            if (bl != null) {
                                val pos = bl.plainText.indexOf(word, fromIdx)
                                if (pos >= 0) {
                                    fromIdx = pos
                                    val frac = max(0f, pos.toFloat() / max(1, bl.plainText.length) - 0.02f)
                                    waitUntil({ activeLine !== bl || lineProgress() >= frac }, myGen)
                                }
                            }
                        }
                        executeStep(s2, myGen, inner, this)
                    }
                    for (j in inner) j.join()
                })
            }
            "prop" -> applyPropStep(v as? JsonObject ?: return)
            "move" -> {
                val o = v as? JsonObject ?: return
                running.add(beatScope.launch { applyMoveStep(o, myGen) })
            }
            "morph" -> {
                val o = v as? JsonObject ?: return
                running.add(beatScope.launch { applyMorphStep(o, myGen) })
            }
            "tape" -> {
                applyTapeStep(v, running, beatScope)
            }
            "dim" -> {
                val (to, dur) = parseAmount(v, 0.6f)
                running.add(beatScope.launch { tweenFloat({ propsFx.dim }, { propsFx.dim = it }, to, dur) })
            }
            "ghost" -> {
                val o = v as? JsonObject ?: return
                running.add(beatScope.launch {
                    coroutineScope {
                        o.entries.mapNotNull { (w, gEl) ->
                            val a = actors[w] ?: return@mapNotNull null
                            val (to, dur) = parseAmount(gEl, 0.8f)
                            async { tweenFloat({ a.ghost }, { a.ghost = it }, to, dur) }
                        }.awaitAll()
                    }
                })
            }
            "pop" -> {
                val ids = when (v) {
                    is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.content }
                    is JsonPrimitive -> listOf(v.content)
                    else -> emptyList()
                }
                for (id in ids) {
                    val p = propsFx.props.remove(id) ?: continue
                    if (p.vis > 0.05f) {
                        val w = propsFx.where(p, actors, sceneTime)
                        propsFx.bursts.add(PopBurst(w.x, w.y, w.d, sceneTime, max(0.25f, 0.35f * p.s), Random.nextFloat() * 6.28f))
                    }
                    p.mv?.done = true; p.mo = null
                    propsFx.riders.entries.removeAll { it.value.propId == id }
                }
                audio.playSfx("plopp", isSpeaking = activeLine != null)
            }
            "ride" -> {
                val o = v as? JsonObject ?: return
                for ((w, idEl) in o) {
                    val a = actors[w] ?: continue
                    val id = (idEl as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
                    val p = id?.let { propsFx.props[it] }
                    if (p == null) propsFx.riders.remove(w)
                    else propsFx.riders[w] = RiderLink(id, a.x - propsFx.where(p, actors, sceneTime).x)
                }
            }
            "rain" -> {
                val to: Float; val dur: Float
                if (v is JsonPrimitive) { to = v.doubleOrNull?.toFloat() ?: 1f; dur = 1f }
                else if (v is JsonObject) {
                    v.bool("back")?.let { propsFx.rainBack = it }
                    to = v.flt("to") ?: 1f; dur = v.flt("dur") ?: 1f
                } else return
                running.add(beatScope.launch { tweenFloat({ propsFx.rain }, { propsFx.rain = it }, to, dur) })
            }
            "tint" -> {
                val o = v as? JsonObject ?: return
                val tone = o.str("tone")
                if (tone != null && tone != "none") propsFx.tintTone = tone
                val to = if (tone == null || tone == "none") 0f else (o.flt("to") ?: 1f)
                val dur = o.flt("dur") ?: 0.8f
                running.add(beatScope.launch {
                    tweenFloat({ propsFx.tint }, { propsFx.tint = it }, to, dur)
                    if (propsFx.tint <= 0.001f) propsFx.tintTone = null
                })
            }
            "sure" -> {
                val ids = when (v) {
                    is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.content }
                    is JsonPrimitive -> listOf(v.content)
                    else -> emptyList()
                }
                if (ids.isNotEmpty()) {
                    audio.playSfx("click")
                    val t0 = sceneTime
                    for (id in ids) propsFx.props[id]?.sure = t0
                    running.add(beatScope.launch { waitSec(0.6f, myGen) })
                }
            }
            "hands" -> {
                // Hand IK is optional when Rive bone APIs are unavailable on mobile; safe no-op.
            }
            "clip" -> {
                if (v is JsonPrimitive && v.booleanOrNull == false) {
                    activeClip = null
                } else if (v is JsonObject) {
                    val name = v.str("name") ?: return
                    val url = data.clipUrls[name] ?: data.clips[name]?.let { "${AppConfig.SITE}/assets/film/${desc.base}/$it" }
                    if (url != null) {
                        val xEl = v["x"]
                        val (xf, xt) = when (xEl) {
                            is JsonArray -> ((xEl.getOrNull(0) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0.5f) to ((xEl.getOrNull(1) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: 0.5f)
                            is JsonPrimitive -> (xEl.doubleOrNull?.toFloat() ?: 0.5f).let { it to it }
                            else -> 0.5f to 0.5f
                        }
                        activeClip = ClipSpec(name, url, sceneTime, v.flt("rate") ?: 1f, xf, xt)
                    }
                }
            }
            else -> {
                // Order of Work 3a: unknown steps are logged and skipped, never crashing!
                Log.w("Film", "Skipping unknown scene step '$k' in ${desc.base}")
            }
        }
    }

    private fun showBubbleFromObj(o: JsonObject, who: String?, text: String?, data: SceneData) {
        val stripId = o.str("strip")
        val stripTokens = if (stripId != null) data.strips[stripId] ?: emptyList() else emptyList()
        val hasClamp = when (val cl = o["clamp"]) {
            is JsonPrimitive -> cl.booleanOrNull ?: (stripTokens.any { it.r == "v" } && stripTokens.size > 1 && stripTokens.last().r == "t")
            else -> stripTokens.any { it.r == "v" } && stripTokens.size > 1 && stripTokens.last().r == "t"
        }
        val fresh = !bubble.on || who != bubble.who
        if (fresh) audio.playSfx("pop:1.3", isSpeaking = activeLine != null)
        bubble = BubbleState(
            on = true,
            who = who,
            kind = o.str("kind") ?: "say",
            pic = o.str("pic"),
            icon = o.str("icon"),
            text = text,
            strip = if (stripId != null) stripTokens else if (desc.roomy || o["strip"] is JsonNull) emptyList() else bubble.strip,
            clamp = hasClamp,
            t0 = if (fresh) sceneTime else bubble.t0,
        )
    }

    private suspend fun sayLines(ids: List<String>, myGen: Int) {
        val data = sceneData ?: return
        val lns = ids.mapNotNull { id -> data.lines[id]?.let { id to it } }
        if (lns.isEmpty()) return
        val (id0, l0) = lns[0]
        showCaption(l0.who, l0.text, l0.gloss ?: data.glosses[id0], id0)

        // Say hooks: spotlight, bubble close on another speaker, chalkboard open/close
        spotWho = l0.who.split('+').filter { actors.containsKey(it) }
        if (bubble.on && !SceneCastTable.isNarrator(l0.who) && bubble.who != null && l0.who != bubble.who) {
            bubble = BubbleState()
        }
        val boardEntry = data.boards[id0]
        when (boardEntry) {
            is BoardEntry.Content -> {
                bubble = BubbleState()
                board = BoardActiveState(id0, boardEntry, 0f, SceneMarkup.plain(l0.text), data.strips, sceneTime)
            }
            is BoardEntry.Cleared -> board = null
            null -> {
                if (desc.details || !SceneCastTable.isNarrator(l0.who)) board = null
            }
        }

        val talkers = lns.flatMap { (_, l) -> l.who.split('+') }.distinct().mapNotNull { actors[it] }
        val readingDur = max(1.2f, SceneMarkup.plain(l0.text).length * 0.068f + 0.5f)
        val urls = lns.mapNotNull { (_, l) -> l.url }

        val voiced = if (urls.isNotEmpty() && !muted) {
            audio.playVoice(
                urls = urls,
                refreshUrls = {
                    val freshCues = g.films.fetchFilmAudio(desc.chapter, desc.edition, force = true) ?: return@playVoice emptyList()
                    val freshData = parseSceneCues(data.tag, freshCues) ?: return@playVoice emptyList()
                    sceneData = freshData
                    ids.mapNotNull { freshData.lines[it]?.url }
                },
                checkAlive = { checkAlive(myGen) },
                waitResumed = { waitUntil({ !paused || muted }, myGen) },
            )
        } else false

        checkAlive(myGen)
        activeLine = ActiveLine(id0, l0.who, SceneMarkup.plain(l0.text), sceneTime, readingDur, voiced)
        talkers.forEach { it.talking = true }
        try {
            if (voiced) {
                waitUntil({ audio.isOver() }, myGen)
            } else {
                waitSec(readingDur, myGen)
            }
            waitSec(0.25f, myGen)
        } finally {
            talkers.forEach { it.talking = false }
            audio.doneVoice()
        }
    }

    private fun applyPropStep(o: JsonObject) {
        for ((id, el) in o) {
            if (el is JsonNull) {
                propsFx.props.remove(id)?.let { it.mv?.done = true; it.mo = null }
                continue
            }
            val po = el as? JsonObject ?: continue
            val p = propsFx.props.getOrPut(id) { StageProp(id, sceneTime) }
            if (po.containsKey("tone")) {
                val nt = po.str("tone")
                if (nt != p.tone || nt == "guess") p.sure = null
                p.tone = nt
            }
            if (po.containsKey("on")) {
                val nextOn = po.str("on")
                if (nextOn == null && p.on != null) {
                    val w = propsFx.where(p, actors, sceneTime)
                    p.x = w.x; p.d = w.d
                }
                p.on = nextOn
            }
            po.flt("x")?.let { p.x = it }; po.flt("y")?.let { p.y = it }; po.flt("d")?.let { p.d = it }
            po.flt("rot")?.let { p.rot = it }; po.flt("s")?.let { p.s = it }; po.flt("alpha")?.let { p.alpha = it }
            po.flt("glow")?.let { p.glow = it }; po.flt("bob")?.let { p.bob = it }; po.flt("w")?.let { p.w = it }
            po.bool("flip")?.let { p.flip = it }; po.bool("free")?.let { p.free = it }
            po.str("look")?.let { p.look = it }
            if (po.containsKey("labels")) p.labels = po.strList("labels")
            if (po.containsKey("thing")) { p.thing = po.str("thing"); p.word = null; p.pic = null }
            if (po.containsKey("word")) { p.word = po.str("word"); p.thing = null; p.pic = null }
            if (po.containsKey("pic")) { p.pic = po.str("pic").orEmpty(); p.thing = null; p.word = null }
            val wantShow = po.bool("show") ?: true
            if (wantShow && !p.show) {
                p.show = true
                if (desc.roomy && sceneTime - cutAt < 0.06f) p.vis = 1f
            } else if (!wantShow) {
                p.show = false
            }
        }
    }

    private suspend fun applyMoveStep(o: JsonObject, myGen: Int) = coroutineScope {
        val jobs = ArrayList<Job>()
        for ((id, el) in o) {
            val po = el as? JsonObject ?: continue
            val p = propsFx.props[id] ?: continue
            val from = LinkedHashMap<String, Float>()
            val to = LinkedHashMap<String, Float>()
            fun num(f: String, cur: Float) { po.flt(f)?.let { to[f] = it; from[f] = cur } }
            num("x", p.x); num("y", p.y); num("d", p.d); num("rot", p.rot)
            num("s", p.s); num("alpha", p.alpha); num("glow", p.glow); num("w", p.w)
            var pts: List<Pair<Float, Float>>? = null
            var lens: FloatArray? = null
            (po["path"] as? JsonArray)?.let { arr ->
                val list = arr.mapNotNull { q ->
                    val a = q as? JsonArray ?: return@mapNotNull null
                    val qx = (a.getOrNull(0) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: return@mapNotNull null
                    val qy = (a.getOrNull(1) as? JsonPrimitive)?.doubleOrNull?.toFloat() ?: return@mapNotNull null
                    qx to qy
                }
                if (list.size > 1) {
                    pts = list
                    lens = FloatArray(list.size)
                    for (i in 1 until list.size) {
                        lens!![i] = lens!![i - 1] + hypot(list[i].first - list[i - 1].first, list[i].second - list[i - 1].second)
                    }
                }
            }
            val mv = PropMove(
                from = from, to = to, path = pts, pathLens = lens, still = po.bool("still") == true,
                t0 = sceneTime, dur = (po.flt("dur") ?: 0.8f).coerceAtLeast(0.001f),
                arc = po.flt("arc") ?: 0f, linear = po.str("ease") == "linear",
            )
            p.mv = mv
            if (!p.show) p.show = true
            jobs.add(launch { waitUntil({ mv.done || p.mv !== mv }, myGen) })
        }
        for (j in jobs) j.join()
    }

    private suspend fun applyMorphStep(o: JsonObject, myGen: Int) = coroutineScope {
        val jobs = ArrayList<Job>()
        for ((id, el) in o) {
            val po = el as? JsonObject ?: continue
            val p = propsFx.props[id] ?: continue
            if (p.word == null && p.pic == null) continue
            val isPic = p.word == null
            val fx = if (isPic) "flip" else po.str("fx") ?: "flip"
            val dur = when (fx) { "shave" -> 1.1f; "stamp" -> 1.5f; "flip" -> 0.6f; "grow" -> 1.2f; "cork", "fold" -> 1.0f; else -> 0.8f }
            val mo = PropMorph(if (isPic) p.pic.orEmpty() else p.word.orEmpty(), po.str("to").orEmpty(), isPic, fx, po.str("stamp").orEmpty(), sceneTime, dur)
            when {
                fx == "cork" -> audio.playSfx("pop:0.8")
                fx == "fold" -> audio.playSfx("slip")
                isPic -> audio.playSfx("click")
            }
            p.mo = mo
            jobs.add(launch { waitUntil({ p.mo !== mo }, myGen) })
        }
        for (j in jobs) j.join()
    }

    private fun applyTapeStep(v: JsonElement, running: MutableList<Job>, beatScope: CoroutineScope) {
        if (v is JsonNull || (v is JsonPrimitive && v.booleanOrNull == false)) {
            val tObj = propsFx.tape ?: return
            running.add(beatScope.launch {
                tweenFloat({ tObj.u }, { tObj.u = it }, 0f, 0.5f)
                if (propsFx.tape === tObj) propsFx.tape = null
            })
            return
        }
        val o = v as? JsonObject ?: return
        val marks = (o["marks"] as? JsonArray)?.mapNotNull { mEl ->
            val m = mEl as? JsonObject ?: return@mapNotNull null
            TapeMark(m.flt("x") ?: 0f, m.str("t").orEmpty(), m.bool("flag") == true, sceneTime)
        }?.toMutableList()
        if (o["from"] == null) {
            val cur = propsFx.tape ?: return
            if (o.containsKey("lit")) cur.lit = o.intVal("lit")
            if (marks != null) cur.marks = marks
            (o["arc"] as? JsonObject)?.let { ar -> cur.arc = TapeArc(ar.flt("from") ?: 0f, ar.flt("to") ?: 1f, ar.str("t"), sceneTime) }
            o.flt("now")?.let { targetNow ->
                running.add(beatScope.launch { tweenFloat({ cur.now ?: 0f }, { cur.now = it }, targetNow, 0.9f) })
            }
            return
        }
        val tObj = StageTape(
            from = o.flt("from") ?: -2f, to = o.flt("to") ?: 2f, d = o.flt("d") ?: 0.45f,
            marks = marks?.map { it.copy(t0 = -9f) }?.toMutableList() ?: mutableListOf(),
            lit = o.intVal("lit"), u = 0f, look = o.str("look") ?: "tape", now = o.flt("now"),
            arc = (o["arc"] as? JsonObject)?.let { ar -> TapeArc(ar.flt("from") ?: 0f, ar.flt("to") ?: 1f, ar.str("t"), sceneTime) },
        )
        propsFx.tape = tObj
        val dur = o.flt("dur") ?: 1.5f
        running.add(beatScope.launch { tweenFloat({ tObj.u }, { tObj.u = it }, 1f, dur, linear = true) })
    }

    private suspend fun runChase(o: JsonObject, myGen: Int) {
        val byKey = o.str("by") ?: return
        val afterKey = o.str("after") ?: return
        val chaser = propsFx.animals[byKey] ?: return
        val chased = propsFx.animals[afterKey] ?: return
        val to = o.flt("to") ?: 3.1f
        val from = chased.x
        val gap = if (chaser.kind == "ball" || chased.kind == "ball") 0.95f else 1.0f
        chased.mood = "scared"; chaser.mood = "happy"
        if (byKey == "dog" || afterKey == "dog") audio.playSfx("bark")
        coroutineScope {
            val j1 = launch { chased.tx = to; chased.running = true; chased.speed = 2.5f; chased.left = to < chased.x; chased.show = true; waitUntil({ chased.tx == null }, myGen) }
            waitSec(0.45f, myGen)
            val j2 = launch { chaser.tx = to - gap; chaser.running = true; chaser.speed = 2.5f; chaser.left = (to - gap) < chaser.x; chaser.show = true; waitUntil({ chaser.tx == null }, myGen) }
            j1.join(); j2.join()
        }
        val back = min(from, -0.6f) - 0.6f
        waitSec(0.25f, myGen)
        coroutineScope {
            val j1 = launch { chased.tx = back; chased.running = true; chased.speed = 2.5f; chased.left = true; waitUntil({ chased.tx == null }, myGen) }
            waitSec(0.35f, myGen)
            val j2 = launch { chaser.tx = back + gap; chaser.running = true; chaser.speed = 2.5f; chaser.left = true; waitUntil({ chaser.tx == null }, myGen) }
            j1.join(); j2.join()
        }
        chased.mood = "idle"; chaser.mood = "idle"
        o.flt("camBack")?.let { cb -> baseCamX = cb; tweenFloat({ camX }, { camX = it }, cb, 0.9f) }
    }

    /* ---------- Post-Film Practice Engine (`practice.js` + `szene.js:practise`) ---------- */

    fun practise(from: Int = 0) {
        val data = sceneData ?: return
        onWillPlay?.invoke()
        startVisible = false
        abortAll()
        clearAll()
        mode = StageMode.Practice
        updatePaused(false)
        practiceUi = PracticePromptState(busy = true, total = data.practice.size)
        val myGen = gen
        runJob = scope.launch {
            try {
                val ps = data.practiceStage
                val ppl = ps.cast.filter { actors.containsKey(it) }
                if (ppl.any { !castLoader.isReady(it) }) showCaption("elisa", SceneUi.t(lang, "wait"), null, null)
                castLoader.need(ppl) { checkAlive(myGen) }
                checkAlive(myGen)
                applyCast(ppl)
                executeBeat(ps.start, myGen)

                var curPart: String? = null
                val items = data.practice
                for (i in from until items.size) {
                    checkAlive(myGen)
                    val item = items[i]
                    val partStage = ps.parts[item.part]
                    if (item.part != curPart) {
                        curPart = item.part
                        partStage?.start?.let { executeBeat(it, myGen) }
                        partStage?.intro?.let { sayLines(listOf(it), myGen) }
                    }
                    val cue = item.cue ?: item.ask?.let { data.lines[it]?.text } ?: ""
                    practiceUi = practiceUi.copy(
                        item = item, index = i, total = items.size,
                        lead = data.parts[item.part].orEmpty(),
                        promptText = cue,
                        verdictKind = "", verdictText = "",
                        busy = true, eliminatedOptions = emptySet(), filledPick = null,
                        tileMode = false, settledTokens = emptyList(), stripClamp = false, stripSlip = false, stripBadIdx = -1,
                        typedText = "",
                    )
                    bubble = BubbleState()
                    if (item.ask != null) {
                        if (item.askPic != null || item.askIcon != null) {
                            bubble = BubbleState(on = true, who = ps.askWho, kind = "say", pic = item.askPic, icon = item.askIcon, t0 = sceneTime)
                        }
                        sayLines(listOf(item.ask), myGen)
                        bubble = BubbleState()
                    }
                    if (item.stageStart.isNotEmpty()) executeBeat(item.stageStart, myGen)

                    val res = when (item.kind) {
                        "choice" -> runChoiceItem(item, myGen)
                        "order" -> runOrderItem(item, myGen)
                        "type" -> runTypeItem(item, myGen)
                        "regie" -> runOrderItem(item, myGen)
                        else -> PracticeOutcome(right = true, tries = 1)
                    }
                    checkAlive(myGen)

                    val nextAsked = practiceUi.asked + 1
                    val nextScore = practiceUi.score + if (res.right && res.tries == 1) 1 else 0
                    practiceUi = practiceUi.copy(asked = nextAsked, score = nextScore)

                    if (res.right) {
                        if (item.stageRight.isNotEmpty()) executeBeat(item.stageRight, myGen)
                        if (item.sign != null) {
                            setState["sign"] = item.sign
                            setState["signPic"] = item.pic
                            setState["signGlow"] = 1f
                            launch { tweenFloat({ (setState["signGlow"] as? Number)?.toFloat() ?: 0f }, { setState["signGlow"] = it }, 0f, 1.6f) }
                        }
                        val rightCfg = ps.right[item.part] ?: ps.right["*"]
                        rightCfg?.laugh?.forEach { actors[it]?.face = "laugh" }
                        rightCfg?.hop?.let { propsFx.animals[it]?.hop = 1f }
                        if (rightCfg?.bubble != null && (item.pic != null || item.icon != null)) {
                            val shown = res.said?.let { ScenePracticeMath.shownSentence(it, item.end, item, res.pick) }
                            bubble = BubbleState(
                                on = true,
                                who = rightCfg.laugh.firstOrNull(),
                                kind = if (rightCfg.bubble == "wish") "wish" else if (item.think) "think" else "say",
                                pic = item.pic, icon = item.icon, text = shown, t0 = sceneTime,
                            )
                        }
                        val praise = rightCfg?.say?.takeIf { it.isNotEmpty() }?.random()
                        if (praise != null) sayLines(listOf(praise), myGen)
                        rightCfg?.laugh?.forEach { actors[it]?.face = "happy" }
                        val hold = rightCfg?.hold?.toFloat() ?: 0.8f
                        waitSec(if (item.pic != null || item.icon != null) hold else min(hold, 0.8f), myGen)
                        bubble = BubbleState()
                    } else {
                        waitSec(ps.afterMiss?.toFloat() ?: 2.5f, myGen)
                    }
                }
                bubble = BubbleState()
                executeBeat(ps.end, myGen)
                val doneMsg = SceneUi.t(lang, "done", mapOf("s" to practiceUi.score, "n" to practiceUi.asked))
                showCaption("elisa", doneMsg, null, null)
                practiceUi = practiceUi.copy(finished = true, busy = false, item = null, verdictKind = "", verdictText = "")
            } catch (_: SceneAbort) {
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Film", "Practice error", e)
            }
        }
    }

    private data class PracticeOutcome(val right: Boolean, val tries: Int, val said: String? = null, val pick: String? = null)

    private suspend fun runChoiceItem(item: PracticeItem, myGen: Int): PracticeOutcome {
        val data = sceneData ?: return PracticeOutcome(true, 1)
        var tries = 0
        val eliminated = LinkedHashSet<Int>()
        practiceUi = practiceUi.copy(busy = false, eliminatedOptions = emptySet(), filledPick = null)
        while (true) {
            val d = CompletableDeferred<Int>()
            pendingChoice = d
            val idx = try { d.await() } finally { pendingChoice = null }
            checkAlive(myGen)
            val opt = item.options.getOrNull(idx) ?: continue
            tries++
            practiceUi = practiceUi.copy(busy = true, filledPick = opt)
            if (idx == item.right) {
                audio.playSfx("right")
                practiceUi = practiceUi.copy(verdictKind = "ok", verdictText = SceneUi.t(lang, "right"))
                val said = ScenePracticeMath.filled(item.q.orEmpty(), opt)
                return PracticeOutcome(right = true, tries = tries, said = said, pick = opt)
            }
            audio.playSfx("wrong")
            eliminated.add(idx)
            val reason = item.why[idx.toString()] ?: data.why["form"].orEmpty()
            practiceUi = practiceUi.copy(
                eliminatedOptions = eliminated.toSet(),
                verdictKind = "no",
                verdictText = "${SceneUi.t(lang, "nofit")} $reason".trim(),
            )
            runMissReaction(item, tries, pickIdx = idx, myGen = myGen)
            val maxTries = if (item.options.size <= 3) 2 else 3
            if (!desc.keepTrying && tries >= maxTries) {
                val good = ScenePracticeMath.filled(item.q.orEmpty(), item.options.getOrElse(item.right) { "" })
                practiceUi = practiceUi.copy(
                    verdictKind = "no",
                    verdictText = "${SceneUi.t(lang, "rightis")} $good",
                )
                return PracticeOutcome(right = false, tries = tries)
            }
            practiceUi = practiceUi.copy(busy = false)
        }
    }

    private suspend fun runOrderItem(item: PracticeItem, myGen: Int): PracticeOutcome {
        val data = sceneData ?: return PracticeOutcome(true, 1)
        var tries = 0
        val fixed = LinkedHashMap<Int, Int>()
        val nSlots = item.slots ?: item.tiles.size
        while (true) {
            val shuffled = item.tiles.indices.toMutableList().apply { shuffle() }
            if (shuffled.size > 1 && shuffled.indices.all { shuffled[it] == it }) {
                shuffled.add(shuffled.removeAt(0))
            }
            val initSlots = MutableList<Int?>(nSlots) { s -> fixed[s] }
            practiceUi = practiceUi.copy(
                busy = false, tileMode = true, tileOrder = shuffled, slots = initSlots,
                fixedSlots = fixed.toMap(), selectedSlot = null, settledTokens = emptyList(),
                stripClamp = false, stripSlip = false, stripBadIdx = -1,
            )
            val d = CompletableDeferred<List<Int>>()
            pendingOrder = d
            val order = try { d.await() } finally { pendingOrder = null }
            checkAlive(myGen)
            tries++
            val said = order.joinToString(" ") { SceneMarkup.plain(item.tiles.getOrElse(it) { "" }) } + item.end.orEmpty()
            val settled = order.map { tIdx -> StripToken(item.tiles.getOrElse(tIdx) { "" }, item.roles.getOrElse(tIdx) { "x" }, "tile$tIdx") }
            val hit = item.ok.firstOrNull { ScenePracticeMath.fold(it) == ScenePracticeMath.fold(said) }
            practiceUi = practiceUi.copy(busy = true, tileMode = false, settledTokens = settled)
            if (hit != null) {
                val good = hit + item.end.orEmpty()
                audio.playSfx("right")
                practiceUi = practiceUi.copy(stripClamp = true, verdictKind = "ok", verdictText = "${SceneUi.t(lang, "right")} $good")
                return PracticeOutcome(right = true, tries = tries, said = good)
            }
            val diag = ScenePracticeMath.diagnoseOrder(item, order)
            audio.playSfx(if (diag.anim == "slip") "slip" else "wrong")
            practiceUi = practiceUi.copy(
                stripClamp = diag.anim == "slip",
                stripSlip = diag.anim == "slip",
                stripBadIdx = if (diag.anim != "slip") diag.at else -1,
            )
            waitSec(if (diag.anim == "slip") 0.7f else 0.45f, myGen)
            if (!desc.keepTrying && tries >= 3) {
                val good = item.ok.firstOrNull().orEmpty() + item.end.orEmpty()
                practiceUi = practiceUi.copy(verdictKind = "no", verdictText = "${SceneUi.t(lang, "rightis")} $good")
                return PracticeOutcome(right = false, tries = tries, said = said)
            }
            val known = item.bad.entries.firstOrNull { ScenePracticeMath.fold(it.key) == ScenePracticeMath.fold(said) }?.value
            val reason = known ?: item.why[diag.key] ?: data.why[diag.key].orEmpty()
            practiceUi = practiceUi.copy(verdictKind = "no", verdictText = "${SceneUi.t(lang, "notyet")} $reason".trim())
            runMissReaction(item, tries, pickIdx = null, myGen = myGen)
            if (!desc.keepTrying && tries == 2 && item.ok.isNotEmpty()) {
                fixed.clear()
                item.roles.forEachIndexed { tIdx, r ->
                    if (r == "v" || r == "t") {
                        val seat = ScenePracticeMath.locateTile(item.tiles, item.ok[0], tIdx)
                        if (seat >= 0 && seat < nSlots) fixed[seat] = tIdx
                    }
                }
            }
            waitSec(1.1f, myGen)
        }
    }

    private suspend fun runTypeItem(item: PracticeItem, myGen: Int): PracticeOutcome {
        val data = sceneData ?: return PracticeOutcome(true, 1)
        var tries = 0
        val hintAt = if (desc.details) 1 else 2
        practiceUi = practiceUi.copy(busy = false, typedText = "")
        fun whole(x: String) = (if (!item.pre.isNullOrEmpty()) "${item.pre} " else "") + x
        while (true) {
            val d = CompletableDeferred<String>()
            pendingType = d
            val raw = try { d.await() } finally { pendingType = null }
            checkAlive(myGen)
            val v = raw.trim()
            if (v.isEmpty()) continue
            tries++
            val said = ScenePracticeMath.norm(v)
            if (ScenePracticeMath.isTypeRight(v, item.ok)) {
                audio.playSfx("right")
                val endMark = item.end ?: "."
                practiceUi = practiceUi.copy(busy = true, verdictKind = "ok", verdictText = "${SceneUi.t(lang, "right")} ${whole(said)}$endMark")
                return PracticeOutcome(right = true, tries = tries, said = said)
            }
            audio.playSfx("wrong")
            if (!desc.keepTrying && tries >= 3) {
                val endMark = item.end ?: "."
                practiceUi = practiceUi.copy(busy = true, verdictKind = "no", verdictText = "${SceneUi.t(lang, "rightis")} ${whole(item.ok.firstOrNull().orEmpty())}$endMark")
                return PracticeOutcome(right = false, tries = tries)
            }
            val close = ScenePracticeMath.isTypeCapsOnly(v, item.ok)
            val known = item.bad.entries.firstOrNull { ScenePracticeMath.fold(it.key) == ScenePracticeMath.fold(v) }?.value
            val whyText = when {
                close -> data.why["caps"].orEmpty()
                known != null -> known
                tries >= hintAt && !item.hint.isNullOrEmpty() -> item.hint
                else -> data.why["type"].orEmpty()
            }
            practiceUi = practiceUi.copy(busy = true, verdictKind = "no", verdictText = "${SceneUi.t(lang, "notyet")} $whyText".trim())
            runMissReaction(item, tries, pickIdx = null, myGen = myGen)
            practiceUi = practiceUi.copy(busy = false)
        }
    }

    private suspend fun runMissReaction(item: PracticeItem, tries: Int, pickIdx: Int?, myGen: Int) {
        val data = sceneData ?: return
        val steps = item.stageMiss[pickIdx?.toString()] ?: item.stageMiss["*"]
        if (!steps.isNullOrEmpty()) executeBeat(steps, myGen)
        if (item.react.isNotEmpty()) {
            for (id in item.react) {
                val w = data.lines[id]?.who?.split('+')?.firstOrNull()
                val a = w?.let { actors[it] }
                a?.face = "surprised"
                sayLines(listOf(id), myGen)
                a?.face = "happy"
            }
            return
        }
        val m = data.practiceStage.miss[item.part] ?: data.practiceStage.miss["*"] ?: return
        val a = actors[m.who]
        a?.face = "surprised"
        val lineId = m.say.getOrNull((tries - 1).coerceIn(0, (m.say.lastIndex).coerceAtLeast(0)))
        if (lineId != null) sayLines(listOf(lineId), myGen)
        a?.face = "happy"
    }

    /* ---------- Practice UI callbacks ---------- */

    fun pickChoice(index: Int) {
        if (practiceUi.busy || index in practiceUi.eliminatedOptions) return
        pendingChoice?.complete(index)
    }

    fun tapOrderTile(tileIdx: Int) {
        if (practiceUi.busy || !practiceUi.tileMode) return
        val slots = practiceUi.slots.toMutableList()
        val sel = practiceUi.selectedSlot
        val target = if (sel != null && sel in slots.indices && slots[sel] == null) sel else slots.indexOfFirst { it == null }
        if (target < 0) { audio.playSfx("wrong"); return }
        slots[target] = tileIdx
        audio.playSfx("tick")
        practiceUi = practiceUi.copy(slots = slots, selectedSlot = null, verdictKind = "", verdictText = "")
    }

    fun tapOrderSlot(slotIdx: Int) {
        if (practiceUi.busy || !practiceUi.tileMode) return
        if (practiceUi.fixedSlots.containsKey(slotIdx)) return
        val slots = practiceUi.slots.toMutableList()
        if (slotIdx !in slots.indices) return
        if (slots[slotIdx] != null) {
            slots[slotIdx] = null
            audio.playSfx("tick")
            practiceUi = practiceUi.copy(slots = slots, selectedSlot = null)
        } else {
            practiceUi = practiceUi.copy(selectedSlot = if (practiceUi.selectedSlot == slotIdx) null else slotIdx)
        }
    }

    fun submitOrder() {
        if (practiceUi.busy || !practiceUi.tileMode) return
        if (practiceUi.slots.any { it == null }) return
        pendingOrder?.complete(practiceUi.slots.filterNotNull())
    }

    fun updateTyped(text: String) {
        practiceUi = practiceUi.copy(typedText = text, verdictKind = "", verdictText = "")
    }

    fun appendTypeChip(chip: String) {
        if (practiceUi.busy) return
        val clean = SceneMarkup.plain(chip)
        val cur = practiceUi.typedText.trim()
        updateTyped(if (cur.isEmpty()) clean else "$cur $clean")
    }

    fun submitType() {
        if (practiceUi.busy) return
        val v = practiceUi.typedText.trim()
        if (v.isEmpty()) return
        pendingType?.complete(v)
    }

    /* ---------- Coroutine clock primitives ---------- */

    private class SceneAbort : CancellationException("scene aborted")

    private fun checkAlive(myGen: Int) {
        if (myGen != gen) throw SceneAbort()
    }

    private suspend fun waitSec(sec: Float, myGen: Int) {
        checkAlive(myGen)
        if (sec <= 0f) return
        val d = CompletableDeferred<Unit>()
        waits.add(WaitItem(at = sceneTime + sec, cond = null, gen = myGen, deferred = d))
        d.await()
    }

    private suspend fun waitUntil(cond: () -> Boolean, myGen: Int) {
        checkAlive(myGen)
        if (cond()) return
        val d = CompletableDeferred<Unit>()
        waits.add(WaitItem(at = null, cond = cond, gen = myGen, deferred = d))
        d.await()
    }

    private suspend fun tweenFloat(get: () -> Float, set: (Float) -> Unit, to: Float, dur: Float, linear: Boolean = false) {
        val d = CompletableDeferred<Unit>()
        tweens.add(TweenItem(get, set, get(), to, sceneTime, dur.coerceAtLeast(0.001f), linear, d))
        d.await()
    }

    fun abortAll() {
        gen++
        runJob?.cancel()
        runJob = null
        pendingChoice?.cancel()
        pendingOrder?.cancel()
        pendingType?.cancel()
        pendingChoice = null; pendingOrder = null; pendingType = null
        waits.forEach { it.deferred.completeExceptionally(SceneAbort()) }
        waits.clear()
        tweens.forEach { it.deferred.complete(Unit) }
        tweens.clear()
        audio.stopVoice()
        actorList.forEach { it.talking = false; it.walking = false; it.running = false; it.tx = null }
    }

    fun dispose() {
        tickerJob?.cancel()
        tickerJob = null
        abortAll()
        audio.release()
        castLoader.release()
        assets.release()
        val eng = jsEngine
        jsEngine = null
        scope.launch { runCatching { eng?.close() } }
        scope.cancel()
    }

    private fun parseAmount(el: JsonElement, defaultDur: Float): Pair<Float, Float> = when (el) {
        is JsonPrimitive -> (el.doubleOrNull?.toFloat() ?: 1f) to defaultDur
        is JsonObject -> (el.flt("to") ?: 1f) to (el.flt("dur") ?: defaultDur)
        else -> 1f to defaultDur
    }
}
