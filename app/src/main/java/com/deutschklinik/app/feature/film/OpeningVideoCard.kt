package com.deutschklinik.app.feature.film

import android.net.Uri
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.feature.grammar.LessonWords
import com.deutschklinik.app.net.AppJson
import com.deutschklinik.app.net.HttpError
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkShapeLg
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Eyebrow
import com.deutschklinik.app.ui.IconBtn
import com.deutschklinik.app.ui.LocalWide
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.core.grammar.OpeningMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
private data class OpeningDataPayload(val lines: List<OpeningLine> = emptyList())

@Serializable
private data class OpeningLine(
    val at: Double = 0.0,
    val to: Double = 0.0,
    val name: String = "",
    val text: String = "",
    val en: String = "",
)

/** Numbered part header above opening film & hero animation (`.gr-parthead`, `grammatik.js:285-288`). */
@Composable
fun PartHeader(no: Int?, eyebrow: String, title: String, text: String, modifier: Modifier = Modifier) {
    val c = Dk.c; val wide = LocalWide.current
    Row(modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        if (no != null) Box(
            Modifier.padding(top = 2.dp).size(34.dp).clip(CircleShape).background(c.ac),
            contentAlignment = Alignment.Center,
        ) {
            Text("$no", color = Color.White, style = DkType.fraunces(17.5f, FontWeight.Bold, 1f))
        }
        Column(Modifier.weight(1f)) {
            Eyebrow(eyebrow, color = c.mut)
            Text(title, Modifier.padding(top = 2.dp, bottom = 3.dp).semantics { heading() }, color = c.fg, style = DkType.fraunces(if (wide) 21f else 18.5f, FontWeight.SemiBold, 1.15f))
            if (text.isNotEmpty()) Text(text, color = c.mut, style = DkType.inter(if (wide) 15f else 14.4f, line = 1.45f))
        }
    }
}

private enum class OpeningState { Idle, Loading, Playing, Paused, Ended, Failed }

/** Short MP4 opening film before the hero animation (`openingHTML` + `mountOpening`, `grammatik.js:1651-1715`). */
@Composable
fun OpeningVideoCard(chapter: Int, opening: OpeningMeta, u: LessonWords, onNext: () -> Unit) {
    val g = LocalGraph.current; val c = Dk.c; val wide = LocalWide.current; val ctx = LocalContext.current
    val scope = rememberCoroutineScope(); val lifecycle = LocalLifecycleOwner.current

    var state by rememberSaveable(chapter) { mutableStateOf(OpeningState.Idle) }
    var progressPct by remember(chapter) { mutableIntStateOf(0) }
    var savedPosMs by rememberSaveable(chapter) { mutableLongStateOf(0L) }
    var muted by rememberSaveable(chapter) { mutableStateOf(false) }
    var showControls by remember(chapter) { mutableStateOf(false) }
    var videoPath by rememberSaveable(chapter) { mutableStateOf<String?>(null) }
    var lines by remember(chapter) { mutableStateOf<List<OpeningLine>>(emptyList()) }
    var activeLine by remember(chapter) { mutableStateOf<OpeningLine?>(null) }
    var surfaceView by remember { mutableStateOf<SurfaceView?>(null) }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }

    fun releasePlayer(savePosition: Boolean) {
        player?.let { p ->
            if (savePosition) savedPosMs = p.currentPosition.coerceAtLeast(0L)
            p.clearVideoSurface()
            p.release()
        }
        player = null
    }

    fun startPlayback(path: String, fromStart: Boolean = false) {
        releasePlayer(savePosition = false)
        val file = File(path)
        if (!file.exists() || file.length() == 0L) {
            videoPath = null; state = OpeningState.Failed; return
        }
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val exo = ExoPlayer.Builder(ctx)
            .setAudioAttributes(attrs, /* handleAudioFocus = */ true)
            .build()
        exo.volume = if (muted) 0f else 1f
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    savedPosMs = 0L
                    activeLine = null
                    showControls = false
                    state = OpeningState.Ended
                    releasePlayer(savePosition = false)
                }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (state == OpeningState.Playing || state == OpeningState.Paused) {
                    state = if (isPlaying) OpeningState.Playing else OpeningState.Paused
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                state = OpeningState.Failed
                releasePlayer(savePosition = false)
            }
        })
        surfaceView?.let(exo::setVideoSurfaceView)
        exo.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
        exo.prepare()
        val seekTo = if (fromStart) 0L else savedPosMs
        if (seekTo > 0L) exo.seekTo(seekTo)
        exo.playWhenReady = true
        player = exo
        showControls = false
        state = OpeningState.Playing
    }

    fun loadAndPlay(fromStart: Boolean = false) {
        val existing = videoPath?.takeIf { File(it).exists() && File(it).length() > 0L }
        if (existing != null && lines.isNotEmpty()) {
            startPlayback(existing, fromStart)
            return
        }
        state = OpeningState.Loading
        progressPct = 0
        scope.launch {
            val ok = attempt {
                var cues = g.films.fetchFilmAudio(chapter)
                val tag = "k$chapter-opening|"
                var filmCue = cues?.get("${tag}film|-")
                if (filmCue?.url.isNullOrBlank()) {
                    cues = g.films.fetchFilmAudio(chapter, force = true)
                    filmCue = cues?.get("${tag}film|-")
                }
                val url = filmCue?.url ?: error("no opening film")
                cues?.get("${tag}data|-")?.say?.let { raw ->
                    lines = attempt { AppJson.decodeFromString(OpeningDataPayload.serializer(), raw).lines }.getOrDefault(emptyList())
                }
                val outDir = File(ctx.cacheDir, "opening").apply { mkdirs() }
                val dest = File(outDir, "k$chapter.mp4")
                if (!dest.exists() || dest.length() == 0L) {
                    suspend fun downloadFrom(srcUrl: String) {
                        val tmp = File(outDir, "k$chapter.part")
                        g.http.download(srcUrl, onProgress = { f ->
                            if (f != null) progressPct = (f * 99f).toInt().coerceIn(0, 99)
                        }) { input -> tmp.outputStream().use { input.copyTo(it) } }
                        if (!tmp.renameTo(dest)) { tmp.copyTo(dest, overwrite = true); tmp.delete() }
                    }
                    try {
                        downloadFrom(url)
                    } catch (e: HttpError) {
                        if (e.status == 401 || e.status == 403) {
                            g.films.invalidateAudio(chapter)
                            val freshUrl = g.films.fetchFilmAudio(chapter, force = true)?.get("${tag}film|-")?.url ?: throw e
                            downloadFrom(freshUrl)
                        } else throw e
                    }
                }
                withContext(Dispatchers.Main) {
                    videoPath = dest.absolutePath
                    startPlayback(dest.absolutePath, fromStart)
                }
            }
            if (ok.isFailure) {
                state = OpeningState.Failed
            }
        }
    }

    // Re-attach SurfaceView after rotation / layout
    LaunchedEffect(surfaceView, player) {
        val sv = surfaceView; val p = player
        if (sv != null && p != null) p.setVideoSurfaceView(sv)
    }

    // Resume playback if rotated while playing
    LaunchedEffect(Unit) {
        if ((state == OpeningState.Playing || state == OpeningState.Paused) && player == null) {
            val path = videoPath
            if (path != null && File(path).exists()) {
                val shouldPlay = state == OpeningState.Playing
                startPlayback(path, fromStart = false)
                if (!shouldPlay) { player?.pause(); state = OpeningState.Paused; showControls = true }
            } else {
                state = OpeningState.Idle
            }
        }
    }

    // Sync subtitles with ExoPlayer currentPosition
    LaunchedEffect(player, state, lines) {
        while (player != null && (state == OpeningState.Playing || state == OpeningState.Paused)) {
            val sec = (player?.currentPosition ?: 0L) / 1000.0
            activeLine = lines.firstOrNull { sec >= it.at && sec < it.to }
            delay(100)
        }
        if (state != OpeningState.Playing && state != OpeningState.Paused) activeLine = null
    }

    // Pause on leaving app / backgrounding; release on leave screen
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                player?.let { p ->
                    savedPosMs = p.currentPosition.coerceAtLeast(0L)
                    if (p.isPlaying) { p.pause(); state = OpeningState.Paused; showControls = true }
                }
            }
        }
        lifecycle.lifecycle.addObserver(obs)
        onDispose {
            lifecycle.lifecycle.removeObserver(obs)
            releasePlayer(savePosition = true)
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 18.dp)) {
        PartHeader(
            no = if (opening.next != null) 1 else null,
            eyebrow = u("Zuerst ansehen"),
            title = u(opening.title),
            text = u(opening.text),
        )

        val shape = RoundedCornerShape(if (wide) 16.dp else 13.dp)
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).background(Color(0xFF1D2731))
                .clickable(enabled = state == OpeningState.Playing || state == OpeningState.Paused, role = Role.Button) {
                    val p = player ?: return@clickable
                    if (p.isPlaying) { p.pause(); state = OpeningState.Paused; showControls = true }
                    else { p.play(); state = OpeningState.Playing; showControls = false }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (state == OpeningState.Playing || state == OpeningState.Paused) {
                AndroidView(
                    factory = { context -> SurfaceView(context).also { surfaceView = it } },
                    update = { sv -> surfaceView = sv; player?.setVideoSurfaceView(sv) },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                if (opening.poster.isNotEmpty()) {
                    AsyncImage(
                        model = "${AppConfig.SITE}/${opening.poster.trimStart('/')}",
                        contentDescription = u(opening.title),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }

            if (state == OpeningState.Idle || state == OpeningState.Loading || state == OpeningState.Failed) {
                val label = when (state) {
                    OpeningState.Loading -> if (progressPct > 0) "${u("Lädt …")} $progressPct %" else u("Lädt …")
                    OpeningState.Failed -> u("Der Film lädt gerade nicht. Tippe, um es noch einmal zu versuchen.")
                    else -> "${u("Film ansehen")} · ${opening.seconds} s"
                }
                Column(
                    Modifier.fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color(0x1F101820), Color(0x6B101820))))
                        .clickable(enabled = state != OpeningState.Loading, role = Role.Button) { loadAndPlay(fromStart = false) }
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(11.dp, Alignment.CenterVertically),
                ) {
                    Box(
                        Modifier.size(if (wide) 74.dp else 62.dp).clip(CircleShape).background(Color(0xF0FFFDF6)),
                        contentAlignment = Alignment.Center,
                    ) {
                        LucideIcon(if (state == OpeningState.Failed) "rotate-ccw" else "play", size = 28.dp, tint = Color(0xFF2F4A3F))
                    }
                    Text(
                        label,
                        Modifier.clip(CircleShape).background(Color(0x9E141E26)).padding(horizontal = 14.dp, vertical = 5.dp),
                        color = Color.White,
                        style = DkType.inter(15f, FontWeight.Bold, 1.3f),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            if ((state == OpeningState.Paused || showControls) && player != null) {
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Color(0x88141E26)).padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBtn(
                        icon = if (state == OpeningState.Playing) "pause" else "play",
                        label = if (state == OpeningState.Playing) u("Pause") else u("Weiter"),
                        onClick = {
                            val p = player ?: return@IconBtn
                            if (p.isPlaying) { p.pause(); state = OpeningState.Paused }
                            else { p.play(); state = OpeningState.Playing; showControls = false }
                        },
                        tint = Color.White,
                    )
                    IconBtn(
                        icon = if (muted) "volume-x" else "volume-2",
                        label = if (muted) u("Ton an") else u("Ton aus"),
                        onClick = { muted = !muted; player?.volume = if (muted) 0f else 1f },
                        tint = Color.White,
                    )
                    IconBtn(
                        icon = "rotate-ccw",
                        label = u("Noch einmal"),
                        onClick = { player?.seekTo(0L); player?.play(); state = OpeningState.Playing; showControls = false },
                        tint = Color.White,
                    )
                }
            }

            if (state == OpeningState.Ended) {
                Box(Modifier.fillMaxSize().background(Color(0x8C141E26)).padding(14.dp), contentAlignment = Alignment.Center) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DkButton(
                            onNext,
                            kind = BtnKind.Primary,
                            small = true,
                            icon = "arrow-down",
                            text = u(if (opening.next != null) "Weiter zur Animation" else "Weiter zum Kapitel"),
                        )
                        DkButton(
                            { loadAndPlay(fromStart = true) },
                            small = true,
                            icon = "rotate-ccw",
                            text = u("Noch einmal"),
                        )
                    }
                }
            }
        }

        // Subtitle strip below the 16:9 frame (`.gr-open-cap`, never covered by video controls)
        val line = activeLine
        if (state == OpeningState.Playing || state == OpeningState.Paused) {
            Column(
                Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(top = 9.dp, start = 4.dp, end = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (line != null) {
                    if (line.name.isNotEmpty()) Text(line.name, color = c.mut, style = DkType.inter(12f, FontWeight.Bold, 1.3f))
                    Text(
                        formatOpeningCaption(line.text),
                        color = c.fg,
                        style = DkType.inter(16f, FontWeight.SemiBold, 1.35f),
                        textAlign = TextAlign.Center,
                    )
                    if (line.en.isNotEmpty()) Text(line.en, color = c.mut, style = DkType.inter(13.8f, FontWeight.Medium, 1.35f), textAlign = TextAlign.Center)
                }
            }
        }

        opening.next?.let { nextTitle ->
            Spacer(Modifier.height(18.dp))
            PartHeader(
                no = 2,
                eyebrow = u("Danach: Animation mit Übungen"),
                title = u(nextTitle),
                text = u(opening.nextText.orEmpty()),
            )
        }
    }
}

private val OPEN_MARK = Regex("""\{([vt]):([^}]*)\}""")

private fun formatOpeningCaption(raw: String) = buildAnnotatedString {
    var at = 0
    for (m in OPEN_MARK.findAll(raw)) {
        if (m.range.first > at) append(raw.substring(at, m.range.first))
        val kind = m.groupValues[1]; val body = m.groupValues[2]
        if (kind == "v") withStyle(SpanStyle(background = Color(0xFFFFE08A), color = Color(0xFF2A2F3A), fontWeight = FontWeight.Bold)) { append(" $body ") }
        else withStyle(SpanStyle(textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Bold)) { append(body) }
        at = m.range.last + 1
    }
    if (at < raw.length) append(raw.substring(at))
}

/**
 * Inline hero film host on a grammar chapter page. Resolves the chapter's live [FilmDescriptor] via
 * [FilmCatalogStore] without any hardcoded chapter list; Phase 3.2 plugs the interactive stage directly in here.
 */
@Composable
fun HeroFilmHost(chapter: Int, fallbackTitle: String, fallbackText: String, u: LessonWords) {
    val g = LocalGraph.current; val c = Dk.c
    var desc by remember(chapter) { mutableStateOf<FilmDescriptor?>(null) }
    var loaded by remember(chapter) { mutableStateOf(false) }

    LaunchedEffect(chapter, g.grammar.catalog) {
        desc = g.films.filmFor(chapter)
        loaded = true
    }

    val title = desc?.title?.ifEmpty { fallbackTitle } ?: fallbackTitle
    val story = desc?.story?.ifEmpty { fallbackText } ?: fallbackText
    Box(
        Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(DkShapeLg)
            .background(c.cream).border(1.dp, c.creamLine, DkShapeLg).padding(18.dp)
            .semantics { contentDescription = title },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LucideIcon("clapperboard", size = 18.dp, tint = c.ac)
                Eyebrow(if (desc?.edition?.isNotEmpty() == true) "${desc!!.edition.uppercase()} Film" else u("Animation"), color = c.ac)
            }
            Text(title, Modifier.semantics { heading() }, color = c.fg, style = DkType.fraunces(22f, FontWeight.SemiBold, 1.2f))
            if (story.isNotEmpty()) Text(story, color = c.mut, style = DkType.sub)
            if (!loaded) Text(u("Lädt …"), color = c.mut, style = DkType.small)
        }
    }
}
