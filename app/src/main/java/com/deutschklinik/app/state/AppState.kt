package com.deutschklinik.app.state

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.core.content.edit
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class UiLang {
    En, De;
    fun t(en: String, de: String) = if (this == En) en else de
    val code: String get() = if (this == En) "en" else "de"
    companion object { fun of(code: String?) = when (code) { "en" -> En; "de" -> De; else -> null } }
}

enum class ThemePref { System, Light, Dark }

/** The bottom bar: one row. *Words* holds Search, Topics, Lists and Cards; visitors see Home, Search and Games. */
enum class Tab(val icon: String) {
    Start("house"), Words("search"), Vocab("book-a"), Grammar("book-open-text"), Games("gamepad-2");
}

enum class WordsSection { Search, Topics, Lists, Cards }

/** Pages opened on top of a tab. Serializable, so the open page survives when Android stops the app. */
@Serializable
sealed interface Route : NavKey {
    @Serializable data class Root(val tab: Tab) : Route
    @Serializable data object Privacy : Route
    @Serializable data object LiveClasses : Route
    @Serializable data class Settings(val deleteAccount: Boolean = false) : Route
    @Serializable data class EmailConfirm(val userId: String, val token: String, val stop: Boolean) : Route
    @Serializable data class Category(val id: String) : Route
    @Serializable data class Word(val word: String) : Route
    @Serializable data class Chapter(val n: Int, val part: String? = null) : Route
    @Serializable data class Progress(val vocab: Boolean) : Route
    @Serializable data class ListDetail(val id: String) : Route
    @Serializable data class Study(val deckId: String) : Route
    @Serializable data class GameSetup(val kind: String) : Route
    @Serializable data class GamePlay(val kind: String) : Route
    @Serializable data class JoinGame(val pin: String? = null) : Route
    @Serializable data object Quizzes : Route
    @Serializable data class QuizEditor(val id: String) : Route
    @Serializable data class School(val orgId: String) : Route
    @Serializable data class Classes(val orgId: String? = null) : Route
    @Serializable data object Assignments : Route
    @Serializable data class Course(val level: String) : Route
    @Serializable data class Film(val chapter: Int) : Route
    @Serializable data class Watch(val chapter: Int) : Route
    @Serializable data class SawWorkshop(val chapter: Int) : Route
    @Serializable data class Speak(val chapter: Int) : Route
    @Serializable data object Founder : Route
}

enum class SheetMode { SignIn, SignUp, Reset, NewPassword, Me }

/** What the whole app shares: language, theme, the open tab with its pages, the account sheet and the toast. */
class AppState(private val prefs: SharedPreferences) {
    var lang by mutableStateOf(UiLang.of(prefs.getString("lang", null)) ?: UiLang.En); private set
    var theme by mutableStateOf(ThemePref.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemePref.System); private set

    /** Debug builds only: screen width in dp and text size, to look at other screens on one emulator. */
    var testFrame by mutableStateOf<Pair<Float, Float>?>(null)

    var tab by mutableStateOf(Tab.Start)
    var wordsSection by mutableStateOf(WordsSection.Search)
    private val stacks: Map<Tab, SnapshotStateList<NavKey>> = Tab.entries.associateWith { mutableStateListOf(Route.Root(it)) }

    var sheet by mutableStateOf<SheetMode?>(null)
    var sheetEmail by mutableStateOf("")
    var toast by mutableStateOf<String?>(null); private set
    var toastId by mutableIntStateOf(0); private set
    /** The role chosen on the home page before the sign-up form opens (`KONTO.signupAs`). */
    var signUpRole by mutableStateOf("learner")
    /** A lookup from the home page's search field. */
    var pendingQuery by mutableStateOf<String?>(null)
    /** Increased when the open tab is tapped again: its page scrolls to the top. */
    var scrollToTop by mutableIntStateOf(0); private set

    fun t(en: String, de: String) = lang.t(en, de)

    fun chooseLang(next: UiLang) { lang = next; prefs.edit { putString("lang", next.code) } }
    fun toggleLang() = chooseLang(if (lang == UiLang.En) UiLang.De else UiLang.En)
    fun chooseTheme(next: ThemePref) { theme = next; prefs.edit { putString("theme", next.name) } }
    fun toggleTheme(systemDark: Boolean) = chooseTheme(
        when (theme) {
            ThemePref.System -> if (systemDark) ThemePref.Light else ThemePref.Dark
            ThemePref.Light -> ThemePref.Dark
            ThemePref.Dark -> ThemePref.Light
        }
    )

    fun stack(tab: Tab): SnapshotStateList<NavKey> = stacks.getValue(tab)

    fun selectTab(next: Tab) {
        if (tab == next) { if (stack(next).size > 1) popToRoot(next) else scrollToTop++ } else tab = next
    }

    fun popToRoot(which: Tab) { val s = stack(which); if (s.size > 1) s.removeRange(1, s.size) }

    fun open(route: Route, on: Tab = tab) {
        val s = stack(on)
        if (s.lastOrNull() != route) s.add(route)
        tab = on
    }

    /** Opens [route] as the only page of a tab: links and "Weitermachen". */
    fun openFresh(route: Route, on: Tab) { popToRoot(on); open(route, on) }

    fun back(): Boolean {
        val s = stack(tab)
        return when {
            s.size > 1 -> { s.removeAt(s.lastIndex); true }
            tab != Tab.Start -> { tab = Tab.Start; true }
            else -> false
        }
    }

    fun openWords(section: WordsSection) { wordsSection = section; popToRoot(Tab.Words); tab = Tab.Words }

    /** The chapter a game is started for (`GRAM.practice()`). */
    var practiceChapter by mutableStateOf<Int?>(null)
    /** Chosen words of a C1 topic: the game asks only for these. */
    var practiceWords by mutableStateOf<List<String>>(emptyList())
    fun practiceWords(chapter: Int, ids: List<String>) { practice(chapter, false); practiceWords = ids }
    fun practice(chapter: Int, live: Boolean) { practiceChapter = chapter; practiceWords = emptyList(); openFresh(Route.GameSetup(if (live) "host" else "solo"), Tab.Games) }

    fun showToast(message: String) { toast = message; toastId++ }
    fun clearToast(id: Int) { if (id == toastId) toast = null }

    fun presentSheet(mode: SheetMode, email: String = "") { sheetEmail = email; sheet = mode }

    // --- surviving a stop by the system ---
    @Serializable
    private data class Saved(val tab: Tab, val section: WordsSection, val stacks: Map<Tab, List<Route>>)

    fun save(): String = Json.encodeToString(Saved.serializer(), Saved(tab, wordsSection, stacks.mapValues { (_, s) ->
        s.filterIsInstance<Route>().filterNot { it is Route.GamePlay || it is Route.Film || it is Route.Watch || it is Route.SawWorkshop }
    }))

    fun restore(json: String?) {
        val saved = try { json?.let { Json.decodeFromString(Saved.serializer(), it) } } catch (_: Exception) { null } ?: return
        for ((t, routes) in saved.stacks) {
            val s = stack(t)
            if (s.size == 1 && routes.firstOrNull() == Route.Root(t)) s.addAll(routes.drop(1))
        }
        tab = saved.tab; wordsSection = saved.section
    }
}
