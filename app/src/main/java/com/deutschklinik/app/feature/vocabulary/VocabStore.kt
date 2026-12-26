package com.deutschklinik.app.feature.vocabulary

import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.deutschklinik.app.AppGraph
import com.deutschklinik.app.feature.grammar.OpenChapter
import com.deutschklinik.app.net.AppJson
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.Feature
import com.deutschklinik.core.account.Cards
import com.deutschklinik.core.vocabulary.Topic
import com.deutschklinik.core.vocabulary.WorldQuestion
import com.deutschklinik.core.vocabulary.WorldRound
import com.deutschklinik.core.vocabulary.WorldWord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.WeakHashMap

/** What the vocabulary pages need besides the lesson itself: words marked as known, drawings, rounds, cards. */
class VocabStore(private val g: AppGraph) {
    // One page's state lives as long as its open chapter, so turning the phone or a look at another tab changes nothing.
    private val topics = WeakHashMap<OpenChapter, TopicState>(); private val worlds = WeakHashMap<OpenChapter, WorldState>()
    fun topicState(o: OpenChapter): TopicState? = topics[o]
    fun worldState(o: OpenChapter): WorldState? = worlds[o]

    /** Reads the topic; its state is then in [topicState] or [worldState]. */
    suspend fun open(o: OpenChapter) {
        if (o in topics || o in worlds) return
        val text = g.grammar.vocabulary(o.n); val t = withContext(Dispatchers.Default) { AppJson.decodeFromString<Topic>(text) }
        if (t.version == 2) worlds[o] = WorldState(t) else topics[o] = TopicState(t)
    }

    // --- "Kenne ich": stays on the device, as on the website (`gd_vknown`) ---
    private val type = MapSerializer(String.serializer(), SetSerializer(String.serializer()))
    private var marks by mutableStateOf(g.files.readText(KNOWN)?.let { t -> try { AppJson.decodeFromString(type, t) } catch (_: Exception) { null } }.orEmpty())
    fun known(n: Int): Set<String> = marks["$n"].orEmpty()
    fun mark(n: Int, word: String, on: Boolean) {
        marks = marks + ("$n" to if (on) known(n) + word else known(n) - word); val text = AppJson.encodeToString(type, marks)
        g.scope.launch(Dispatchers.IO) { attempt { g.files.writeText(KNOWN, text) } }
    }

    // --- flashcards ---
    /** The big dictionary's name for a word: "Bank¹" for "Bank"; null when it has no entry. */
    suspend fun inDictionary(w: String): String? { if (!g.dictionary.ensureCore()) return null; val i = g.dictionary.index ?: return null; return if (i.contains(w)) i.entry(w)?.word ?: w else "$w¹".takeIf(i::contains) }

    suspend fun toCards(t: Topic, words: List<String>, label: String) {
        val app = g.app; if (!g.study.allowed(Feature.Cards)) return
        if (words.isEmpty()) { app.showToast("Alle Wörter sind markiert – super!"); return }
        if (!g.dictionary.ensureCore()) { app.showToast("Wörterbuch konnte nicht geladen werden. Bitte erneut versuchen."); return }
        val have = words.mapNotNull { inDictionary(it) }; if (have.isEmpty()) { app.showToast("Diese Wörter gibt es nicht als Lernkarten."); return }
        val name = "Wortschatz ${t.level} · ${t.title}" + if (label.isEmpty()) "" else " · $label"
        val new = g.study.put(name, have.associateWith { emptyMap() })
        app.showToast(if (new > 0) "$new Lernkarten im Stapel „$name“" else "Diese Wörter sind schon im Stapel.")
    }

    /** C1 words go onto cards with everything the website stores there (`createVocabularyDeck()`). */
    fun worldCards(t: Topic, words: List<WorldWord>) {
        if (words.isEmpty() || !g.study.allowed(Feature.Cards)) return
        val new = g.study.put("C1 Wortwelt · ${t.title}", words.associate { w -> "@c1/${w.id}" to mapOf("vocabulary" to (w.payload ?: JsonObject(emptyMap()))) }, mapOf("vocabularyVersion" to JsonPrimitive(2)), mapOf("chapter" to JsonPrimitive(t.n)))
        g.app.showToast(if (new > 0) "$new Wörter als Lernkarten gespeichert." else "Diese Wörter sind bereits im Stapel.")
    }

    // --- C1: drawings are made one by one when they come into view ---
    private val art = LruCache<String, String>(400)
    fun drawn(key: String): String? = art.get(key)
    suspend fun draw(key: String, make: suspend () -> String?): String? = drawn(key) ?: attempt { make() }.getOrNull()?.also { art.put(key, it) }

    suspend fun questions(n: Int, r: WorldRound): List<WorldQuestion> = AppJson.decodeFromString(ListSerializer(WorldQuestion.serializer()), g.grammar.worldQuestions(n, r.wordIds, r.wordIds.size, if (r.mode == "context") "context" else "meaning"))

    private companion object { const val KNOWN = "vknown.json" }
}
