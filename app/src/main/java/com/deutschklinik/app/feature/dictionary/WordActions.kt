package com.deutschklinik.app.feature.dictionary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.SheetMode
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.dictionary.DictIndex
import com.deutschklinik.core.dictionary.Headword

/** Study as a card, add to a list, open the word's topic. */
@Composable
fun WordActions(index: DictIndex, e: Headword) {
    val app = LocalApp.current; val g = LocalGraph.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DkButton({ g.study.quickCard(e.word) }, kind = BtnKind.Primary, small = true, icon = "zap", text = tr("Study as a card", "Als Karte lernen"))
        DkButton({ g.study.wantToAdd(e.word) }, small = true, icon = "plus", text = tr("Add to list", "Zur Liste"))
        index.topic(e.topic)?.let { t -> DkButton({ app.open(Route.Category(t.id), Tab.Words) }, small = true, icon = topicIcon(t.id), text = t.label) }
    }
}

/** Asks for an entry with AI (`createAI()`); needs an account. */
@Composable
fun rememberEntryRequest(): (String) -> Unit {
    val app = LocalApp.current
    val g = LocalGraph.current
    return remember(app, g) {
        { word ->
            if (g.session == null) { app.presentSheet(SheetMode.SignIn); app.showToast(app.t("Sign in to suggest an entry.", "Bitte anmelden, um einen Eintrag vorzuschlagen.")) }
        }
    }
}
