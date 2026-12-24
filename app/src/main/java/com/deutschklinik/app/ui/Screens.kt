package com.deutschklinik.app.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.deutschklinik.app.AppGraph
import com.deutschklinik.app.feature.dictionary.SearchScreen
import com.deutschklinik.app.feature.dictionary.TopicScreen
import com.deutschklinik.app.feature.dictionary.WordScreen
import com.deutschklinik.app.feature.home.HomeScreen
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.Tab

/** Which tabs are shown: visitors get Home, Search and Games, members all five. */
fun tabsFor(g: AppGraph): List<Tab> = listOf(Tab.Start, Tab.Words, Tab.Games)

/** The signed-in person's name for the header, or null for visitors. */
fun headerAccount(g: AppGraph): String? = null

@Composable
fun Screen(route: Route) {
    when (route) {
        is Route.Root -> when (route.tab) {
            Tab.Start -> HomeScreen()
            Tab.Words -> WordsRoot()
            else -> ComingScreen(route.tab.name)
        }
        is Route.Word -> WordScreen(route.word)
        is Route.Category -> TopicScreen(route.id)
        else -> ComingScreen(route.toString())
    }
}

@Composable
private fun WordsRoot() = SearchScreen()

@Composable
private fun ComingScreen(name: String) = Page { PageTitle(name); Text("…", color = Dk.c.mut) }
