package com.deutschklinik.app.feature.film

import com.deutschklinik.app.net.AppJson
import com.dokar.quickjs.QuickJs
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.Executors

/** Strips ES module syntax (`import ...`, `export ...`) so website JS modules evaluate cleanly in QuickJS scripts. */
object JsModuleStripper {
    private val IMPORT_LINE = Regex("""(?m)^\s*import\s+(?:[\s\S]*?\s+from\s+)?['"][^'"]+['"]\s*;?\s*$""")
    private val EXPORT_DECL = Regex("""(?m)^(\s*)export\s+(default\s+)?(async\s+function|function|const|let|var|class)\b""")
    private val EXPORT_LIST = Regex("""(?m)^\s*export\s*\{[^}]*\}\s*;?\s*$""")

    fun strip(source: String): String = source
        .replace(IMPORT_LINE, "")
        .replace(EXPORT_DECL, "$1$3")
        .replace(EXPORT_LIST, "")
}

/**
 * Single-thread QuickJS engine for recording website Canvas 2D drawing modules (`a1/drawing.js`, `a2/drawing.js`,
 * `dorf/village.js`, `buehne/detailbilder.js`) into [RecordedFrame] command lists replayed by [CanvasReplay].
 */
class JsCanvasEngine(private val asset: (String) -> String) {
    private val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(null, r, "film-canvas", 8L * 1024 * 1024) }.asCoroutineDispatcher()
    private val lock = Mutex()
    private var js: QuickJs? = null

    suspend fun start(
        villageJs: String? = null,
        a1DrawingJs: String? = null,
        a2OpaHandsJs: String? = null,
        a2DrawingJs: String? = null,
        detailBilderJs: String? = null,
        useBakedVillage: Boolean = false,
        reducedMotion: Boolean = false,
    ) = lock.withLock {
        withContext(dispatcher) {
            val q = QuickJs.create(dispatcher)
            try {
                q.memoryLimit = 128L * 1024 * 1024
                q.maxStackSize = 4L * 1024 * 1024
                q.run(asset("js/canvas-recorder.js"), "canvas-recorder")
                q.run("globalThis.__DK_REDUCED = $reducedMotion; globalThis.__DK_USE_BAKED_VILLAGE = $useBakedVillage;", "opts")
                if (useBakedVillage) {
                    q.run("const createVillage = globalThis.__DK_HYBRID_CREATE_VILLAGE;", "hybrid-village")
                } else if (villageJs != null) {
                    q.run(JsModuleStripper.strip(villageJs), "village")
                }
                if (a1DrawingJs != null) q.run(JsModuleStripper.strip(a1DrawingJs), "a1-drawing")
                if (a2OpaHandsJs != null) q.run(JsModuleStripper.strip(a2OpaHandsJs), "a2-opa-hands")
                if (a2DrawingJs != null) q.run(JsModuleStripper.strip(a2DrawingJs), "a2-drawing")
                if (detailBilderJs != null) q.run(JsModuleStripper.strip(detailBilderJs), "detailbilder")
                js?.close()
                js = q
            } catch (e: Throwable) {
                q.close()
                throw e
            }
        }
    }

    suspend fun initA1Stage(filmJson: String, sceneJson: String?, widthCss: Int, heightCss: Int, dpr: Float) = use { q ->
        q.run("globalThis.__DK_INIT_CANVASES($widthCss, $heightCss, $dpr);", "init-cv")
        q.run("globalThis.__DK_STAGE = a1Stage(JSON.parse(${JsonPrimitive(filmJson).script()}), globalThis.__DK_BG, globalThis.__DK_FG);", "a1-stage")
        if (!sceneJson.isNullOrBlank()) q.run("prepareArt(JSON.parse(${JsonPrimitive(sceneJson).script()}));", "prep-art")
        q.run("globalThis.__DK_STAGE.size($widthCss, $heightCss, $dpr);", "size")
    }

    suspend fun initA2Stage(filmJson: String, sceneJson: String?, widthCss: Int, heightCss: Int, dpr: Float) = use { q ->
        q.run("globalThis.__DK_INIT_CANVASES($widthCss, $heightCss, $dpr);", "init-cv")
        q.run("globalThis.__DK_STAGE = a2Stage(JSON.parse(${JsonPrimitive(filmJson).script()}), globalThis.__DK_BG, globalThis.__DK_FG);", "a2-stage")
        if (!sceneJson.isNullOrBlank()) q.run("prepareArt(JSON.parse(${JsonPrimitive(sceneJson).script()}));", "prep-art")
        q.run("globalThis.__DK_STAGE.size($widthCss, $heightCss, $dpr);", "size")
    }

    suspend fun stepStage(camX: Float, camZ: Float, ty: Float, t: Float, dt: Float, stateJson: String? = null): RecordedFrame = use { q ->
        val stArg = if (stateJson.isNullOrBlank()) "null" else JsonPrimitive(stateJson).script()
        val raw = q.text("globalThis.__DK_STEP_STAGE($camX, $camZ, $ty, $t, $dt, $stArg)")
        AppJson.decodeFromString(RecordedFrame.serializer(), raw)
    }

    suspend fun drawDetail(kind: String, lineId: String, progress: Float, words: String, textsJson: String?): String = use { q ->
        val tArg = if (textsJson.isNullOrBlank()) "null" else JsonPrimitive(textsJson).script()
        q.text("globalThis.__DK_DRAW_DETAIL(${JsonPrimitive(kind).script()}, ${JsonPrimitive(lineId).script()}, $progress, ${JsonPrimitive(words).script()}, $tArg)")
    }

    /** Evaluates an arbitrary synthetic drawing snippet (used by tests) against `__DK_BG`. */
    suspend fun recordCustom(widthCss: Int, heightCss: Int, dpr: Float, script: String): RecordedFrame = use { q ->
        q.run("globalThis.__DK_INIT_CANVASES($widthCss, $heightCss, $dpr);", "init-custom")
        q.run("const bg = globalThis.__DK_BG, fg = globalThis.__DK_FG, c = bg.getContext('2d');\n$script", "custom")
        AppJson.decodeFromString(RecordedFrame.serializer(), q.text("globalThis.__DK_COLLECT_FRAME()"))
    }

    suspend fun close() = lock.withLock {
        withContext(dispatcher) { js?.close(); js = null }
    }

    private suspend fun <T> use(block: suspend (QuickJs) -> T): T = lock.withLock {
        withContext(dispatcher) {
            val q = js ?: error("JsCanvasEngine not started")
            block(q)
        }
    }

    private suspend fun QuickJs.run(code: String, name: String) { evaluate<Any?>("$code\n;undefined;", "$name.js", false) }
    private suspend fun QuickJs.text(code: String): String = evaluate<Any?>(code, "app.js", false) as? String ?: ""

    private fun JsonPrimitive.script(): String = toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
}
