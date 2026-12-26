package com.deutschklinik.app.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.deutschklinik.app.AppGraph
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.feature.account.Gated
import com.deutschklinik.app.feature.account.MailConfirmScreen
import com.deutschklinik.app.feature.account.SettingsScreen
import com.deutschklinik.app.feature.dictionary.SearchScreen
import com.deutschklinik.app.feature.dictionary.TopicScreen
import com.deutschklinik.app.feature.dictionary.WordScreen
import com.deutschklinik.app.feature.film.FilmScreen
import com.deutschklinik.app.feature.grammar.ChapterScreen
import com.deutschklinik.app.feature.grammar.OverviewScreen
import com.deutschklinik.app.feature.grammar.ProgressScreen
import com.deutschklinik.app.feature.home.CourseScreen
import com.deutschklinik.app.feature.home.HomeScreen
import com.deutschklinik.app.feature.study.DecksPage
import com.deutschklinik.app.feature.study.ListPage
import com.deutschklinik.app.feature.study.ListsPage
import com.deutschklinik.app.feature.study.StudyPage
import com.deutschklinik.app.feature.study.TopicsPage
import com.deutschklinik.app.feature.study.WordsTabs
import com.deutschklinik.app.state.Feature
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.state.WordsSection

/** Which tabs are shown: visitors get Home, Search and Games, members all five. */
fun tabsFor(g: AppGraph): List<Tab> {
    val a = g.account
    return listOfNotNull(
        Tab.Start, Tab.Words, Tab.Vocab.takeIf { a.signedIn && !a.isOff(Feature.Vocab) }, Tab.Grammar.takeIf { a.signedIn && !a.isOff(Feature.Grammar) }, Tab.Games.takeIf { !a.isOff(Feature.Games) },
    )
}

/** The signed-in person's name for the header, or null for visitors. */
fun headerAccount(g: AppGraph): String? = g.account.user?.email

@Composable
fun Screen(route: Route) {
    when (route) {
        is Route.Root -> when (route.tab) {
            Tab.Start -> HomeScreen()
            Tab.Words -> WordsRoot()
            Tab.Vocab -> Gated(Feature.Vocab) { OverviewScreen(true) }
            Tab.Grammar -> Gated(Feature.Grammar) { OverviewScreen(false) }
            else -> ComingScreen(route.tab.name)
        }
        is Route.Word -> WordScreen(route.word)
        is Route.Category -> TopicScreen(route.id)
        is Route.Chapter -> ChapterGate(route.n) { ChapterScreen(route) }
        is Route.Progress -> Gated(if (route.vocab) Feature.Vocab else Feature.Grammar) { ProgressScreen(route.vocab) }
        is Route.ListDetail -> Gated(Feature.Lists) { ListPage(route.id) }
        is Route.Study -> Gated(Feature.Cards) { StudyPage(route.deckId) }
        is Route.Course -> CourseScreen(route.level)
        is Route.Film -> ChapterGate(route.chapter) { FilmScreen(route.chapter) }
        is Route.Settings -> SettingsScreen(route)
        is Route.EmailConfirm -> MailConfirmScreen(route)
        else -> ComingScreen(route.toString())
    }
}

/** Grammar and vocabulary chapters share their numbers; which part must be open depends on the chapter. */
@Composable
private fun ChapterGate(n: Int, content: @Composable () -> Unit) = Gated(if (LocalGraph.current.grammar.catalog?.chapters?.get(n)?.vocab == true) Feature.Vocab else Feature.Grammar, content)

@Composable
private fun WordsRoot() = when (LocalApp.current.wordsSection) {
    WordsSection.Search -> SearchScreen { WordsTabs() }
    WordsSection.Topics -> TopicsPage()
    WordsSection.Lists -> Gated(Feature.Lists) { ListsPage() }
    WordsSection.Cards -> Gated(Feature.Cards) { DecksPage() }
}

@Composable
private fun ComingScreen(name: String) = Page { PageTitle(name); Text("…", color = Dk.c.mut) }
