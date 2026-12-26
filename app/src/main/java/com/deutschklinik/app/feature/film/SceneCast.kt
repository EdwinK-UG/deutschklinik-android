package com.deutschklinik.app.feature.film

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.rive.Fit
import app.rive.Rive
import app.rive.RiveFileSource
import app.rive.ViewModelSource
import app.rive.rememberArtboard
import app.rive.rememberRiveFile
import app.rive.rememberRiveWorker
import app.rive.rememberStateMachine
import app.rive.rememberViewModelInstance
import com.deutschklinik.app.AppGraph
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.AppConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.floor
import kotlin.math.roundToInt

/** Ensures native Rive runtime is initialized once per process (`LabActivity.kt`). */
object RiveInit {
    @Volatile private var done = false
    fun ensure(context: Context) {
        if (done) return
        synchronized(this) {
            if (!done) {
                runCatching { app.rive.runtime.kotlin.core.Rive.init(context.applicationContext) }
                    .onFailure { Log.w("Film", "Rive.init failed", it) }
                done = true
            }
        }
    }
}

/** Live mutable state for one character on stage (`A[key]` in `stage.js`). */
class ActorState(val key: String, val info: CastInfo, val isSprite: Boolean = false) {
    var x by mutableFloatStateOf(-20f)
    var d by mutableFloatStateOf(0f)
    var y by mutableFloatStateOf(0f)
    var bob by mutableFloatStateOf(0f)
    var left by mutableStateOf(false)
    var show by mutableStateOf(false)
    var sit by mutableStateOf(false)
    var talking by mutableStateOf(false)
    var walking by mutableStateOf(false)
    var running by mutableStateOf(false)
    var holding by mutableStateOf(false)
    var face by mutableStateOf("happy")
    var ghost by mutableFloatStateOf(0f)

    // Non-Compose walk target fields stepped on frame clock
    var tx: Float? = null
    var speed: Float = 1f
    var runWalk: Boolean = false

    // Trigger counter so Compose LaunchedEffect fires each Rive trigger once
    var triggerSeq by mutableIntStateOf(0)
    var triggerName by mutableStateOf("")

    // Sprite gesture timer (`a1/mia.js`)
    var gesturePose: String? = null
    var gestureUntil: Float = 0f

    fun fireTrigger(name: String, sceneTime: Float) {
        triggerName = name
        triggerSeq++
        if (isSprite) {
            gesturePose = if (name in SPRITE_GESTURES) name else "point"
            gestureUntil = sceneTime + 1.4f
        }
    }

    companion object {
        private val SPRITE_GESTURES = setOf("point", "wave", "cheer", "think")
    }
}

/** Loaded sprite sheet frames for `mia-a1` or `finn-a2` (`grammatik/a1/mia.js`). */
data class SpriteActorFrames(
    val offset: Float,
    val hasSit: Boolean,
    val frames: Map<String, Bitmap>,
) {
    fun pickFrame(a: ActorState, time: Float): Bitmap? {
        val speakingFrame = floor(time * 9f).toInt().mod(5)
        val key = when {
            hasSit && a.sit -> "sit"
            a.walking || a.running -> if (floor(time * 7f).toInt().mod(2) == 1) "step-a" else "step-b"
            a.gesturePose != null && time < a.gestureUntil -> {
                val pose = a.gesturePose!!
                if (pose == "wave" && a.talking && speakingFrame >= 2) "wave-talk" else pose
            }
            a.talking -> TALK_CYCLE[speakingFrame]
            a.face == "laugh" -> "laugh"
            (time % 3.1f) > 2.99f -> "blink"
            else -> "idle"
        }
        return frames[key] ?: frames["idle"]
    }

    companion object {
        private val TALK_CYCLE = arrayOf("idle", "talk-e", "talk-a", "talk-e", "idle")
    }
}

/**
 * Resilient character asset loader (`grammatik/buehne/figuren.js`).
 * Retries failed downloads after `[1s, 2.5s, 5s]`, flags slow downloads after `12s`, and exposes
 * `#nofig` retry UI state whenever the film is waiting for a character that hasn't loaded yet.
 */
class CastLoader(
    private val g: AppGraph,
    private val scope: CoroutineScope,
    private val base: String,
    private val clothes: Set<String>,
    private val sprites: Set<String>,
    private val testByteFetcher: (suspend (String) -> ByteArray)? = null,
) {
    private val cacheDir = File(g.context.cacheDir, "rive").apply { mkdirs() }
    val riveBytes = mutableStateMapOf<String, ByteArray>()
    val spriteFrames = mutableStateMapOf<String, SpriteActorFrames>()

    var noFigVisible by mutableStateOf(false); private set
    var noFigCanRetry by mutableStateOf(false); private set

    private class JobState(val key: String, val loadFn: suspend (Int) -> Unit) {
        var done = false
        var stuck = false
        var told = false
        var round = 0
        var attemptNum = 0
        val ready = CompletableDeferred<Unit>()
    }

    private val jobs = LinkedHashMap<String, JobState>()
    private val waitingKeys = LinkedHashSet<String>()

    fun preload(keys: Collection<String>) {
        if (keys.any { it !in sprites }) RiveInit.ensure(g.context)
        for (k in keys) ensureJob(k)
    }

    private fun ensureJob(key: String): JobState {
        jobs[key]?.let { return it }
        val info = SceneCastTable.CAST[key]
        val job = JobState(key) { _ ->
            if (key in sprites) loadSprites(key)
            else if (info != null) loadRive(key, info)
            else error("unknown character $key")
        }
        jobs[key] = job
        startJob(job)
        return job
    }

    private fun startJob(job: JobState) {
        if (job.done) return
        val mine = ++job.round
        job.stuck = false
        refreshAlert()
        scope.launch {
            val slowJob = launch {
                delay(SLOW_MS)
                if (!job.done && job.round == mine) {
                    job.stuck = true
                    job.told = true
                    refreshAlert()
                }
            }
            try {
                for (i in 0..PAUSES_MS.size) {
                    if (job.done || job.round != mine) break
                    val res = attempt { job.loadFn(job.attemptNum++) }
                    if (res.isSuccess) {
                        if (!job.done) {
                            job.done = true
                            job.stuck = false
                            job.ready.complete(Unit)
                            refreshAlert()
                        }
                        break
                    } else {
                        Log.w("Film", "Character ${job.key} load failed (try ${i + 1}): ${res.exceptionOrNull()?.message}")
                        if (i >= PAUSES_MS.size) {
                            if (!job.done && job.round == mine) {
                                job.stuck = true
                                job.told = true
                                refreshAlert()
                            }
                            break
                        }
                        delay(PAUSES_MS[i])
                    }
                }
            } finally {
                slowJob.cancel()
            }
        }
    }

    fun isReady(key: String): Boolean = jobs[key]?.done == true

    fun retryNeeded() {
        val toRetry = waitingKeys.mapNotNull { jobs[it] }.filter { !it.done && it.stuck }
        if (toRetry.isEmpty()) {
            // Also retry any stuck job
            jobs.values.filter { !it.done && it.stuck }.forEach(::startJob)
        } else {
            toRetry.forEach(::startJob)
        }
    }

    /** Waits until all [keys] are downloaded & ready (`figuren.js:wait`), showing `#nofig` if stuck/slow. */
    suspend fun need(keys: Collection<String>, checkAlive: () -> Unit) {
        val list = keys.filter { SceneCastTable.CAST.containsKey(it) }.distinct()
        if (list.isEmpty()) return
        val myJobs = list.map(::ensureJob)
        waitingKeys.addAll(list)
        for (j in myJobs) if (!j.done && j.stuck) startJob(j)
        refreshAlert()
        try {
            while (myJobs.any { !it.done }) {
                checkAlive()
                delay(80)
            }
            checkAlive()
        } finally {
            waitingKeys.removeAll(list.toSet())
            refreshAlert()
        }
    }

    private fun refreshAlert() {
        val open = waitingKeys.mapNotNull { jobs[it] }.filter { !it.done }
        noFigVisible = open.any { it.told }
        noFigCanRetry = open.any { it.stuck }
    }

    private suspend fun loadRive(key: String, info: CastInfo) {
        val hasCustomClothes = key in clothes
        val url = if (hasCustomClothes) "${AppConfig.SITE}/assets/film/$base/$key.riv"
        else "${AppConfig.SITE}/tools/liv3d/models/cast/2d/${info.id}.riv"
        val bytes = if (testByteFetcher != null) {
            testByteFetcher.invoke(key)
        } else {
            val cacheName = if (hasCustomClothes) "${base}_${key}.riv" else "${info.id}.riv"
            val disk = File(cacheDir, cacheName)
            val cached = withContext(Dispatchers.IO) { if (disk.exists() && disk.length() > 0L) disk.readBytes() else null }
            cached ?: run {
                val downloaded = g.http.get(url).body
                if (downloaded.isEmpty()) error("empty riv $url")
                withContext(Dispatchers.IO) {
                    val tmp = File(cacheDir, "$cacheName.part")
                    tmp.writeBytes(downloaded)
                    if (!tmp.renameTo(disk)) { tmp.copyTo(disk, overwrite = true); tmp.delete() }
                }
                downloaded
            }
        }
        withContext(Dispatchers.Main) { riveBytes[key] = bytes }
    }

    private suspend fun loadSprites(key: String) {
        val folder = if (key == "finn") "finn-a2" else "mia-a1"
        val ext = if (key == "finn") "png" else "webp"
        val hasSit = key != "finn"
        val names = buildList {
            addAll(listOf("idle", "blink", "talk-a", "talk-e", "step-a", "step-b", "point", "wave", "wave-talk", "think", "cheer", "laugh"))
            if (hasSit) add("sit")
        }
        val decoded = coroutineScope {
            names.map { name ->
                async(Dispatchers.IO) {
                    val fileName = "sp_${folder}_${name}.$ext"
                    val disk = File(cacheDir, fileName)
                    val bytes = if (testByteFetcher != null) {
                        testByteFetcher.invoke("$key:$name")
                    } else if (disk.exists() && disk.length() > 0L) {
                        disk.readBytes()
                    } else {
                        val url = "${AppConfig.SITE}/assets/scene/cast/$folder/$name.$ext"
                        val data = g.http.get(url).body
                        if (data.isEmpty()) error("empty sprite $url")
                        val tmp = File(cacheDir, "$fileName.part")
                        tmp.writeBytes(data)
                        if (!tmp.renameTo(disk)) { tmp.copyTo(disk, overwrite = true); tmp.delete() }
                        data
                    }
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("bad sprite $folder/$name")
                    name to bmp
                }
            }.awaitAll().toMap()
        }
        withContext(Dispatchers.Main) {
            spriteFrames[key] = SpriteActorFrames(offset = 0.056f, hasSit = hasSit, frames = decoded)
        }
    }

    fun release() {
        spriteFrames.values.forEach { sp -> sp.frames.values.forEach { if (!it.isRecycled) it.recycle() } }
        spriteFrames.clear()
        riveBytes.clear()
    }

    companion object {
        private val PAUSES_MS = longArrayOf(1000L, 2500L, 5000L)
        private const val SLOW_MS = 12_000L
    }
}

/** Clip shape matching CSS `clip-path: inset(top right bottom left)` in dp. */
private class InsetRectShape(
    private val topDp: Float,
    private val rightDp: Float,
    private val bottomDp: Float,
    private val leftDp: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val d = density.density
        val l = (leftDp * d).coerceIn(0f, size.width)
        val t = (topDp * d).coerceIn(0f, size.height)
        val r = (size.width - rightDp * d).coerceIn(l, size.width)
        val b = (size.height - bottomDp * d).coerceIn(t, size.height)
        return Outline.Rectangle(Rect(l, t, r, b))
    }
}

private val SEPIA_MATRIX = ColorMatrix(
    floatArrayOf(
        0.393f, 0.769f, 0.189f, 0f, 0f,
        0.349f, 0.686f, 0.168f, 0f, 0f,
        0.272f, 0.534f, 0.131f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
)

/**
 * Renders all visible Rive 2D and Sprite actors sorted by depth `d` ascending (`drawActors` in `stage.js`).
 * Keeps loaded Rive actors mounted (at alpha 0 when hidden) so act switches never drop or rebuild artboards.
 */
@Composable
fun ScenePeopleLayer(
    actors: List<ActorState>,
    castLoader: CastLoader,
    setRenderer: SetRenderer,
    setName: String,
    setState: Map<String, Any?>,
    jsLayouts: Map<String, JsActorLayout>,
    camX: Float,
    camZ: Float,
    gy: Float,
    stageW: Float,
    sceneTimeProvider: () -> Float,
    frameTickProvider: () -> Int,
    paused: Boolean,
    sepiaTint: Float,
    modifier: Modifier = Modifier,
) {
    val hasRive = actors.any { !it.isSprite && castLoader.riveBytes.containsKey(it.key) }
    val worker = if (hasRive) rememberRiveWorker() else null
    val sorted = remember(actors, actors.map { it.d }) { actors.sortedBy { it.d } }

    Box(modifier.fillMaxSize()) {
        for (a in sorted) {
            val jsLay = jsLayouts[a.key]
            val visible = a.show && (jsLay?.visible ?: true)
            val f = setRenderer.foot(setName, a.x, a.d, camX, camZ, gy, stageW, setState)
            val scale = camZ * f.k
            val defaultH = a.info.m * scale
            val x = if (jsLay?.hasBox == true) jsLay.x else f.x - defaultH * 0.375f
            val y = if (jsLay?.hasBox == true) jsLay.y else f.y - (a.y + a.bob) * scale - defaultH * a.info.g / 2048f
            val w = if (jsLay?.hasBox == true) jsLay.w else defaultH * 0.75f
            val h = if (jsLay?.hasBox == true) jsLay.h else defaultH
            val clipMod = jsLay?.clip?.takeIf { it.size >= 4 }?.let { c ->
                Modifier.clip(InsetRectShape(c[0], c[1], c[2], c[3]))
            } ?: Modifier
            val ghostAlpha = if (a.ghost > 0.005f) (1f - 0.72f * a.ghost).coerceIn(0.18f, 1f) else 1f
            val finalAlpha = if (visible) ghostAlpha else 0f

            val boxMod = Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .offset(x.dp, y.dp)
                .requiredSize(w.coerceAtLeast(1f).dp, h.coerceAtLeast(1f).dp)
                .then(clipMod)
                .alpha(finalAlpha)

            if (a.isSprite) {
                val sp = castLoader.spriteFrames[a.key]
                if (sp != null && visible) {
                    val cf = if (sepiaTint > 0.1f) ColorFilter.colorMatrix(SEPIA_MATRIX) else null
                    Canvas(boxMod) {
                        val _tick = frameTickProvider()
                        val bmp = sp.pickFrame(a, sceneTimeProvider()) ?: return@Canvas
                        val img = bmp.asImageBitmap()
                        val drawAction: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = {
                            val topOff = (size.height * sp.offset).roundToInt()
                            drawImage(
                                image = img,
                                dstOffset = IntOffset(0, topOff),
                                dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                                colorFilter = cf,
                            )
                        }
                        if (a.left) scale(scaleX = -1f, scaleY = 1f) { drawAction() }
                        else drawAction()
                    }
                }
            } else if (worker != null) {
                val bytes = castLoader.riveBytes[a.key]
                if (bytes != null) {
                    RiveActorNode(
                        worker = worker,
                        actor = a,
                        bytes = bytes,
                        paused = paused || !visible,
                        modifier = boxMod.graphicsLayer {
                            // Subtle brightening when actor fades to ghost outline (`requisiten.js`)
                            if (a.ghost > 0.01f) alpha = finalAlpha
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RiveActorNode(
    worker: app.rive.core.CommandQueue,
    actor: ActorState,
    bytes: ByteArray,
    paused: Boolean,
    modifier: Modifier,
) {
    val fileRes = rememberRiveFile(remember(bytes) { RiveFileSource.Bytes(bytes) }, worker)
    when (fileRes) {
        is app.rive.Result.Loading -> Unit
        is app.rive.Result.Error -> LaunchedEffect(actor.key) {
            Log.w("Film", "Rive load error for ${actor.key}: ${fileRes.throwable}")
        }
        is app.rive.Result.Success -> {
            val f = fileRes.value
            val board = rememberArtboard(f, "${actor.info.id.uppercase()} 3q")
            val machine = rememberStateMachine(board, "Character")
            val vm = rememberViewModelInstance(f, ViewModelSource.DefaultForArtboard(board).defaultInstance())

            LaunchedEffect(vm, actor.talking) { runCatching { vm.setBoolean("talking", actor.talking) } }
            LaunchedEffect(vm, actor.walking) { runCatching { vm.setBoolean("walking", actor.walking) } }
            LaunchedEffect(vm, actor.running) { runCatching { vm.setBoolean("running", actor.running) } }
            LaunchedEffect(vm, actor.left) { runCatching { vm.setBoolean("facingLeft", actor.left) } }
            LaunchedEffect(vm, actor.sit) { runCatching { vm.setBoolean("sitting", actor.sit) } }
            LaunchedEffect(vm, actor.holding) { runCatching { vm.setBoolean("holding", actor.holding) } }
            LaunchedEffect(vm, actor.face) { runCatching { vm.setEnum("face", actor.face) } }
            LaunchedEffect(vm, actor.triggerSeq) {
                if (actor.triggerSeq > 0 && actor.triggerName.isNotEmpty()) {
                    runCatching { vm.fireTrigger(actor.triggerName) }
                }
            }

            Rive(
                file = f,
                modifier = modifier,
                playing = !paused,
                artboard = board,
                stateMachine = machine,
                viewModelInstance = vm,
                fit = Fit.Contain(app.rive.Alignment.BottomCenter),
            )
        }
    }
}
