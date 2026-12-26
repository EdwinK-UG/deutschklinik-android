package com.deutschklinik.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.deutschklinik.app.feature.film.CanvasReplay
import com.deutschklinik.app.feature.film.JsCanvasEngine
import com.deutschklinik.app.feature.film.JsModuleStripper
import com.deutschklinik.app.net.Http
import com.deutschklinik.app.state.AppConfig
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Tests the QuickJS Canvas 2D recorder + Android [CanvasReplay] and benchmarks live A1 Chapter 1 (`a1/drawing.js`)
 * speed on the emulator (Order of Work 3c). Live scripts stay in memory only and are never saved to the repo.
 */
class JsCanvasBenchmarkTest {
    private fun asset(path: String): String =
        InstrumentationRegistry.getInstrumentation().targetContext.assets.open(path).bufferedReader().use { it.readText() }

    @Test
    fun syntheticCanvasPrimitivesRenderCorrectly() = runBlocking {
        val engine = JsCanvasEngine(::asset)
        val replay = CanvasReplay()
        try {
            engine.start()
            val frame = engine.recordCustom(
                widthCss = 320,
                heightCss = 200,
                dpr = 1f,
                script = """
                    const off = document.createElement('canvas');
                    off.width = 80; off.height = 80;
                    const oc = off.getContext('2d');
                    oc.fillStyle = '#2563ebcc';
                    oc.beginPath(); oc.roundRect(4, 4, 72, 72, 12); oc.fill();

                    const grad = c.createLinearGradient(0, 0, 320, 0);
                    grad.addColorStop(0, '#fff3d4'); grad.addColorStop(1, '#d8eee1');
                    c.fillStyle = grad; c.fillRect(0, 0, 320, 200);

                    c.drawImage(off, 10, 10, 80, 80);

                    c.fillStyle = '#c35452';
                    c.beginPath(); c.ellipse(200, 100, 40, 25, 0.2, 0, Math.PI * 2); c.fill();

                    c.strokeStyle = '#173c43'; c.lineWidth = 4; c.lineCap = 'round';
                    c.beginPath(); c.moveTo(100, 160); c.bezierCurveTo(140, 120, 180, 190, 260, 150); c.stroke();

                    c.fillStyle = '#173c43'; c.font = 'bold 20px sans-serif';
                    c.textAlign = 'center'; c.textBaseline = 'middle';
                    c.fillText('Testwort im Bild', 160, 40, 120);
                """.trimIndent(),
            )
            val bmp = Bitmap.createBitmap(320, 200, Bitmap.Config.ARGB_8888)
            replay.updateOffscreens(frame.offscreens)
            replay.replay(Canvas(bmp), frame.bg)

            // Check offscreen rounded rect rendered at (45, 45) (bluish)
            val offPx = bmp.getPixel(45, 45)
            assertTrue("offscreen blue channel expected > 150, got ${Color.blue(offPx)}", Color.blue(offPx) > 150)
            // Check red ellipse at (200, 100)
            val ellPx = bmp.getPixel(200, 100)
            assertTrue("ellipse red channel expected > 160, got ${Color.red(ellPx)}", Color.red(ellPx) > 160)
            // Check gradient background at (300, 190) is non-transparent
            assertNotEquals(Color.TRANSPARENT, bmp.getPixel(300, 190))
            bmp.recycle()
        } finally {
            replay.release()
            engine.close()
        }
    }

    @Test
    fun measureA1Chapter1SpeedOnEmulator() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val http = Http(ctx.cacheDir)
        val villageJs = http.getText("${AppConfig.SITE}/grammatik/dorf/village.js")
        val catalogJs = http.getText("${AppConfig.SITE}/grammatik/a1/catalog.js")
        val drawingJs = http.getText("${AppConfig.SITE}/grammatik/a1/drawing.js")

        // Extract A1_FILMS["1"] metadata dynamically from catalog.js
        val film1Json = run {
            val q = com.dokar.quickjs.QuickJs.create(kotlinx.coroutines.Dispatchers.Default)
            try {
                q.evaluate<Any?>(JsModuleStripper.strip(catalogJs) + "\nJSON.stringify(A1_FILMS['1']);", "cat.js", false) as String
            } finally { q.close() }
        }
        assertTrue(film1Json.contains("photobooths"))

        val wCss = 360; val hCss = 225; val dpr = 2f
        val bmpW = (wCss * dpr).toInt(); val bmpH = (hCss * dpr).toInt()
        val camZ = (wCss / 5.2f)

        suspend fun runMode(label: String, useBakedVillage: Boolean, saveShot: Boolean) {
            val engine = JsCanvasEngine(::asset)
            val replay = CanvasReplay()
            val bgBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val fgBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val bgCanvas = Canvas(bgBmp)
            val fgCanvas = Canvas(fgBmp)
            try {
                val tStart = System.nanoTime()
                engine.start(villageJs = if (useBakedVillage) null else villageJs, a1DrawingJs = drawingJs, useBakedVillage = useBakedVillage)
                engine.initA1Stage(film1Json, """{"world":"photobooths","practice":[0,0,0,0,0,0,0,0,0,0],"setStart":{"focus":"","mode":"film"}}""", wCss, hCss, dpr)
                val initMs = (System.nanoTime() - tStart) / 1_000_000.0

                val tCold = System.nanoTime()
                val coldFrame = engine.stepStage(0f, camZ, 0f, 0f, 0.033f)
                val coldRecordMs = (System.nanoTime() - tCold) / 1_000_000.0
                val tColdR = System.nanoTime()
                bgBmp.eraseColor(Color.TRANSPARENT); fgBmp.eraseColor(Color.TRANSPARENT)
                replay.updateOffscreens(coldFrame.offscreens)
                replay.replay(bgCanvas, coldFrame.bg)
                replay.replay(fgCanvas, coldFrame.fg)
                val coldReplayMs = (System.nanoTime() - tColdR) / 1_000_000.0

                // 5 warm-up frames
                for (i in 1..5) {
                    val f = engine.stepStage(0f, camZ, 0f, i * 0.033f, 0.033f)
                    replay.updateOffscreens(f.offscreens)
                    replay.replay(bgCanvas, f.bg)
                    replay.replay(fgCanvas, f.fg)
                }

                // 30 timed frames
                val recTimes = DoubleArray(30)
                val repTimes = DoubleArray(30)
                var bgOps = 0; var fgOps = 0
                for (i in 0 until 30) {
                    val t = (i + 6) * 0.033f
                    val t0 = System.nanoTime()
                    val f = engine.stepStage(0f, camZ, 0f, t, 0.033f)
                    val t1 = System.nanoTime()
                    bgBmp.eraseColor(Color.TRANSPARENT); fgBmp.eraseColor(Color.TRANSPARENT)
                    replay.updateOffscreens(f.offscreens)
                    replay.replay(bgCanvas, f.bg)
                    replay.replay(fgCanvas, f.fg)
                    val t2 = System.nanoTime()
                    recTimes[i] = (t1 - t0) / 1_000_000.0
                    repTimes[i] = (t2 - t1) / 1_000_000.0
                    bgOps = f.bg.count { it == '\n' } + 1
                    fgOps = f.fg.count { it == '\n' } + 1
                }
                recTimes.sort(); repTimes.sort()
                val recMean = recTimes.average(); val recP95 = recTimes[28]
                val repMean = repTimes.average(); val repP95 = repTimes[28]
                Log.i(
                    "DKBENCH",
                    "$label | init=%.1fms coldRec=%.1fms coldRep=%.1fms | warmRec mean=%.2fms p95=%.2fms | warmRep mean=%.2fms p95=%.2fms | total=%.2fms | ops bg=%d fg=%d".format(
                        initMs, coldRecordMs, coldReplayMs, recMean, recP95, repMean, repP95, recMean + repMean, bgOps, fgOps
                    )
                )
                if (saveShot) {
                    bgCanvas.drawBitmap(fgBmp, 0f, 0f, null)
                    val dir = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
                    File(dir, "a1-ch1-bench.png").outputStream().use { bgBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                assertTrue("expected non-empty drawing commands for $label", bgOps > 10)
            } finally {
                bgBmp.recycle()
                fgBmp.recycle()
                replay.release()
                engine.close()
            }
        }

        runMode("FULL_JS_VILLAGE", useBakedVillage = false, saveShot = true)
        runMode("BAKED_VILLAGE_HYBRID", useBakedVillage = true, saveShot = false)
    }

    @Test
    fun a1AndA2ModulesIsolateScopeAndClearRectPreservesLayer() = runBlocking {
        val engine = JsCanvasEngine(::asset)
        val replay = CanvasReplay()
        val bmp = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
        try {
            val fakeA1 = """
                let currentScene = { artText: {} };
                const artWord = (id) => currentScene.artText[id] || '';
                export function prepareArt(s) { currentScene = s; }
                export function a1Art(c) { return { box(x, y, w, h, col) { c.fillStyle = col; c.fillRect(x, y, w, h); } }; }
                export function a1Shop() {}
                export function a1Outdoor() {}
                export function a1Garland() {}
                export function a1Stage() { return { V: {}, size(){}, setCam(){}, draw(){} }; }
            """.trimIndent()
            val fakeOpa = "export const opaHands = { pickup: [], holding: [] };"
            val fakeA2 = """
                import { a1Art } from '../a1/drawing.js';
                import { opaHands } from './opa-hands.js';
                let sceneData = { artText: {} };
                const artWord = (k) => sceneData.artText[k] || '';
                export function prepareArt(s) { Object.assign(sceneData, s); }
                export function a2Stage(film, bg, fg) {
                  const V = { W: 120, H: 80, dpr: 1, cam: { x: 0, z: 20 }, gy: 60 };
                  return {
                    V,
                    size(W, H, dpr) { V.W = W; V.H = H; V.dpr = dpr; bg.width = W; bg.height = H; fg.width = W; fg.height = H; },
                    setCam(x, z) { V.cam.x = x; V.cam.z = z; },
                    draw() {
                      const bc = bg.getContext('2d'); bc.clearRect(0, 0, bg.width, bg.height);
                      a1Art(bc).box(0, 0, 120, 80, '#228844');
                      const fc = fg.getContext('2d'); fc.clearRect(0, 0, fg.width, fg.height);
                      if (artWord('ok') === 'yes' && opaHands) a1Art(fc).box(10, 10, 20, 20, '#3355cc');
                    }
                  };
                }
            """.trimIndent()
            val fakeDetails = "const artWord = 'detail';\nexport function paint() { return false; }"
            engine.start(
                a1DrawingJs = fakeA1,
                a2OpaHandsJs = fakeOpa,
                a2DrawingJs = fakeA2,
                detailBilderJs = fakeDetails,
                useBakedVillage = true,
            )
            engine.initA2Stage("""{"chapter":31}""", """{"artText":{"ok":"yes"}}""", 120, 80, 1f)
            val frame = engine.stepStage(0f, 20f, 0f, 0f, 0.016f)

            val canvas = Canvas(bmp)
            // Replay bg then fg onto same canvas without allowClear: fg's clearRect must NOT erase bg!
            replay.replay(canvas, frame.bg)
            replay.replay(canvas, frame.fg)
            val bgPx = bmp.getPixel(90, 50)
            assertTrue("expected green bg preserved after fg clearRect, got ${Color.green(bgPx)}", Color.green(bgPx) > 100 && Color.alpha(bgPx) == 255)
            val fgPx = bmp.getPixel(20, 20)
            assertTrue("expected blue fg box drawn using artWord, got ${Color.blue(fgPx)}", Color.blue(fgPx) > 150)
        } finally {
            bmp.recycle()
            replay.release()
            engine.close()
        }
    }
}
