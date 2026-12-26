package com.deutschklinik.app.feature.dictionary

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.deutschklinik.app.net.Http
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.core.JsText
import com.deutschklinik.core.dictionary.DictText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * German audio. Words: a human recording from Wikimedia Commons first, then Deutschklinik's recorded voice, then the
 * phone's own German voice. Sentences: the recorded voice, then the phone's (`say()`, `playClip()`).
 */
class Speaker(private val context: Context, private val http: Http, private val scope: CoroutineScope) {
    /** What is heard or being fetched now: the word, or an example's key. */
    var playing by mutableStateOf<String?>(null); private set

    private val dir = File(context.cacheDir, "audio")
    private var player: ExoPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var job: Job? = null
    private val noRecording = HashSet<String>()

    fun word(w: String) {
        val text = DictText.plainWord(w)
        start(text, text) { (if (text.none(JsText::isSpace) && text !in noRecording) commons(text) else null) ?: clip(text) }
    }

    fun sentence(text: String, key: String = text) = start(key, text) { clip(text) }

    /** A word with its own recording; without one, or offline, the recorded voice or the phone's. */
    fun recording(url: String?, label: String) = start(label, label) { url?.takeIf { it.startsWith("https://") }?.let { fetch(it, "r-" + hash("MD5", it), 4000) } ?: clip(label) }

    /** Loads a word's recording ahead, so the button answers at once. */
    fun warm(w: String) { val t = DictText.plainWord(w); if (t.isNotEmpty() && t.none(JsText::isSpace) && t !in noRecording) scope.launch { commons(t) } }

    private fun start(key: String, text: String, find: suspend () -> File?) {
        if (playing == key) { stop(); return }
        stop()
        if (text.isBlank()) return
        playing = key
        job = scope.launch {
            val f = find()
            if (f != null) play(f) else voice(text)
        }
    }

    fun stop() {
        job?.cancel(); job = null
        player?.stop(); tts?.stop()
        playing = null
    }

    fun release() { stop(); player?.release(); player = null; tts?.shutdown(); tts = null; ttsReady = false }

    private suspend fun commons(w: String): File? {
        val f = fetch(commonsUrl(w), "c-" + hash("MD5", w), 2500)
        if (f == null && online) noRecording.add(w)
        return f
    }
    private suspend fun clip(text: String): File? = fetch(clipUrl(text), "d-" + clipName(text), 8000)

    private var online = true
    private suspend fun fetch(url: String, name: String, patience: Long): File? = withContext(Dispatchers.IO) {
        val f = File(dir, name)
        if (f.length() > 256) return@withContext f
        online = true
        val r = withTimeoutOrNull(patience) { attempt { http.send(okhttp3.Request.Builder().url(url).build()) }.onFailure { online = false }.getOrNull() } ?: run { online = false; return@withContext null }
        if (!r.ok || r.body.size <= 256) return@withContext null
        attempt {
            dir.mkdirs()
            File(dir, "$name.part").apply { writeBytes(r.body) }.renameTo(f)
            // The cache keeps the 600 clips heard last.
            dir.listFiles()?.takeIf { it.size > 700 }?.sortedByDescending { it.lastModified() }?.drop(600)?.forEach { it.delete() }
        }
        f.takeIf { it.exists() }
    }

    @OptIn(UnstableApi::class)
    private fun play(f: File) {
        val p = player ?: ExoPlayer.Builder(context).build().also { p ->
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            p.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) playing = null }
                override fun onPlayerError(error: PlaybackException) { playing = null }
            })
            player = p
        }
        p.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(f)))
        p.prepare(); p.play()
    }

    private fun voice(text: String) {
        val key = playing
        fun say(t: TextToSpeech) {
            t.setSpeechRate(.9f)
            if (t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "dk") != TextToSpeech.SUCCESS) playing = null
        }
        tts?.let { if (ttsReady) say(it) else playing = null; return }
        tts = TextToSpeech(context) { status ->
            scope.launch {
                val t = tts
                if (status != TextToSpeech.SUCCESS || t == null || t.setLanguage(Locale.GERMANY) < TextToSpeech.LANG_AVAILABLE) { playing = null; return@launch }
                ttsReady = true
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { scope.launch { playing = null } }
                    @Deprecated("Deprecated in Java") override fun onError(id: String?) { scope.launch { playing = null } }
                })
                if (playing == key) say(t)
            }
        }
    }

    companion object {
        private const val VOICE = "de-DE-SeraphinaMultilingualNeural"
        private fun hash(kind: String, s: String) = MessageDigest.getInstance(kind).digest(s.encodeToByteArray()).joinToString("") { "%02x".format(it) }
        private fun clipName(text: String) = hash("SHA-256", "$VOICE\n$text").take(32)
        fun clipUrl(text: String) = "${AppConfig.MEDIA}/audio/v1/${clipName(text)}.mp3"

        /** Straight to the file by its MD5 path; asking Commons for it would cost two redirects. */
        fun commonsUrl(w: String): String {
            val f = "De-$w.ogg".replace(' ', '_'); val h = hash("MD5", f)
            return "https://upload.wikimedia.org/wikipedia/commons/${h[0]}/${h.take(2)}/" + java.net.URLEncoder.encode(f, "UTF-8").replace("+", "%20")
        }
    }
}
