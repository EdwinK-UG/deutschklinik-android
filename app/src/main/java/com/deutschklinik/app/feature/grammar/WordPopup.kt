package com.deutschklinik.app.feature.grammar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.feature.dictionary.SpeakButton
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.WordsSection
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkShapeLg
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.dictionary.DefinitionParser
import com.deutschklinik.core.dictionary.Headword
import com.deutschklinik.core.grammar.Lemmas

/** A tapped word and where it stands on the screen. */
data class TappedWord(val word: String, val at: Rect)

/** `pop()`: what the dictionary knows about a tapped word, right below it. */
@Composable
fun WordPopup(tap: TappedWord, lemmas: Map<String, List<String>>, onClose: () -> Unit) {
    val g = LocalGraph.current; val app = LocalApp.current; val c = Dk.c
    var entry by remember(tap) { mutableStateOf<Headword?>(null) }; var gloss by remember(tap) { mutableStateOf<String?>(null) }; var state by remember(tap) { mutableStateOf(0) }; var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(tap, again) {
        state = 0
        if (!g.dictionary.ensureCore()) { state = 3; return@LaunchedEffect }
        val index = g.dictionary.index!!; val e = Lemmas.candidates(tap.word, lemmas).firstOrNull(index::contains)?.let(index::entry)
        entry = e; state = if (e == null) 2 else 1
        if (e != null) { g.speaker.warm(e.word); gloss = attempt { DefinitionParser.gloss(g.dictionary.definition(e).html) }.getOrNull().orEmpty() }
    }
    val place = remember(tap) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val m = 24; val x = (tap.at.center.x - popupContentSize.width / 2f).toInt().coerceIn(m, maxOf(m, windowSize.width - popupContentSize.width - m))
                val below = tap.at.bottom.toInt() + 14; val above = tap.at.top.toInt() - popupContentSize.height - 14
                return IntOffset(x, if (below + popupContentSize.height > windowSize.height - m && above > m) above else below)
            }
        }
    }
    Popup(place, onClose, PopupProperties(focusable = true)) {
        Column(Modifier.widthIn(min = 180.dp, max = 320.dp).shadow(14.dp, DkShapeLg).clip(DkShapeLg).background(c.card).border(1.dp, c.line, DkShapeLg).padding(horizontal = 15.dp, vertical = 13.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            val e = entry
            when {
                state == 0 -> Text(tr("Loading the dictionary …", "Wörterbuch wird geladen …"), color = c.mut, style = DkType.sub)
                state == 3 -> { Text(tr("The dictionary could not be loaded.", "Wörterbuch konnte nicht geladen werden."), color = c.mut, style = DkType.sub); DkButton({ again++ }, small = true, icon = "rotate-ccw", text = tr("Try again", "Erneut versuchen")) }
                e == null -> {
                    Text(tap.word, color = c.fg, style = DkType.fraunces(20f, FontWeight.Bold)); Text(tr("No entry of its own – perhaps an inflected form.", "Kein eigener Eintrag – vielleicht eine gebeugte Form."), Modifier.padding(vertical = 6.dp), color = c.mut, style = DkType.inter(14.4f))
                    DkButton({ onClose(); app.pendingQuery = tap.word; app.openWords(WordsSection.Search) }, small = true, icon = "search", text = tr("Search", "Suchen"))
                }
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (e.article.isNotEmpty()) Text(e.article, color = c.article(e.article), style = DkType.fraunces(20f, FontWeight.Bold))
                        Text(e.plain, Modifier.weight(1f, fill = false), color = c.fg, style = DkType.fraunces(20f, FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        SpeakButton(g.speaker.playing == e.plain, tr("Listen", "Anhören")) { g.speaker.word(e.word) }
                    }
                    Text(e.posLabel.uppercase(), color = c.faint, style = DkType.inter(11.5f, FontWeight.SemiBold, 1.4f, .05.em))
                    Text(gloss ?: tr("Loading the meaning …", "Bedeutung wird geladen …"), Modifier.padding(top = 5.dp, bottom = 6.dp), color = c.mut, style = DkType.inter(14.4f))
                    DkButton({ onClose(); app.open(Route.Word(e.word)) }, kind = BtnKind.Primary, small = true, icon = "book-open", text = tr("Open in the dictionary", "Im Wörterbuch öffnen"))
                }
            }
        }
    }
}
