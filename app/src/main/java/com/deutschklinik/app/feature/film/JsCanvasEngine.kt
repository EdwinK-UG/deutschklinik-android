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
        tiereJs: String? = null,
        bilderJs: String? = null,
        bewegungJs: String? = null,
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
                if (a1DrawingJs != null) {
                    q.run(
                        "(function(){ ${JsModuleStripper.strip(a1DrawingJs)}\n" +
                            "globalThis.__dk_a1_prepareArt = typeof prepareArt === 'function' ? prepareArt : null;\n" +
                            "if (typeof a1Stage === 'function') globalThis.a1Stage = a1Stage;\n" +
                            "if (typeof a1Art === 'function') globalThis.a1Art = a1Art;\n" +
                            "if (typeof a1Shop === 'function') globalThis.a1Shop = a1Shop;\n" +
                            "if (typeof a1Outdoor === 'function') globalThis.a1Outdoor = a1Outdoor;\n" +
                            "if (typeof a1Garland === 'function') globalThis.a1Garland = a1Garland;\n" +
                            "if (typeof a1Art30 === 'function') globalThis.a1Art30 = a1Art30;\n" +
                            "})();",
                        "a1-drawing",
                    )
                }
                if (a2OpaHandsJs != null) {
                    q.run(
                        "(function(){ ${JsModuleStripper.strip(a2OpaHandsJs)}\n" +
                            "if (typeof opaHands !== 'undefined') globalThis.opaHands = opaHands;\n" +
                            "})();",
                        "a2-opa-hands",
                    )
                }
                if (a2DrawingJs != null) {
                    q.run(
                        "(function(){ ${JsModuleStripper.strip(a2DrawingJs)}\n" +
                            "globalThis.__dk_a2_prepareArt = typeof prepareArt === 'function' ? prepareArt : null;\n" +
                            "if (typeof a2Stage === 'function') globalThis.a2Stage = a2Stage;\n" +
                            "})();",
                        "a2-drawing",
                    )
                }
                if (a1DrawingJs != null || a2DrawingJs != null) {
                    q.run(
                        "globalThis.prepareArt = function(s){ " +
                            "if (globalThis.__dk_a1_prepareArt) globalThis.__dk_a1_prepareArt(s); " +
                            "if (globalThis.__dk_a2_prepareArt) globalThis.__dk_a2_prepareArt(s); " +
                            "};",
                        "prepare-art-dispatch",
                    )
                }
                if (detailBilderJs != null) {
                    q.run(
                        "(function(){ ${JsModuleStripper.strip(detailBilderJs)}\n" +
                            "if (typeof paint === 'function') globalThis.paint = paint;\n" +
                            "})();",
                        "detailbilder",
                    )
                }
                if (tiereJs != null) {
                    // Wrap tiere.js in its own scope so its `const TAU` / `const CASE` don't collide with other scripts.
                    q.run("globalThis.THINGS = (function(){ const baked = { M:()=>null, animal:()=>false, birds:()=>false, pack:()=>false, thing:()=>false }; ${JsModuleStripper.strip(tiereJs)}; return typeof THINGS !== 'undefined' ? THINGS : {}; })();", "tiere")
                }
                if (bilderJs != null) {
                    q.run("(function(){ ${JsModuleStripper.strip(bilderJs)}; if (typeof BILDER !== 'undefined') globalThis.BILDER = BILDER; if (typeof ICONS !== 'undefined') globalThis.ICONS = ICONS; })();", "bilder")
                }
                if (bewegungJs != null) {
                    q.run("(function(){ ${JsModuleStripper.strip(bewegungJs)}; if (typeof drawAnimated === 'function') globalThis.drawAnimated = drawAnimated; })();", "bewegung")
                }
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

    suspend fun resizeStage(widthCss: Int, heightCss: Int, dpr: Float) = use { q ->
        q.run("if (globalThis.__DK_STAGE) { globalThis.__DK_STAGE.size($widthCss, $heightCss, $dpr); }", "resize")
    }

    suspend fun stepStage(
        camX: Float,
        camZ: Float,
        ty: Float,
        t: Float,
        dt: Float,
        stateJson: String? = null,
        actorsJson: String? = null,
    ): RecordedFrame = use { q ->
        val stArg = if (stateJson.isNullOrBlank()) "null" else JsonPrimitive(stateJson).script()
        val acArg = if (actorsJson.isNullOrBlank()) "null" else JsonPrimitive(actorsJson).script()
        val raw = q.text("globalThis.__DK_STEP_STAGE($camX, $camZ, $ty, $t, $dt, $stArg, $acArg)")
        AppJson.decodeFromString(RecordedFrame.serializer(), raw)
    }

    suspend fun drawDetail(kind: String, lineId: String, progress: Float, words: String, textsJson: String?): String = use { q ->
        val tArg = if (textsJson.isNullOrBlank()) "null" else JsonPrimitive(textsJson).script()
        q.text("globalThis.__DK_DRAW_DETAIL(${JsonPrimitive(kind).script()}, ${JsonPrimitive(lineId).script()}, $progress, ${JsonPrimitive(words).script()}, $tArg)")
    }

    suspend fun drawBild(name: String, t: Float): String = use { q ->
        q.text("globalThis.__DK_DRAW_BILD(${JsonPrimitive(name).script()}, $t)")
    }

    suspend fun drawIcon(name: String): String = use { q ->
        q.text("globalThis.__DK_DRAW_ICON(${JsonPrimitive(name).script()})")
    }

    suspend fun drawThing(kind: String, s: Float): String = use { q ->
        q.text("globalThis.__DK_DRAW_THING(${JsonPrimitive(kind).script()}, $s)")
    }

    suspend fun drawAnimated(propJson: String, z: Float, age: Float, reduced: Boolean): String = use { q ->
        q.text("globalThis.__DK_DRAW_ANIMATED(${JsonPrimitive(propJson).script()}, $z, $age, $reduced)")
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
