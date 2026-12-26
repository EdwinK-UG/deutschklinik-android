package com.deutschklinik.app.feature.study

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.edit
import com.deutschklinik.app.AppGraph
import com.deutschklinik.app.net.AppJson
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.net.json
import com.deutschklinik.app.state.Feature
import com.deutschklinik.app.state.FeatureMode
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.state.WordsSection
import com.deutschklinik.core.account.Cards
import com.deutschklinik.core.dictionary.DictText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What a visitor wanted to save before signing in (`pendingSave`): a word, or a whole topic. */
@Serializable
data class SaveWish(val word: String? = null, val topic: String? = null)

/** What learners do with word lists and flashcards (`index.html:1400-1700`). Every change is on the device at once; [com.deutschklinik.app.feature.account.StudyStore] sends it. */
class StudyActions(private val g: AppGraph) {
    private val study get() = g.account.study
    private val app get() = g.app
    /** A visitor's wish, the question whether to make an account for it, and the word a list is being chosen for. */
    var wish by mutableStateOf<SaveWish?>(null); private set
    var asking by mutableStateOf(false)
    var adding by mutableStateOf<String?>(null)
    private fun now() = System.currentTimeMillis()
    private fun id(): String = buildString { repeat(7) { append(ALPHABET.random()) } }

    val lists: Map<String, JsonObject> get() = study.lists.objects()
    val decks: Map<String, JsonObject> get() = study.decks.objects()
    private fun JsonObject.objects() = LinkedHashMap<String, JsonObject>().also { m -> for ((k, v) in this) if (v is JsonObject) m[k] = v }

    private fun editLists(change: MutableMap<String, JsonElement>.() -> Unit) = store("lists", study.lists, change)
    private fun editDecks(change: MutableMap<String, JsonElement>.() -> Unit) = store("decks", study.decks, change)
    private fun store(key: String, old: JsonObject, change: MutableMap<String, JsonElement>.() -> Unit) {
        study.edit(key, JsonObject(LinkedHashMap(old).apply(change)))
        if (study.storageFull) app.showToast(app.t("Device storage is full. Keep the app open until your work syncs.", "Gerätespeicher voll. Bitte die App offen lassen, bis deine Änderungen synchronisiert sind."))
    }

    /** May lists or cards be used? If not, their page opens and says why. */
    fun allowed(f: Feature): Boolean {
        if (g.account.can(f)) return true
        app.openWords(if (f == Feature.Lists) WordsSection.Lists else WordsSection.Cards); return false
    }

    /** Lists belong to an account: a visitor is asked to create one first (`needAccount()`). */
    private fun needsAccount(wish: SaveWish): Boolean {
        if (g.account.signedIn || (!g.account.can(Feature.Lists) && g.site.settings.mode(Feature.Lists) == FeatureMode.Off)) return false
        this.wish = wish; asking = true; return true
    }

    fun dropWish() { wish = null }
    /** The new account must confirm its address first: the wish waits an hour (`until`). */
    fun keepWish() { val w = wish ?: return; g.prefs.edit { putString(WISH, AppJson.encodeToString(SaveWish.serializer(), w)); putLong("${WISH}_until", now() + 3_600_000) } }

    init { g.account.onChange.add { u -> if (u != null) resume(u.id) else { asking = false; adding = null } } }

    /** After signing in: back to the word or topic, and on with saving it. */
    private fun resume(user: String) {
        val kept = g.prefs.getString(WISH, null)?.takeIf { g.prefs.getLong("${WISH}_until", 0) > now() }?.let { t -> attempt { AppJson.decodeFromString(SaveWish.serializer(), t) }.getOrNull() }
        val w = wish ?: kept; g.prefs.edit { remove(WISH); remove("${WISH}_until") }; wish = null; asking = false; if (w == null) return
        g.scope.launch {
            withTimeoutOrNull(120_000) { snapshotFlow { app.sheet == null && g.account.profile != null && !g.account.askGuestImport && !g.account.askLevel }.first { it } } ?: return@launch
            if (g.account.user?.id != user) return@launch
            w.word?.let { app.openFresh(Route.Word(it), Tab.Words); if (g.account.can(Feature.Lists)) adding = it }
            w.topic?.let { app.openFresh(Route.Category(it), Tab.Words) }
        }
    }

    // --- lists ---
    fun wantToAdd(word: String) { if (!needsAccount(SaveWish(word = word)) && allowed(Feature.Lists)) adding = word }

    fun createList(name: String, words: List<String> = emptyList()): String {
        val id = id()
        editLists { put(id, JsonObject(json("name" to name.trim().ifEmpty { app.t("Untitled list", "Unbenannte Liste") }, "words" to JsonArray(words.map(::JsonPrimitive)), "created" to now()))) }
        return id
    }
    private fun change(id: String, vararg p: Pair<String, JsonElement>) { val l = lists[id] ?: return; editLists { put(id, JsonObject(l + p)) } }
    fun renameList(id: String, name: String) { if (name.isNotBlank()) change(id, "name" to JsonPrimitive(name.trim())) }
    fun deleteList(id: String) = editLists { remove(id) }
    fun remove(id: String, word: String) { val l = lists[id] ?: return; change(id, "words" to JsonArray(Cards.words(l).filter { it != word }.map(::JsonPrimitive))) }
    fun add(id: String, word: String) {
        val l = lists[id] ?: return; val words = Cards.words(l)
        if (word !in words) change(id, "words" to JsonArray((words + word).map(::JsonPrimitive)))
        app.showToast(app.t("Added to “${Cards.name(l)}”", "Zu „${Cards.name(l)}“ hinzugefügt"))
    }

    fun saveTopic(topic: String, name: String, words: List<String>) {
        if (needsAccount(SaveWish(topic = topic)) || !allowed(Feature.Lists)) return
        val id = createList(name, words)
        app.showToast(app.t("List “$name” saved", "Liste „$name“ gespeichert")); app.openWords(WordsSection.Lists); app.open(Route.ListDetail(id), Tab.Words)
    }

    // --- cards ---
    private fun deck(name: String, cards: Map<String, JsonElement>, more: Map<String, JsonElement> = emptyMap()) = JsonObject(json("name" to name, "cards" to JsonObject(cards), "created" to now()) + more)
    fun study(id: String) { app.openWords(WordsSection.Cards); app.open(Route.Study(id), Tab.Words) }

    fun cardsFromList(name: String, words: List<String>) {
        if (!allowed(Feature.Cards)) return
        if (words.isEmpty()) { app.showToast(app.t("No words selected", "Keine Wörter gewählt")); return }
        val id = id(); editDecks { put(id, deck(name, words.associateWith { Cards.new(now()) })) }
        app.showToast("${words.size} " + if (words.size == 1) app.t("card created", "Karte erstellt") else app.t("cards created", "Karten erstellt")); study(id)
    }

    /** One word into the deck "Schnell-Lernen" (`quickCard()`). */
    fun quickCard(word: String) {
        if (!allowed(Feature.Cards)) return
        put(QUICK, mapOf(word to emptyMap()))
        app.showToast(app.t("“${DictText.plainWord(word)}” is ready to study", "„${DictText.plainWord(word)}“ zur Lern-Session"))
    }

    /** Adds cards to the deck called [name]; it is made if there is none. Cards that are already there keep their progress. Says how many are new, then opens the deck. */
    fun put(name: String, cards: Map<String, Map<String, JsonElement>>, mark: Map<String, JsonElement> = emptyMap(), more: Map<String, JsonElement> = emptyMap()): Int {
        val old = decks.entries.firstOrNull { (_, d) -> Cards.name(d) == name && mark.all { (k, v) -> d[k] == v } }
        val id = old?.key ?: id(); val have = old?.value?.let(Cards::cards) ?: JsonObject(emptyMap())
        val new = cards.filterKeys { it !in have }.mapValues { (_, extra) -> Cards.new(now(), extra) }
        if (old == null || new.isNotEmpty()) editDecks { put(id, if (old == null) deck(name, new, mark + more) else JsonObject(old.value + ("cards" to JsonObject(have + new)))) }
        study(id); return new.size
    }

    fun deleteDeck(id: String) = editDecks { remove(id) }
    fun answer(id: String, card: String, grade: Cards.Grade) {
        val d = decks[id] ?: return; val cards = Cards.cards(d); val c = cards[card] as? JsonObject ?: return
        editDecks { put(id, JsonObject(d + ("cards" to JsonObject(cards + (card to Cards.grade(c, grade, now())))))) }
    }

    companion object { const val QUICK = "Schnell-Lernen"; private const val WISH = "wish"; private const val ALPHABET = "0123456789abcdefghijklmnopqrstuvwxyz" }
}
