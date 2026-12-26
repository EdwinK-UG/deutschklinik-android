package com.deutschklinik.app.feature.film

import android.content.Context
import android.media.AudioAttributes as AndroidAudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import com.deutschklinik.app.AppGraph
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.AppConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Dual-channel voice-gated audio player (`grammatik/buehne/ton.js`), synthesized SFX (`sfx.js`),
 * and per-film custom sound beds (`klang.js`).
 *
 * Core invariant (`Order of Work 3d & 3e`):
 * - A line with a recording never plays on silently while unmuted.
 * - Expired signed URLs (HTTP 401/403) automatically trigger one `/film-audio` refresh and retry.
 * - Audio focus loss (phone call, another media app) pauses playback and surfaces `#noton`.
 */
class SceneAudio(
    private val g: AppGraph,
    private val scope: CoroutineScope,
    private val base: String,
    private val onRequestPause: (Boolean) -> Unit,
    private val isPaused: () -> Boolean,
    private val isMuted: () -> Boolean,
    private val onMute: () -> Unit,
) {
    private val ctx: Context = g.context.applicationContext
    private val speechAttrs = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
        .build()

    private var players: Array<ExoPlayer>? = null
    private var activeCount = 0
    private var activeUrls: List<String> = emptyList()
    private var startOffsetMs: Long = 0L
    private var told = false
    private var reloadOnResume = false
    private var lastPosMs = -1L
    private var stillMs = 0L
    private var offMs = 0L
    private var lastCheckMs = 0L

    var noSoundVisible by mutableStateOf(false); private set

    private val sfxSynth = SfxSynth()
    private val soundFiles = LinkedHashMap<String, String>()
    private val soundCacheDir = File(ctx.cacheDir, "scene-sounds").apply { mkdirs() }
    private val ambPlayers = LinkedHashMap<String, AmbBed>()
    private val ambLoading = ConcurrentHashMap.newKeySet<String>()

    private data class AmbBed(val player: ExoPlayer, var targetVol: Float = 0f, var curVol: Float = 0f)

    private fun ensurePlayers(): Array<ExoPlayer> {
        players?.let { return it }
        val p0 = makeVoicePlayer(0)
        val p1 = makeVoicePlayer(1)
        return arrayOf(p0, p1).also { players = it }
    }

    private fun makeVoicePlayer(index: Int): ExoPlayer =
        ExoPlayer.Builder(ctx)
            .setAudioAttributes(speechAttrs, /* handleAudioFocus = */ index == 0)
            .build().apply {
                addListener(object : Player.Listener {
                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) {
                            if (activeCount > 0 && !isPaused() && !isMuted()) {
                                askNoSound(reload = false)
                            }
                        }
                    }
                })
            }

    /** Registers per-film custom sounds (`sceneData.sounds`, `klang.js`). */
    fun registerSounds(sounds: Map<String, String>) {
        soundFiles.clear()
        soundFiles.putAll(sounds)
    }

    /**
     * Starts playing 1 or 2 voice recordings together. Returns `true` when audio is playing (caller waits on [isOver]),
     * or `false` when silent/muted or after a verified unrecoverable failure (caller uses reading-time clock).
     */
    suspend fun playVoice(
        urls: List<String>,
        offsetSec: Float = 0f,
        refreshUrls: suspend () -> List<String>,
        checkAlive: () -> Unit,
        waitResumed: suspend () -> Unit,
    ): Boolean {
        stopVoice()
        if (urls.isEmpty() || isMuted()) return false
        val pls = withContext(Dispatchers.Main) { ensurePlayers() }
        var curUrls = urls.take(pls.size)
        activeUrls = curUrls
        startOffsetMs = (offsetSec * 1000f).toLong().coerceAtLeast(0L)
        activeCount = curUrls.size
        var refreshed = false

        var tries = 0
        while (true) {
            checkAlive()
            if (isMuted() || activeCount == 0) return false
            val err = withContext(Dispatchers.Main) { startBatch(pls, curUrls, startOffsetMs) }
            checkAlive()
            if (isMuted() || activeCount == 0) return false

            if (err == null) {
                told = false
                resetWatch()
                return true
            }

            // Refresh expired signed URL once on 401/403
            if (err == VoiceErr.Expired && !refreshed) {
                refreshed = true
                val fresh = runCatching { refreshUrls() }.getOrDefault(emptyList()).take(pls.size)
                if (fresh.isNotEmpty()) {
                    curUrls = fresh
                    activeUrls = fresh
                    continue
                }
            }

            if (!isPaused()) {
                if (err != VoiceErr.Stuck && tries == 0) {
                    tries++
                    delay(500)
                    checkAlive()
                    if (isMuted() || activeCount == 0) return false
                    continue
                }
                if (err != VoiceErr.Stuck && told) {
                    // User already tapped "Turn the sound on" once and clip still fails -> read silently
                    stopVoice()
                    return false
                }
                if (err != VoiceErr.Stuck) told = true
                askNoSound(reload = err != VoiceErr.Stuck)
            }
            waitResumed()
            checkAlive()
            if (isMuted() || activeCount == 0) return false
            tries++
        }
    }

    private enum class VoiceErr { Stuck, Expired, Failed }

    private suspend fun startBatch(pls: Array<ExoPlayer>, urls: List<String>, offsetMs: Long): VoiceErr? {
        for (i in urls.indices) {
            val p = pls[i]
            p.stop()
            p.clearMediaItems()
            p.setMediaItem(MediaItem.fromUri(Uri.parse(urls[i])))
            p.volume = 1f
            p.prepare()
            if (offsetMs > 0L) p.seekTo(offsetMs)
            p.playWhenReady = true
        }
        val t0 = System.currentTimeMillis()
        while (true) {
            var allPlayingOrEnded = true
            for (i in urls.indices) {
                val p = pls[i]
                val pe = p.playerError
                if (pe != null) {
                    val cause = pe.cause
                    if (cause is HttpDataSource.InvalidResponseCodeException && (cause.responseCode == 401 || cause.responseCode == 403)) {
                        return VoiceErr.Expired
                    }
                    Log.w("Film", "Voice channel $i error: ${pe.errorCodeName}", pe)
                    return VoiceErr.Failed
                }
                val st = p.playbackState
                if (st == Player.STATE_ENDED) continue
                if (!(st == Player.STATE_READY && p.isPlaying)) {
                    allPlayingOrEnded = false
                }
            }
            if (allPlayingOrEnded) return null
            val elapsed = System.currentTimeMillis() - t0
            if (elapsed > SLOW_LIMIT_MS) return VoiceErr.Stuck
            if (elapsed > STUCK_LIMIT_MS && urls.indices.all { pls[it].playbackState == Player.STATE_READY }) return VoiceErr.Stuck
            if (isPaused() || isMuted() || activeCount == 0) return VoiceErr.Stuck
            delay(40)
        }
    }

    /** Polled each frame while a voiced line runs (`ton.js:over`). */
    fun isOver(): Boolean {
        val pls = players ?: return true
        if (activeCount <= 0) return true
        var allDone = true
        for (i in 0 until activeCount) {
            val p = pls[i]
            if (p.playbackState != Player.STATE_ENDED && p.playerError == null) {
                allDone = false
            }
        }
        if (allDone) return true

        if (isPaused()) {
            lastCheckMs = System.currentTimeMillis()
            return false
        }

        val now = System.currentTimeMillis()
        val dt = (now - lastCheckMs).coerceIn(0L, 250L)
        lastCheckMs = now
        var posSum = 0L
        var anyUnexpectedPause = false
        for (i in 0 until activeCount) {
            val p = pls[i]
            posSum += p.currentPosition.coerceAtLeast(0L)
            if (p.playbackState == Player.STATE_READY && !p.isPlaying && p.playerError == null) {
                anyUnexpectedPause = true
            }
        }
        stillMs = if (posSum == lastPosMs) stillMs + dt else 0L
        offMs = if (anyUnexpectedPause) offMs + dt else 0L
        lastPosMs = posSum

        if (offMs > OFF_LIMIT_MS) askNoSound(reload = false)
        else if (stillMs > STILL_LIMIT_MS) askNoSound(reload = true)
        return false
    }

    fun currentTimeSec(): Float {
        val p = players?.getOrNull(0) ?: return 0f
        if (activeCount <= 0) return 0f
        return (p.currentPosition.coerceAtLeast(0L)) / 1000f
    }

    fun durationSec(): Float {
        val p = players?.getOrNull(0) ?: return 0f
        if (activeCount <= 0) return 0f
        val d = p.duration
        return if (d > 0L && d != C.TIME_UNSET) d / 1000f else 0f
    }

    fun hasError(): Boolean = players?.getOrNull(0)?.playerError != null

    fun doneVoice() {
        val pls = players ?: return
        var remaining = 0
        for (i in 0 until activeCount) {
            if (pls[i].playbackState != Player.STATE_ENDED) remaining++
        }
        if (remaining == 0) activeCount = 0
    }

    fun stopVoice() {
        val pls = players
        if (pls != null) {
            for (p in pls) {
                runCatching { p.pause(); p.stop() }
            }
        }
        activeCount = 0
        if (noSoundVisible) {
            noSoundVisible = false
            onRequestPause(false)
        }
    }

    fun onPauseChanged(paused: Boolean) {
        val pls = players
        if (paused) {
            pls?.forEach { runCatching { it.pause() } }
            ambPlayers.values.forEach { runCatching { it.player.pause() } }
            return
        }
        if (noSoundVisible) {
            noSoundVisible = false
            if (reloadOnResume && pls != null && activeCount > 0) {
                for (i in 0 until activeCount.coerceAtMost(activeUrls.size)) {
                    val p = pls[i]
                    p.stop()
                    p.setMediaItem(MediaItem.fromUri(Uri.parse(activeUrls[i])))
                    p.prepare()
                    if (startOffsetMs > 0L) p.seekTo(startOffsetMs)
                }
            }
        }
        resetWatch()
        if (pls != null) {
            for (i in 0 until activeCount) {
                val p = pls[i]
                if (p.playbackState != Player.STATE_ENDED) runCatching { p.play() }
            }
        }
    }

    fun tapTurnSoundOn() {
        onRequestPause(false)
    }

    fun tapGoWithoutSound() {
        noSoundVisible = false
        if (!isMuted()) onMute()
        onRequestPause(false)
    }

    private fun askNoSound(reload: Boolean) {
        reloadOnResume = reload
        noSoundVisible = true
        onRequestPause(true)
    }

    private fun resetWatch() {
        lastCheckMs = System.currentTimeMillis()
        lastPosMs = -1L
        stillMs = 0L
        offMs = 0L
    }

    /* ---------- SFX & custom film sound beds (`sfx.js` + `klang.js`) ---------- */

    fun playSfx(spec: String, isSpeaking: Boolean = false) {
        if (isMuted() || isPaused()) return
        val parts = spec.split(':')
        val name = parts[0]
        val vol = parts.getOrNull(1)?.toFloatOrNull() ?: 1f
        val file = soundFiles[name]
        if (file != null) {
            playCustomOnce(name, file, vol * (if (isSpeaking) 0.5f else 0.8f))
        } else {
            sfxSynth.play(name, vol)
        }
    }

    fun setAmb(levels: Map<String, Float>) {
        for ((name, vol) in levels) {
            val file = soundFiles[name] ?: continue
            val existing = ambPlayers[name]
            if (existing != null) {
                existing.targetVol = vol.coerceIn(0f, 1f)
            } else if (vol > 0.001f && ambLoading.add(name)) {
                scope.launch {
                    val f = downloadSoundFile(file)
                    ambLoading.remove(name)
                    if (f != null) {
                        withContext(Dispatchers.Main) {
                            val p = ExoPlayer.Builder(ctx).build().apply {
                                repeatMode = Player.REPEAT_MODE_ONE
                                volume = 0f
                                setMediaItem(MediaItem.fromUri(Uri.fromFile(f)))
                                prepare()
                            }
                            ambPlayers[name] = AmbBed(p, targetVol = vol.coerceIn(0f, 1f), curVol = 0f)
                        }
                    }
                }
            }
        }
    }

    fun stepAmb(dt: Float, active: Boolean, isSpeaking: Boolean) {
        val silent = !active || isMuted() || isPaused()
        val iter = ambPlayers.entries.iterator()
        while (iter.hasNext()) {
            val (_, bed) = iter.next()
            val want = if (silent) 0f else bed.targetVol * (if (isSpeaking) 0.5f else 1f)
            val rate = if (silent) 12f else 2f
            bed.curVol += (want - bed.curVol) * (dt.coerceAtLeast(0.016f) * rate).coerceAtMost(1f)
            if (want > 0.001f && !bed.player.isPlaying) runCatching { bed.player.play() }
            bed.player.volume = bed.curVol.coerceIn(0f, 1f)
            if (want <= 0.001f && bed.curVol < 0.004f) {
                if (bed.player.isPlaying) runCatching { bed.player.pause() }
                bed.curVol = 0f
            }
        }
    }

    fun stopAmb() {
        ambPlayers.values.forEach { it.targetVol = 0f }
    }

    fun silenceAll() {
        stopVoice()
        ambPlayers.values.forEach {
            it.targetVol = 0f
            it.curVol = 0f
            runCatching { it.player.pause() }
        }
    }

    fun release() {
        silenceAll()
        players?.forEach { runCatching { it.release() } }
        players = null
        ambPlayers.values.forEach { runCatching { it.player.release() } }
        ambPlayers.clear()
        sfxSynth.release()
    }

    private fun playCustomOnce(name: String, file: String, vol: Float) {
        scope.launch {
            val local = downloadSoundFile(file) ?: return@launch
            withContext(Dispatchers.Main) {
                if (isMuted() || isPaused()) return@withContext
                val p = ExoPlayer.Builder(ctx).build()
                p.volume = vol.coerceIn(0f, 1f)
                p.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) runCatching { p.release() }
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        runCatching { p.release() }
                    }
                })
                p.setMediaItem(MediaItem.fromUri(Uri.fromFile(local)))
                p.prepare()
                p.play()
            }
        }
    }

    private suspend fun downloadSoundFile(relFile: String): File? {
        val safe = "${base}_${relFile}".replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dest = File(soundCacheDir, safe)
        if (dest.exists() && dest.length() > 0L) return dest
        return attempt {
            val url = "${AppConfig.SITE}/assets/film/$base/${relFile.trimStart('/')}"
            val bytes = g.http.get(url).body
            withContext(Dispatchers.IO) {
                val tmp = File(soundCacheDir, "$safe.part")
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(dest)) { tmp.copyTo(dest, overwrite = true); tmp.delete() }
            }
            dest
        }.getOrNull()
    }

    companion object {
        private const val STUCK_LIMIT_MS = 4_000L
        private const val SLOW_LIMIT_MS = 20_000L
        private const val STILL_LIMIT_MS = 8_000L
        private const val OFF_LIMIT_MS = 400L
    }
}

/** Pure-Kotlin PCM synthesizer matching `grammatik/buehne/sfx.js` (no audio files required). */
class SfxSynth {
    private val sampleRate = 22050
    private val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "dk-sfx") }
    private val attrs = AndroidAudioAttributes.Builder()
        .setUsage(AndroidAudioAttributes.USAGE_MEDIA)
        .setContentType(AndroidAudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    fun play(name: String, pitchOrVol: Float = 1f) {
        exec.execute {
            runCatching {
                val pcm = render(name, pitchOrVol) ?: return@execute
                val track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes((pcm.size * 2).coerceAtLeast(AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                val durMs = (pcm.size * 1000L / sampleRate) + 60L
                Thread.sleep(durMs)
                track.stop()
                track.release()
            }
        }
    }

    fun release() {
        runCatching { exec.shutdownNow() }
    }

    private fun render(name: String, p: Float): ShortArray? {
        val parts = ArrayList<Layer>()
        fun tone(f0: Double, f1: Double, dur: Double, type: String = "sine", vol: Double = 0.5, at: Double = 0.0) {
            parts.add(Layer(isNoise = false, f0 = f0, f1 = if (f1 <= 0.0) f0 else f1, dur = dur, type = type, vol = vol * 0.35, at = at))
        }
        fun noise(dur: Double, vol: Double = 0.3, freq: Double = 1200.0, at: Double = 0.0) {
            parts.add(Layer(isNoise = true, f0 = freq, f1 = freq, dur = dur, type = "noise", vol = vol * 0.35, at = at))
        }
        when (name) {
            "click" -> { tone(1800.0, 900.0, 0.05, "square", 0.25); tone(2400.0, 1200.0, 0.05, "square", 0.2, 0.06) }
            "roll" -> noise(0.35, 0.18, 500.0)
            "slip" -> { tone(500.0, 180.0, 0.4, "sawtooth", 0.12); noise(0.25, 0.15, 900.0, 0.05) }
            "pop" -> tone(380.0 * p, 760.0 * p, 0.12, "sine", 0.4)
            "right" -> { tone(660.0, 0.0, 0.14, "sine", 0.35); tone(990.0, 0.0, 0.22, "sine", 0.3, 0.1) }
            "wrong" -> tone(300.0, 240.0, 0.25, "triangle", 0.25)
            "bark" -> for (at in doubleArrayOf(0.0, 0.22)) { tone(520.0, 260.0, 0.13, "sawtooth", 0.16, at); noise(0.1, 0.22, 900.0, at) }
            "tick" -> tone(1200.0, 0.0, 0.03, "square", 0.12)
            "plopp" -> { tone(900.0, 260.0, 0.11, "sine", 0.45); noise(0.08, 0.12, 2400.0) }
            "splash" -> { noise(0.5, 0.3, 700.0); noise(0.3, 0.2, 2200.0, 0.08) }
            "creak" -> { tone(140.0, 220.0, 0.5, "sawtooth", 0.07); tone(180.0, 120.0, 0.45, "sawtooth", 0.06, 0.35) }
            "phone-ring" -> { tone(645.0, 645.0, 0.126, "sine", 0.20); tone(806.0, 806.0, 0.11, "sine", 0.17, 0.17) }
            "dryer" -> { noise(0.57, 0.27, 290.0); noise(0.23, 0.14, 680.0, 0.18) }
            "dryer-short" -> noise(0.25, 0.16, 410.0)
            "blower" -> { noise(0.51, 0.17, 740.0); noise(0.38, 0.08, 1480.0, 0.09) }
            "knock" -> { noise(0.068, 0.14, 620.0); noise(0.064, 0.13, 515.0, 0.12) }
            "thud" -> { noise(0.095, 0.17, 390.0); tone(184.0, 111.0, 0.073, "triangle", 0.12) }
            "purr" -> { tone(62.0, 58.0, 0.21, "triangle", 0.07); noise(0.18, 0.03, 555.0) }
            "tin" -> { noise(0.103, 0.13, 1760.0); noise(0.087, 0.10, 1300.0, 0.082) }
            "drum" -> { tone(142.0, 77.0, 0.135, "triangle", 0.18); noise(0.083, 0.15, 625.0) }
            "rain" -> noise(0.46, 0.075, 1530.0)
            "whistle" -> { tone(424.0, 521.0, 0.30, "sine", 0.10); tone(628.0, 534.0, 0.22, "sine", 0.046, 0.12) }
            "switch" -> { noise(0.064, 0.092, 1090.0); tone(270.0, 136.0, 0.10, "triangle", 0.08) }
            "applause" -> for (off in doubleArrayOf(0.0, 0.095, 0.15, 0.22, 0.32, 0.38, 0.46)) noise(0.061, 0.16, 1360.0 + off * 420.0, off)
            "bell" -> { tone(760.0, 754.0, 0.27, "sine", 0.17); tone(1160.0, 1161.0, 0.22, "sine", 0.092) }
            "bounce" -> { tone(390.0, 191.0, 0.13, "sine", 0.27); tone(260.0, 119.0, 0.08, "triangle", 0.12, 0.22) }
            "buzz" -> { tone(141.0, 131.0, 0.21, "triangle", 0.21); tone(140.0, 129.0, 0.19, "triangle", 0.19, 0.26) }
            "clack" -> { noise(0.079, 0.17, 910.0); tone(197.0, 135.0, 0.105, "triangle", 0.17) }
            "howl" -> { tone(313.0, 202.0, 0.43, "triangle", 0.21); noise(0.27, 0.09, 777.0) }
            "jingle" -> { tone(1175.0, 1199.0, 0.17, "sine", 0.13); tone(1597.0, 1513.0, 0.12, "sine", 0.10, 0.08) }
            "paper" -> { noise(0.23, 0.15, 1240.0); noise(0.14, 0.09, 2540.0, 0.04) }
            "patter" -> for (off in doubleArrayOf(0.0, 0.14, 0.27, 0.44)) noise(0.07, 0.13, 1000.0 + 600.0 * off, off)
            "pencil" -> noise(0.14, 0.14, 1800.0)
            "postdrop" -> { noise(0.16, 0.13, 740.0); noise(0.09, 0.13, 1490.0, 0.107) }
            "rewind" -> { noise(0.31, 0.13, 1325.0); tone(540.0, 260.0, 0.29, "triangle", 0.14) }
            "roar" -> { tone(196.0, 74.0, 0.52, "sawtooth", 0.23); tone(130.0, 62.0, 0.40, "triangle", 0.15, 0.06); noise(0.45, 0.20, 450.0, 0.028) }
            "shutter" -> { noise(0.049, 0.19, 2450.0); noise(0.057, 0.17, 1090.0, 0.056) }
            "squeak" -> tone(518.0, 720.0, 0.17, "triangle", 0.12)
            "stamp" -> { noise(0.087, 0.19, 690.0); tone(190.0, 125.0, 0.105, "triangle", 0.14) }
            "swoosh" -> { noise(0.32, 0.15, 1680.0); noise(0.23, 0.07, 3100.0, 0.05) }
            else -> return null
        }
        val totalSec = parts.maxOfOrNull { it.at + it.dur + 0.02 } ?: return null
        val totalSamples = (totalSec * sampleRate).roundToInt().coerceAtLeast(1)
        val mix = FloatArray(totalSamples)
        val rng = Random(42)
        for (l in parts) {
            val start = (l.at * sampleRate).roundToInt()
            val count = (l.dur * sampleRate).roundToInt().coerceAtLeast(1)
            var phase = 0.0
            var lp = 0.0
            val alpha = (2.0 * PI * l.f0 / sampleRate).coerceIn(0.01, 0.9)
            for (i in 0 until count) {
                val idx = start + i
                if (idx >= totalSamples) break
                val u = i.toDouble() / count
                val env = if (l.isNoise) (1.0 - u) else if (i < sampleRate * 0.008) (i / (sampleRate * 0.008)) else exp(ln(0.001) * u)
                val sample = if (l.isNoise) {
                    val raw = rng.nextDouble() * 2.0 - 1.0
                    lp += alpha * (raw - lp)
                    lp
                } else {
                    val freq = l.f0 * (l.f1 / l.f0).pow(u)
                    phase += 2.0 * PI * freq / sampleRate
                    val norm = (phase / (2.0 * PI)) % 1.0
                    when (l.type) {
                        "square" -> if (norm < 0.5) 1.0 else -1.0
                        "sawtooth" -> 2.0 * norm - 1.0
                        "triangle" -> 4.0 * kotlin.math.abs(norm - 0.5) - 1.0
                        else -> sin(phase)
                    }
                }
                mix[idx] += (sample * env * l.vol).toFloat()
            }
        }
        return ShortArray(totalSamples) { i -> (mix[i].coerceIn(-1f, 1f) * 32767f).roundToInt().toShort() }
    }

    private data class Layer(val isNoise: Boolean, val f0: Double, val f1: Double, val dur: Double, val type: String, val vol: Double, val at: Double)
}
