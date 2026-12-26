package com.deutschklinik.app

import android.net.Uri
import androidx.core.content.edit
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.state.ThemePref
import com.deutschklinik.app.state.UiLang
import com.deutschklinik.app.state.WordsSection
import kotlinx.coroutines.launch

/** `deutschklinik://…` links, with the same names as the website's `#/…` pages. */
object Links {
    fun open(uri: Uri, graph: AppGraph) {
        if (!uri.scheme.equals("deutschklinik", ignoreCase = true)) return
        val app = graph.app
        val parts = uri.pathSegments.filter { it.isNotBlank() }
        fun page(route: Route, tab: Tab) { app.sheet = null; app.openFresh(route, tab) }
        fun root(tab: Tab) { app.sheet = null; app.popToRoot(tab); app.tab = tab }
        when (uri.host?.lowercase()) {
            "start" -> root(Tab.Start)
            "auth-callback" -> graph.scope.launch { graph.account.openAuthLink(uri.toString()) }
            "join", "invite" -> parts.firstOrNull()?.let { code -> graph.scope.launch { graph.account.openInvite(code) } }
            "search" -> { app.sheet = null; app.openWords(WordsSection.Search); app.pendingQuery = uri.getQueryParameter("q") }
            "cats", "topics" -> { app.sheet = null; app.openWords(WordsSection.Topics) }
            "lists" -> { app.sheet = null; app.openWords(WordsSection.Lists) }
            "decks", "cards" -> { app.sheet = null; app.openWords(WordsSection.Cards) }
            "list" -> parts.firstOrNull()?.let { page(Route.ListDetail(it), Tab.Words) }
            "study" -> parts.firstOrNull()?.let { page(Route.Study(it), Tab.Words) }
            "w", "word" -> parts.firstOrNull()?.let { page(Route.Word(it), Tab.Words) }
            "cat", "category" -> parts.firstOrNull()?.let { page(Route.Category(it), Tab.Words) }
            "g", "grammar", "v", "vocab" -> {
                val vocHost = uri.host!!.startsWith("v", true)
                val first = parts.firstOrNull()
                val n = first?.toIntOrNull()
                val isVocab = if (n != null) (graph.grammar.isVocabChapter(n) ?: (vocHost || n in 201..299)) else vocHost
                val tab = if (isVocab) Tab.Vocab else Tab.Grammar
                when {
                    first == null -> root(tab)
                    first == "fortschritt" || first == "progress" -> page(Route.Progress(tab == Tab.Vocab), tab)
                    n != null -> page(Route.Chapter(n, parts.getOrNull(1)), tab)
                    else -> root(tab)
                }
            }
            "film" -> parts.firstOrNull()?.toIntOrNull()?.let { page(Route.Film(it), Tab.Grammar) }
            "play" -> when (val sub = parts.firstOrNull()) {
                null -> root(Tab.Games)
                "join" -> page(Route.JoinGame(parts.getOrNull(1)), Tab.Games)
                "quizzes" -> page(Route.Quizzes, Tab.Games)
                "edit" -> page(parts.getOrNull(1)?.let { Route.QuizEditor(it) } ?: Route.Quizzes, Tab.Games)
                "solo", "host", "memory", "blitz", "gram" -> page(Route.GameSetup(sub), Tab.Games)
                else -> root(Tab.Games)
            }
            "settings" -> page(Route.Settings(), Tab.Start)
            "delete-account" -> page(Route.Settings(deleteAccount = true), Tab.Start)
            "privacy" -> page(Route.Privacy, Tab.Start)
            "live-classes" -> page(Route.LiveClasses, Tab.Start)
            "schule", "school" -> parts.firstOrNull()?.let { page(Route.School(it), Tab.Start) }
            "klasse", "classes" -> page(Route.Classes(parts.firstOrNull()), Tab.Start)
            "aufgaben", "assignments" -> page(Route.Assignments, Tab.Start)
            "kurs", "course" -> page(Route.Course((parts.firstOrNull() ?: "A1").uppercase()), Tab.Start)
            "admin" -> page(Route.Founder, Tab.Start)
            "confirm-email", "stop-email" -> if (parts.size >= 2) page(Route.EmailConfirm(parts[0], parts[1], uri.host.equals("stop-email", true)), Tab.Start)
            "theme" -> ThemePref.entries.firstOrNull { it.name.equals(parts.firstOrNull(), true) }?.let(app::chooseTheme)
            "debug-server" -> if (BuildConfig.DEBUG) { graph.prefs.edit(commit = true) { putBoolean("debug_server", parts.firstOrNull() == "on") }; android.os.Process.killProcess(android.os.Process.myPid()) }
            "debug-sign-in" -> if (BuildConfig.DEBUG && com.deutschklinik.app.state.AppConfig.testServer != null) graph.scope.launch { try { graph.account.signInThen("${parts.firstOrNull()}@example.test", "test-1234"); app.sheet = null } catch (e: Exception) { app.showToast(e.toString()) } }
            // debug-frame/800/1.0: this app only, drawn as on a screen 800 dp wide with text at 100 %; debug-frame/off ends it
            "debug-frame" -> if (BuildConfig.DEBUG) app.testFrame = parts.firstOrNull()?.toFloatOrNull()?.let { it to (parts.getOrNull(1)?.toFloatOrNull() ?: 1f) }
            "debug-offline" -> if (BuildConfig.DEBUG) graph.http.testOffline = parts.firstOrNull() == "on"
            "lang" -> UiLang.of(parts.firstOrNull())?.let(app::chooseLang)
        }
    }
}
