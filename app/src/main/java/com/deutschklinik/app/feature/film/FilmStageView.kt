package com.deutschklinik.app.feature.film

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.feature.grammar.BackLink
import com.deutschklinik.app.feature.grammar.LessonWords
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkField
import com.deutschklinik.app.ui.DkShapeLg
import com.deutschklinik.app.ui.DkShapeMd
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Loading
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.grammar.Chapter
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Inline hero film section on a grammar chapter page, plus expandable Archived Films (`grammatik.js:mountHero`). */
@Composable
fun HeroFilmSection(
    chapter: Chapter,
    fallbackTitle: String,
    fallbackText: String,
    u: LessonWords,
    pauseSignal: Int = 0,
    onWillPlay: () -> Unit = {},
    onFocusHero: () -> Unit = {},
) {
    val g = LocalGraph.current
    val app = LocalApp.current
    val c = Dk.c
    var desc by remember(chapter.n) { mutableStateOf<FilmDescriptor?>(null) }
    var resolved by remember(chapter.n) { mutableStateOf(false) }

    LaunchedEffect(chapter.n, g.grammar.catalog) {
        desc = g.films.filmFor(chapter.n)
        resolved = true
    }

    val d = desc
    if (!resolved) {
        Box(
            Modifier.fillMaxWidth().height(240.dp).padding(bottom = 14.dp)
                .clip(DkShapeLg).background(c.cream).border(1.dp, c.creamLine, DkShapeLg),
            contentAlignment = Alignment.Center,
        ) {
            Loading(text = u("Lädt …"))
        }
        return
    }
    if (d == null) return

    val initialLang = remember(d.chapter, d.langs, g.account.helpLang, app.lang) {
        val want = if (d.langs.size > 1) g.account.helpLang else app.lang.code
        when {
            want in d.langs -> want
            "de" in d.langs -> "de"
            else -> d.langs.firstOrNull() ?: "en"
        }
    }

    val controller = remember(d.chapter, d.base, d.edition) {
        SceneController(g, d, initialLang)
    }
    LaunchedEffect(controller, onWillPlay, onFocusHero) {
        controller.onWillPlay = onWillPlay
        controller.onFocusHero = onFocusHero
    }
    LaunchedEffect(pauseSignal) {
        if (pauseSignal > 0 && !controller.paused && controller.mode != StageMode.Idle) {
            controller.updatePaused(true)
        }
    }
    DisposableEffect(controller) { onDispose { controller.dispose() } }

    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        FilmPlayerFrame(controller = controller, isStandalone = false)

        // Archived films beneath A1/A2 hero films (chapters 5 & 17 in 4 languages, and A1 earlier Watch)
        val archived = remember(chapter.n, g.grammar.catalog) { g.films.archivedFor(chapter.n, chapter) }
        if (archived.isNotEmpty()) {
            ArchivedFilmsBox(
                chapterNo = chapter.n,
                options = archived,
                u = u,
                onOpenArchived = {
                    if (!controller.paused && controller.mode != StageMode.Idle) controller.updatePaused(true)
                },
                onOpenWatch = {
                    if (!controller.paused && controller.mode != StageMode.Idle) controller.updatePaused(true)
                    app.open(Route.Watch(chapter.n))
                },
            )
        }
    }
}

/** Standalone full-page film route (`Route.Film(chapter)`). */
@Composable
fun FilmScreen(chapter: Int) {
    val g = LocalGraph.current
    val app = LocalApp.current
    var desc by remember(chapter) { mutableStateOf<FilmDescriptor?>(null) }
    var loaded by remember(chapter) { mutableStateOf(false) }

    LaunchedEffect(chapter) {
        g.grammar.ensureCatalog()
        desc = g.films.filmFor(chapter)
        loaded = true
    }

    if (!loaded) {
        Page(footer = false) { BackLink(false); Loading(text = tr("Loading film …", "Film wird geladen …")) }
        return
    }
    val d = desc
    if (d == null) {
        Page(footer = false) {
            BackLink(false)
            Spacer(Modifier.height(16.dp))
            Text(tr("This film is not available.", "Dieser Film ist nicht verfügbar."), color = Dk.c.mut, style = DkType.sub)
        }
        return
    }
    val initialLang = remember(d.langs, g.account.helpLang, app.lang) {
        val want = g.account.helpLang
        when {
            want in d.langs -> want
            "de" in d.langs -> "de"
            else -> d.langs.firstOrNull() ?: "en"
        }
    }
    val controller = remember(d.chapter, d.base, d.edition) { SceneController(g, d, initialLang) }
    DisposableEffect(controller) { onDispose { controller.dispose() } }

    Column(Modifier.fillMaxSize().background(Dk.c.bg)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BackLink(false)
            Spacer(Modifier.width(10.dp))
            Text(d.title, color = Dk.c.fg, style = DkType.fraunces(18f, FontWeight.SemiBold, 1.2f), maxLines = 1)
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            FilmPlayerFrame(controller = controller, isStandalone = true)
        }
    }
}

@Composable
private fun ArchivedFilmsBox(
    chapterNo: Int,
    options: List<ArchivedFilmOption>,
    u: LessonWords,
    onOpenArchived: () -> Unit,
    onOpenWatch: () -> Unit,
) {
    val g = LocalGraph.current
    val c = Dk.c
    var expanded by remember(chapterNo) { mutableStateOf(false) }
    var activeOpt by remember(chapterNo) { mutableStateOf<ArchivedFilmOption?>(null) }
    var activeDesc by remember(chapterNo) { mutableStateOf<FilmDescriptor?>(null) }

    LaunchedEffect(activeOpt) {
        val opt = activeOpt
        activeDesc = if (opt != null && !opt.isWatch) g.films.archivedFilmFor(chapterNo, opt) else null
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(DkShapeLg)
            .background(c.cream)
            .border(1.dp, c.creamLine, DkShapeLg)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clickable(role = Role.Button) {
                    expanded = !expanded
                    if (!expanded) { activeOpt = null; activeDesc = null }
                }
                .semantics { stateDescription = if (expanded) "open" else "closed" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LucideIcon(if (expanded) "chevron-down" else "chevron-right", size = 16.dp, tint = c.mut)
            Text(
                tr("Archived films", u("Archivierte Filme")),
                color = c.fg,
                style = DkType.inter(14.5f, FontWeight.SemiBold, 1.3f),
            )
        }
        if (expanded) {
            FlowRow(
                Modifier.padding(top = 8.dp, bottom = if (activeDesc != null) 10.dp else 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (opt in options) {
                    DkButton(
                        onClick = {
                            if (opt.isWatch) onOpenWatch()
                            else { onOpenArchived(); activeOpt = opt }
                        },
                        small = true,
                        kind = if (activeOpt?.id == opt.id) BtnKind.Primary else BtnKind.Secondary,
                        text = opt.label,
                    )
                }
            }
            val d = activeDesc
            val opt = activeOpt
            if (d != null && opt != null) {
                val archivedController = remember(d.chapter, d.base, opt.lang) {
                    SceneController(g, d, opt.lang ?: "de")
                }
                DisposableEffect(archivedController) { onDispose { archivedController.dispose() } }
                FilmPlayerFrame(controller = archivedController, isStandalone = false)
            }
        }
    }
}

/**
 * Shared frame driving the animation loop, lifecycle pause, fullscreen dialog, and responsive Watch / Practice layout.
 * Used both in production (`HeroFilmSection`, `FilmScreen`) and directly in instrumented tests (`ScenePlayerTest`).
 */
@Composable
fun FilmPlayerFrame(
    controller: SceneController,
    isStandalone: Boolean,
    modifier: Modifier = Modifier,
) {
    val lifecycle = LocalLifecycleOwner.current
    val screenH = LocalConfiguration.current.screenHeightDp.toFloat()
    val wide = LocalWide.current

    // Pause cleanly when leaving app or locking screen (`Order of Work 3e`)
    DisposableEffect(lifecycle, controller) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) controller.onAppBackgrounded()
        }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    // Run 60 Hz frame ticker on controller's own coroutine scope (draw-only invalidation, zero recomposition churn)
    DisposableEffect(controller) {
        controller.setTickerActive(true)
        onDispose { controller.setTickerActive(false) }
    }

    val frameHeight = if (isStandalone) null else {
        val desired = if (wide) max(480f, min(640f, screenH - 150f)) else max(412f, min(520f, screenH - 212f))
        desired.dp
    }

    if (controller.fullscreen) {
        // Placeholder keeps scroll position while fullscreen dialog hosts the single active player surface
        Box(modifier.fillMaxWidth().then(if (frameHeight != null) Modifier.height(frameHeight) else Modifier.fillMaxHeight()))
        Dialog(
            onDismissRequest = { controller.fullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            Box(Modifier.fillMaxSize().background(Dk.c.bg).systemBarsPadding()) {
                ScenePlayerContent(controller = controller, isFullscreen = true, modifier = Modifier.fillMaxSize())
            }
        }
    } else {
        val shape = RoundedCornerShape(if (wide) 20.dp else 16.dp)
        Box(
            modifier
                .fillMaxWidth()
                .then(if (frameHeight != null) Modifier.height(frameHeight) else Modifier.fillMaxHeight())
                .clip(shape)
                .background(Dk.c.bg)
                .border(1.dp, Dk.c.line, shape)
        ) {
            ScenePlayerContent(controller = controller, isFullscreen = false, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun ScenePlayerContent(
    controller: SceneController,
    isFullscreen: Boolean,
    modifier: Modifier = Modifier,
) {
    val inPractice = controller.mode == StageMode.Practice
    BoxWithConstraints(modifier) {
        val totalW = maxWidth.value
        val totalH = maxHeight.value
        val sideBySide = inPractice && (totalW >= 700f || (totalH > 0f && totalW / totalH >= 1.5f))

        if (sideBySide) {
            Row(Modifier.fillMaxSize().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                StageCanvasBox(
                    controller = controller,
                    isFullscreen = isFullscreen,
                    modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(20.dp)),
                )
                PracticeDockPanel(
                    controller = controller,
                    modifier = Modifier.width(min(440f, max(340f, totalW * 0.44f)).dp).fillMaxHeight(),
                )
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                val stageWeight = if (inPractice) 0.46f else 1f
                StageCanvasBox(
                    controller = controller,
                    isFullscreen = isFullscreen,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (inPractice) Modifier.weight(stageWeight) else Modifier.weight(1f)),
                )
                if (!controller.startVisible) {
                    if (inPractice) {
                        PracticeDockPanel(
                            controller = controller,
                            modifier = Modifier.fillMaxWidth().weight(1f - stageWeight),
                        )
                    } else {
                        WatchPanel(controller = controller, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun StageCanvasBox(
    controller: SceneController,
    isFullscreen: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val isJsStage = controller.desc.kind == FilmKind.A1 || controller.desc.kind == FilmKind.A2
    val replay = remember(controller) { CanvasReplay() }
    val sepiaTint = if (controller.propsFx.tintTone == "sepia") controller.propsFx.tint else 0f

    BoxWithConstraints(
        modifier
            .background(Color(0xFFB98A5C))
            .clip(RoundedCornerShape(0.dp))
    ) {
        val wDp = maxWidth.value.coerceAtLeast(1f)
        val hDp = maxHeight.value.coerceAtLeast(1f)
        val dpr = density.density.coerceIn(1f, 2f)
        LaunchedEffect(wDp, hDp, dpr) { controller.updateStageSize(wDp, hDp, dpr) }

        val camX = controller.effectiveCamX()
        val camZ = controller.effectiveCamZ()
        val ty = controller.effectiveTy()
        val gy = controller.groundY()

        // 1. Background + propsb + fxb (`z = 0..4`)
        Canvas(Modifier.fillMaxSize()) {
            // Read frameTick inside Draw phase only (never in composition)
            val _t = controller.frameTick
            val sceneT = controller.sceneTime
            val jsFrame = controller.jsFrame
            val nc = drawContext.canvas.nativeCanvas
            val wPx = size.width; val hPx = size.height
            val canvasDpr = wPx / wDp
            val zPx = camZ * canvasDpr
            val view = SetView(wPx, hPx, zPx, camX, ty, sceneT, canvasDpr)

            if (isJsStage && jsFrame != null) {
                val onVillage: (AndroidCanvas, String, Float, Float, Float, Float) -> Unit = { c, layer, vx, vz, _, vt ->
                    val dorf = controller.assets.manifest("sets/dorf")
                    if (dorf != null) {
                        val vView = SetView(wDp * controller.dpr, hDp * controller.dpr, vz * controller.dpr, vx, ty, vt, controller.dpr)
                        controller.setRenderer.drawSet(c, dorf, vView, controller.setState, layer)
                    }
                }
                replay.updateOffscreens(jsFrame.offscreens, onVillage)
                nc.save()
                val scaleToCanvas = canvasDpr / controller.dpr
                if (scaleToCanvas != 1f) nc.scale(scaleToCanvas, scaleToCanvas)
                replay.replay(nc, jsFrame.bg, onVillage)
                nc.restore()
            } else {
                val m = controller.assets.manifest("sets/${controller.activeSet}")
                if (m == null || !controller.setRenderer.drawSet(nc, m, view, controller.setState, "back")) {
                    controller.setRenderer.drawFallbackBackdrop(nc, wPx, hPx, zPx, ty)
                } else {
                    controller.setRenderer.drawSignWords(nc, m, view, controller.setState)
                }
            }
            controller.propsFx.drawBackProps(nc, controller.actors, controller.activeSet, controller.setState, camX, camZ, gy, wDp, sceneT, canvasDpr)
            controller.propsFx.drawFxLayer(nc, backHalf = true, controller.actors, controller.activeSet, controller.setState, camX, camZ, gy, wDp, sceneT, canvasDpr)
        }

        // 2. People (`z = 5`: Rive 2D + Sprite actors)
        ScenePeopleLayer(
            actors = controller.actorList,
            castLoader = controller.castLoader,
            setRenderer = controller.setRenderer,
            setName = controller.activeSet,
            setState = controller.setState,
            jsLayouts = controller.jsLayouts,
            camX = camX,
            camZ = camZ,
            gy = gy,
            stageW = wDp,
            sceneTimeProvider = { controller.sceneTime },
            frameTickProvider = { controller.frameTick },
            paused = controller.paused,
            sepiaTint = sepiaTint,
        )

        // 3. FX front + Set front + Props front + Rain/Tint/Dim (`z = 15..22`)
        Canvas(Modifier.fillMaxSize()) {
            val _t = controller.frameTick
            val sceneT = controller.sceneTime
            val jsFrame = controller.jsFrame
            val nc = drawContext.canvas.nativeCanvas
            val wPx = size.width; val hPx = size.height
            val canvasDpr = wPx / wDp
            val zPx = camZ * canvasDpr
            val view = SetView(wPx, hPx, zPx, camX, ty, sceneT, canvasDpr)

            controller.propsFx.drawFxLayer(nc, backHalf = false, controller.actors, controller.activeSet, controller.setState, camX, camZ, gy, wDp, sceneT, canvasDpr)
            if (isJsStage && jsFrame != null && jsFrame.fg.isNotEmpty()) {
                val onVillage: (AndroidCanvas, String, Float, Float, Float, Float) -> Unit = { c, layer, vx, vz, _, vt ->
                    val dorf = controller.assets.manifest("sets/dorf")
                    if (dorf != null) {
                        val vView = SetView(wDp * controller.dpr, hDp * controller.dpr, vz * controller.dpr, vx, ty, vt, controller.dpr)
                        controller.setRenderer.drawSet(c, dorf, vView, controller.setState, layer)
                    }
                }
                nc.save()
                val scaleToCanvas = canvasDpr / controller.dpr
                if (scaleToCanvas != 1f) nc.scale(scaleToCanvas, scaleToCanvas)
                replay.replay(nc, jsFrame.fg, onVillage)
                nc.restore()
            } else {
                val m = controller.assets.manifest("sets/${controller.activeSet}")
                if (m != null) controller.setRenderer.drawSet(nc, m, view, controller.setState, "front")
            }
            controller.propsFx.drawFrontProps(nc, controller.actors, controller.activeSet, controller.setState, camX, camZ, gy, wDp, hDp, sceneT, canvasDpr)
            if (sepiaTint > 0.01f) {
                val p = Paint().apply { color = AndroidColor.argb((sepiaTint * 52f).roundToInt().coerceIn(0, 255), 165, 116, 63) }
                nc.drawRect(0f, 0f, wPx, hPx, p)
            }
        }

        // 4. Spotlight (`z = 25`, Offscreen DstOut)
        SpotlightLayer(controller = controller)

        // 5. Silent clip overlay (`z = 26`)
        FilmClipLayer(clip = controller.activeClip, sceneTimeProvider = { controller.sceneTime }, paused = controller.paused)

        // 6. Bottom detail visualCue card (`z = 28`, e.g. Pilot Ch 94)
        if (controller.detailOps.isNotEmpty()) {
            DetailCardOverlay(
                ops = controller.detailOps,
                stageW = wDp,
                stageH = hDp,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // 7. Bubble, Chalkboard, Vowel Wheel, Article Lamps, Merksatz (`z = 30..32`)
        val occupied = controller.occupiedRects()
        val bubbleAnchor = controller.bubble.who?.let { controller.actors[it] }?.takeIf { it.show }?.let { controller.bodyRect(it) }
        SceneBubbleOverlay(
            bubble = controller.bubble,
            assets = controller.assets,
            anchor = bubbleAnchor,
            occupied = occupied,
            stageW = wDp,
            stageH = hDp,
            roomy = controller.desc.roomy,
            cases = controller.desc.cases,
            inPractice = controller.mode == StageMode.Practice,
            lang = controller.lang,
            sceneTimeProvider = { controller.sceneTime },
            frameTickProvider = { controller.frameTick },
            onOverChanged = { controller.overBubble = it },
        )
        SceneBoardOverlay(
            active = controller.board,
            assets = controller.assets,
            occupied = occupied,
            actorTopY = controller.minVisibleActorTopY(),
            stageW = wDp,
            stageH = hDp,
            roomy = controller.desc.roomy,
            details = controller.desc.details,
            corner = controller.desc.corner,
            cases = controller.desc.cases,
            lang = controller.lang,
            sceneTimeProvider = { controller.sceneTime },
            frameTickProvider = { controller.frameTick },
            onOverChanged = { controller.overBoard = it },
        )
        controller.vowelWheel?.let { VowelWheelOverlay(it, Modifier.align(Alignment.TopCenter)) }
        if (controller.articleLamps.isNotEmpty()) ArticleLampsOverlay(controller.articleLamps, Modifier.align(Alignment.TopCenter))
        controller.merkCard?.let { (t, body) -> MerkCardOverlay(t, body, Modifier.align(Alignment.BottomCenter)) }

        // 8. Corner buttons (`z = 32`): CC, Sound, Fullscreen/Close
        Row(
            Modifier.align(Alignment.TopEnd).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CornerPillButton(
                label = SceneUi.t(controller.lang, if (controller.ccEnabled) "subOff" else "subOn"),
                active = controller.ccEnabled,
                onClick = { controller.toggleCc() },
            ) {
                Text(
                    "CC",
                    color = if (controller.ccEnabled) Dk.c.fg else Dk.c.mut,
                    style = DkType.inter(12f, FontWeight.ExtraBold, 1f),
                    textDecoration = if (controller.ccEnabled) TextDecoration.Underline else TextDecoration.None,
                )
            }
            CornerCircleButton(
                icon = if (controller.muted) "volume-x" else "volume-2",
                label = SceneUi.t(controller.lang, if (controller.muted) "soundOff" else "soundOn"),
                onClick = { controller.toggleMute() },
            )
            CornerCircleButton(
                icon = if (isFullscreen) "minimize-2" else "maximize-2",
                label = SceneUi.t(controller.lang, if (isFullscreen) "close" else "full"),
                onClick = { controller.fullscreen = !controller.fullscreen },
            )
        }

        // 9. Start Overlay (`#start`, hidden while `#nofig` is showing)
        if (controller.startVisible && !controller.castLoader.noFigVisible) {
            StageModalBox {
                Text(
                    controller.startTitle.ifEmpty { controller.desc.title },
                    Modifier.semantics { heading() },
                    color = Dk.c.fg,
                    style = DkType.fraunces(if (wDp >= 480f) 22f else 18f, FontWeight.Medium, 1.2f),
                    textAlign = TextAlign.Center,
                )
                if (wDp >= 480f && controller.startText.isNotEmpty()) {
                    Text(controller.startText, color = Dk.c.mut, style = DkType.inter(14f, line = 1.4f), textAlign = TextAlign.Center)
                }
                if (controller.loadError != null) {
                    Text(controller.loadError!!, color = Dk.c.mut, style = DkType.inter(13.5f, line = 1.4f), textAlign = TextAlign.Center)
                    DkButton({ controller.load() }, small = true, icon = "rotate-ccw", text = SceneUi.t(controller.lang, "again"))
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DkButton(
                            onClick = { controller.startWatchFromOverlay() },
                            kind = BtnKind.Primary,
                            small = true,
                            enabled = controller.startReady,
                            text = SceneUi.t(controller.lang, "watch"),
                        )
                        if (controller.sceneData?.practice?.isNotEmpty() == true) {
                            DkButton(
                                onClick = { controller.startPracticeFromOverlay() },
                                small = true,
                                enabled = controller.startReady,
                                text = SceneUi.t(controller.lang, "play"),
                            )
                        }
                    }
                    if (!controller.startReady) {
                        Text(SceneUi.t(controller.lang, "loading"), color = Dk.c.mut, style = DkType.inter(12.5f))
                    }
                }
            }
        }

        // 10. `#nofig` character loading failure overlay (`Order of Work 3d`)
        if (controller.castLoader.noFigVisible) {
            StageModalBox {
                Text(SceneUi.t(controller.lang, "noFig"), color = Dk.c.fg, style = DkType.inter(15f, line = 1.4f), textAlign = TextAlign.Center)
                DkButton(
                    onClick = { controller.castLoader.retryNeeded() },
                    kind = BtnKind.Primary,
                    small = true,
                    enabled = controller.castLoader.noFigCanRetry,
                    text = SceneUi.t(controller.lang, if (controller.castLoader.noFigCanRetry) "again" else "loading"),
                )
            }
        }

        // 11. `#noton` voice-gated audio failure overlay (`Order of Work 3d`)
        if (controller.audio.noSoundVisible) {
            StageModalBox {
                Text(SceneUi.t(controller.lang, "noSound"), color = Dk.c.fg, style = DkType.inter(15f, line = 1.4f), textAlign = TextAlign.Center)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DkButton({ controller.audio.tapTurnSoundOn() }, kind = BtnKind.Primary, small = true, text = SceneUi.t(controller.lang, "soundGo"))
                    DkButton({ controller.audio.tapGoWithoutSound() }, small = true, text = SceneUi.t(controller.lang, "soundNo"))
                }
            }
        }
    }
}

@Composable
private fun StageModalBox(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0x3020242B)).padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.88f)
                .shadow(10.dp, RoundedCornerShape(22.dp))
                .clip(RoundedCornerShape(22.dp))
                .background(Dk.c.card)
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun CornerCircleButton(icon: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Dk.c.card.copy(alpha = 0.94f))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        LucideIcon(icon, size = 18.dp, tint = Dk.c.fg)
    }
}

@Composable
private fun CornerPillButton(label: String, active: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(Dk.c.card.copy(alpha = 0.94f))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                stateDescription = if (active) "on" else "off"
            }
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/* ---------- Watch Mode Panel (#cap + #ctl + #dots + #meta) ---------- */

@Composable
private fun WatchPanel(controller: SceneController, modifier: Modifier = Modifier) {
    val c = Dk.c
    val dark = c.dark
    val cap = controller.caption
    val showCap = cap != null && (controller.ccEnabled || cap.lineId == null)

    Column(
        modifier
            .background(c.bg)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (showCap && cap != null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.card)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(cap.speakerColor))
                    Text(cap.speakerName, color = c.mut, style = DkType.inter(11.5f, FontWeight.SemiBold, 1.2f))
                }
                val shownPart = cap.parts.getOrElse(cap.partIndex) { "" }
                Text(
                    SceneMarkup.annotated(shownPart, dark = dark),
                    color = c.fg,
                    style = DkType.inter(15.5f, line = 1.38f),
                )
                if (!cap.gloss.isNullOrBlank()) {
                    Text(
                        SceneMarkup.plain(cap.gloss),
                        color = c.mut,
                        style = DkType.inter(13f, line = 1.3f).copy(fontStyle = FontStyle.Italic),
                    )
                }
            }
        }

        // Transport bar + scrollable round Act buttons 1..N
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val narrow = maxWidth < 460.dp
            if (narrow) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        TransportButtons(controller)
                        if (controller.sceneData?.practice?.isNotEmpty() == true) {
                            DkButton(
                                onClick = { controller.toggleWatchPractice() },
                                kind = BtnKind.Primary,
                                small = true,
                                text = SceneUi.t(controller.lang, "play"),
                            )
                        }
                    }
                    ActDotsRow(controller, Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TransportButtons(controller)
                    ActDotsRow(controller, Modifier.weight(1f))
                    if (controller.sceneData?.practice?.isNotEmpty() == true) {
                        DkButton(
                            onClick = { controller.toggleWatchPractice() },
                            kind = BtnKind.Primary,
                            small = true,
                            text = SceneUi.t(controller.lang, "play"),
                        )
                    }
                }
            }
        }

        if (controller.desc.langs.size > 1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
                SceneLangSwitcher(controller)
            }
        }
    }
}

@Composable
private fun TransportButtons(controller: SceneController) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundControlBtn("skip-back", SceneUi.t(controller.lang, "prev")) { controller.prevAct() }
        val playIcon = if (controller.paused || controller.mode == StageMode.Idle) "play" else "pause"
        val playLabel = SceneUi.t(controller.lang, if (controller.paused || controller.mode == StageMode.Idle) "resume" else "pause")
        RoundControlBtn(playIcon, playLabel) { controller.togglePlayPause() }
        RoundControlBtn("skip-forward", SceneUi.t(controller.lang, "next")) { controller.nextAct() }
    }
}

@Composable
private fun RoundControlBtn(icon: String, label: String, onClick: () -> Unit) {
    val c = Dk.c
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(c.card)
            .border(1.dp, c.line, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        LucideIcon(icon, size = 17.dp, tint = c.fg)
    }
}

@Composable
private fun ActDotsRow(controller: SceneController, modifier: Modifier = Modifier) {
    val c = Dk.c
    val acts = controller.actNames
    if (acts.isEmpty()) return
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(controller.currentAct) {
        if (controller.currentAct in acts.indices) {
            val targetPx = with(density) { (controller.currentAct * 41).dp.roundToPx() }
            scroll.animateScrollTo((targetPx - 80).coerceAtLeast(0))
        }
    }
    Row(
        modifier.horizontalScroll(scroll),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        acts.forEachIndexed { idx, name ->
            val on = idx == controller.currentAct
            val done = idx < controller.currentAct
            val bg = when {
                on -> c.fg
                done -> c.acSoft
                else -> c.card
            }
            val ink = when {
                on -> c.bg
                done -> c.fg
                else -> c.mut
            }
            val border = if (on) c.fg else if (done) c.ac.copy(alpha = 0.3f) else c.line
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .border(1.dp, border, CircleShape)
                    .clickable(role = Role.Button) { controller.watch(idx) }
                    .semantics { contentDescription = "${SceneUi.t(controller.lang, "scene")} ${idx + 1}: $name" },
                contentAlignment = Alignment.Center,
            ) {
                Text("${idx + 1}", color = ink, style = DkType.inter(13f, FontWeight.SemiBold, 1f))
            }
        }
    }
}

@Composable
private fun SceneLangSwitcher(controller: SceneController) {
    val c = Dk.c
    Row(
        Modifier
            .clip(CircleShape)
            .background(c.card)
            .border(1.dp, c.line, CircleShape)
    ) {
        for (l in controller.desc.langs) {
            val on = l == controller.lang
            Box(
                Modifier
                    .heightIn(min = 36.dp)
                    .background(if (on) c.fg else Color.Transparent)
                    .clickable(role = Role.Button) { controller.switchLanguage(l) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(l.uppercase(), color = if (on) c.bg else c.mut, style = DkType.inter(13f, FontWeight.Bold, 1f))
            }
        }
    }
}

/* ---------- Post-Film Practice Play Dock (`stage.css:#panel.pr`) ---------- */

@Composable
private fun PracticeDockPanel(controller: SceneController, modifier: Modifier = Modifier) {
    val c = Dk.c
    val dark = c.dark
    val pr = controller.practiceUi
    val item = pr.item

    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(c.card)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Progress dots (`#round`)
        if (pr.total > 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until pr.total) {
                    val isCur = i == pr.asked && !pr.finished
                    val isDone = i < pr.asked || pr.finished
                    Box(
                        Modifier
                            .size(width = if (isCur) 18.dp else 6.dp, height = 6.dp)
                            .clip(CircleShape)
                            .background(if (isCur || isDone) c.ac else c.line)
                    )
                }
            }
        }

        // Scrollable middle: prompt / verdict / answers / order tiles / type input
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (pr.finished) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LucideIcon("sparkles", size = 32.dp, tint = c.ac)
                    Text(
                        SceneUi.t(controller.lang, "done", mapOf("s" to pr.score, "n" to pr.asked)),
                        color = c.fg,
                        style = DkType.fraunces(21f, FontWeight.Medium, 1.35f),
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                // Prompt or Verdict or Busy caption
                if (pr.verdictText.isNotEmpty()) {
                    Text(
                        SceneMarkup.annotated(pr.verdictText, dark = dark),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (pr.verdictKind == "ok") c.ac else c.fg,
                        style = DkType.inter(15f, FontWeight.Medium, 1.38f),
                    )
                } else if (pr.busy && controller.caption != null) {
                    val cap = controller.caption!!
                    Text(
                        SceneMarkup.annotated(cap.parts.getOrElse(cap.partIndex) { "" }, dark = dark),
                        color = c.fg,
                        style = DkType.inter(14.5f, line = 1.35f),
                    )
                } else {
                    if (pr.lead.isNotEmpty() && pr.promptText.isEmpty()) {
                        Text(SceneMarkup.plain(pr.lead), color = c.mut, style = DkType.inter(13.5f, line = 1.3f))
                    }
                    if (item?.kind == "choice" && !item.q.isNullOrEmpty()) {
                        Text(
                            formatChoicePrompt(item.q, pr.filledPick, dark),
                            color = c.fg,
                            style = DkType.inter(16.5f, FontWeight.Medium, 1.4f),
                        )
                    } else if (pr.promptText.isNotEmpty()) {
                        Text(
                            SceneMarkup.annotated(pr.promptText, dark = dark),
                            color = c.fg,
                            style = DkType.inter(16.5f, FontWeight.SemiBold, 1.38f),
                        )
                    }
                }

                // Interactive control for current item kind
                if (item != null) {
                    when (item.kind) {
                        "choice" -> {
                            FlowRow(
                                Modifier.fillMaxWidth().alpha(if (pr.busy) 0.45f else 1f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                item.options.forEachIndexed { idx, opt ->
                                    val out = idx in pr.eliminatedOptions
                                    Box(
                                        Modifier
                                            .heightIn(min = 42.dp)
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(if (out) c.bg.copy(alpha = 0.5f) else c.bg)
                                            .border(1.dp, c.line, RoundedCornerShape(13.dp))
                                            .clickable(enabled = !pr.busy && !out, role = Role.Button) { controller.pickChoice(idx) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            SceneMarkup.annotated(opt, dark = dark),
                                            color = if (out) c.mut else c.fg,
                                            style = DkType.inter(16f, FontWeight.Medium, 1.25f),
                                            textDecoration = if (out) TextDecoration.LineThrough else TextDecoration.None,
                                        )
                                    }
                                }
                            }
                        }
                        "order", "regie" -> {
                            if (pr.tileMode) {
                                OrderTileInput(controller, item, pr)
                            } else if (pr.settledTokens.isNotEmpty()) {
                                SatzbandDisplay(
                                    parts = pr.settledTokens,
                                    cases = controller.desc.cases,
                                    clampOn = pr.stripClamp,
                                    clampSlip = pr.stripSlip,
                                    badIndex = pr.stripBadIdx,
                                    lang = controller.lang,
                                )
                            }
                        }
                        "type" -> {
                            Column(Modifier.fillMaxWidth().alpha(if (pr.busy) 0.45f else 1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!item.pre.isNullOrEmpty()) {
                                    Text(item.pre, color = c.mut, style = DkType.inter(14.5f, FontWeight.Medium))
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    DkField(
                                        value = pr.typedText,
                                        onValueChange = { controller.updateTyped(it) },
                                        modifier = Modifier.weight(1f),
                                        placeholder = SceneUi.t(controller.lang, "write"),
                                        enabled = !pr.busy,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = { controller.submitType() }),
                                    )
                                    DkButton({ controller.submitType() }, kind = BtnKind.Primary, small = true, enabled = !pr.busy, text = "OK")
                                }
                                if (item.chips.isNotEmpty()) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        for (chip in item.chips) {
                                            Box(
                                                Modifier
                                                    .heightIn(min = 38.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(c.bg)
                                                    .border(1.dp, c.line, RoundedCornerShape(12.dp))
                                                    .clickable(enabled = !pr.busy, role = Role.Button) { controller.appendTypeChip(chip) }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(SceneMarkup.plain(chip), color = c.fg, style = DkType.inter(15f, FontWeight.Medium))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Dock footer row: "Watch the film", score, language switcher
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                DkButton(
                    onClick = { controller.toggleWatchPractice() },
                    small = true,
                    text = SceneUi.t(controller.lang, "film"),
                )
                if (pr.asked > 0) {
                    Text("${pr.score} / ${pr.asked}", color = c.ac, style = DkType.inter(13f, FontWeight.Bold))
                }
            }
            if (controller.desc.langs.size > 1) SceneLangSwitcher(controller)
        }
    }
}

@Composable
private fun OrderTileInput(controller: SceneController, item: PracticeItem, pr: PracticePromptState) {
    val c = Dk.c
    val seats = ScenePracticeMath.seatsOf(item)
    val n = pr.slots.size
    Column(Modifier.fillMaxWidth().alpha(if (pr.busy) 0.45f else 1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Wagon slots
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.Bottom) {
            pr.slots.forEachIndexed { sIdx, tileIdx ->
                val seatText = when {
                    seats != null -> seats.getOrElse(sIdx) { "" }
                    sIdx == 0 -> "1"
                    sIdx == 1 -> "2"
                    sIdx == n - 1 -> SceneUi.t(controller.lang, "end")
                    else -> ""
                }
                val isFixed = pr.fixedSlots.containsKey(sIdx)
                val isPicked = pr.selectedSlot == sIdx
                val empty = tileIdx == null
                val shape = RoundedCornerShape(12.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(seatText.ifEmpty { " " }, color = c.mut, style = DkType.inter(10f, FontWeight.Bold, 1f))
                    Box(
                        Modifier
                            .size(width = if (empty) 52.dp else androidx.compose.ui.unit.Dp.Unspecified, height = 42.dp)
                            .clip(shape)
                            .background(if (isPicked) c.acSoft else if (empty) c.bg else c.card)
                            .then(
                                if (empty && !isPicked) Modifier.drawBehind {
                                    drawRoundRect(c.line, cornerRadius = CornerRadius(12.dp.toPx()), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))))
                                } else Modifier.border(if (isFixed || isPicked) 2.dp else 1.dp, if (isFixed || isPicked) c.ac else c.line, shape)
                            )
                            .clickable(enabled = !pr.busy && !isFixed, role = Role.Button) { controller.tapOrderSlot(sIdx) }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (tileIdx != null) SceneMarkup.plain(item.tiles.getOrElse(tileIdx) { "" }) else " ",
                            color = c.fg,
                            style = DkType.inter(15.5f, FontWeight.SemiBold, 1.15f),
                        )
                    }
                }
            }
            if (!item.end.isNullOrEmpty()) {
                Text(item.end, Modifier.padding(bottom = 8.dp), color = c.mut, style = DkType.inter(18f, FontWeight.Bold))
            }
        }

        // Remaining tile bank + Check button
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val placed = pr.slots.filterNotNull().toSet()
                for (tIdx in pr.tileOrder) {
                    if (tIdx in placed) continue
                    Box(
                        Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.bg)
                            .border(1.dp, c.line, RoundedCornerShape(12.dp))
                            .clickable(enabled = !pr.busy, role = Role.Button) { controller.tapOrderTile(tIdx) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(SceneMarkup.plain(item.tiles.getOrElse(tIdx) { "" }), color = c.fg, style = DkType.inter(15.5f, FontWeight.Medium))
                    }
                }
            }
            DkButton(
                onClick = { controller.submitOrder() },
                kind = BtnKind.Primary,
                small = true,
                enabled = !pr.busy && pr.slots.none { it == null },
                text = SceneUi.t(controller.lang, "check"),
            )
        }
    }
}

private fun formatChoicePrompt(q: String, pick: String?, dark: Boolean) = buildAnnotatedString {
    val segs = q.split("___")
    val ws = if (pick != null) ScenePracticeMath.gapsOf(q, pick) else emptyList()
    segs.forEachIndexed { idx, seg ->
        append(SceneMarkup.annotated(seg, dark = dark))
        if (idx < segs.lastIndex) {
            val fill = ws.getOrNull(min(idx, ws.lastIndex))
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)) {
                append(if (!fill.isNullOrEmpty()) " ${SceneMarkup.plain(fill)} " else " ______ ")
            }
        }
    }
}
