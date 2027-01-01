package com.deutschklinik.app.feature.grammar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.ui.*
import com.deutschklinik.core.grammar.LivNumberPractice
import com.deutschklinik.core.grammar.LivNumberPractice.Focus
import com.deutschklinik.core.grammar.LivNumberPractice.Phase

/** The pilot is an ungraded chapter activity. Only its own prompts count. */
@Composable
internal fun LivNumberCard(o: OpenChapter) {
    val app = LocalApp.current
    val c = Dk.c
    val practice = o.numberPractice ?: remember(o) { LivNumberPractice() }
    if (practice.phase == Phase.Dismissed) return
    val item = practice.question
    val next = { if (o.numberPractice == null || o.numberPractice == practice) o.numberPractice = practice.advance() }
    Column(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(DkShapeLg).background(c.card)
            .border(1.dp, c.line, DkShapeLg).padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(app.t("Liv · Extra practice · No grade", "Liv · Zusatzübung · Ohne Note"), color = c.ac, style = DkType.sub)
        if (item != null) {
            val index = practice.round.indexOf(item)
            Text("${index + 1} / ${practice.round.size}   ${item.stem}", color = c.fg, style = DkType.fraunces(21f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (verb in listOf("ist", "sind")) {
                    DkButton({
                        o.numberPractice = (o.numberPractice ?: practice).answer(item.id, verb)
                    }, text = verb)
                }
            }
        } else when (practice.phase) {
            Phase.Ready -> {
                Text(app.t("One or more? Try four short sentences.", "Eine oder mehrere? Vier kurze Sätze."), color = c.fg)
                DkButton(next, kind = BtnKind.Primary, text = app.t("Practise ist and sind", "ist und sind üben"))
            }
            Phase.Offer -> {
                Text(app.t("Would a picture help you choose the verb?", "Hilft dir ein Bild bei der Wahl des Verbs?"), color = c.fg)
                DkButton(next, kind = BtnKind.Primary, text = app.t("Show me", "Bild zeigen"))
            }
            Phase.Compare -> {
                for (count in practice.counts) key(count) { CupScene(count, practice.alternate) }
                val rule = when (practice.focus) {
                    Focus.Singular -> app.t("Just one cup? Use “ist” here.", "Nur eine Tasse? Hier passt „ist“.")
                    Focus.Plural -> app.t("Two cups? Use “sind” here.", "Zwei Tassen? Hier passt „sind“.")
                    else -> app.t("Use “ist” for one cup and “sind” for two.", "Eine Tasse braucht „ist“, zwei Tassen brauchen „sind“.")
                }
                Text(rule, color = c.fg)
                DkButton(next, kind = BtnKind.Primary, text = app.t("Try two new sentences", "Zwei neue Sätze probieren"))
            }
            Phase.Summary -> {
                val score = practice.round.count { practice.first[it.id] == true }
                Text(app.t("First try", "Erster Versuch") + " · $score / ${practice.round.size}", color = c.fg)
                for (prompt in practice.round) {
                    val label = if (practice.first[prompt.id] == true) app.t("Correct", "Richtig") else app.t("Review", "Wiederholen")
                    Text("$label · ${prompt.solution}", color = c.fg)
                }
            }
            else -> Unit
        }
        if (practice.phase != Phase.Ready) {
            DkButton({ o.numberPractice = practice.dismiss() }, text = app.t("Back to lesson", "Zurück zur Lektion"))
        }
    }
}

@Composable
private fun CupScene(count: Int, alternate: Boolean) {
    val reduced = LocalReducedMotion.current
    val slide = remember(count, reduced) { Animatable(if (reduced || count == 1) 0f else 240f) }
    LaunchedEffect(slide) { if (slide.value != 0f) slide.animateTo(0f, tween(750)) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.fillMaxWidth().height(88.dp).clip(DkShapeMd).background(Color(0xFFFFEDC7)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        ) {
            repeat(count) { i ->
                val warm = (i == 1) != alternate
                val ink = if (warm) Color(0xFFB0403D) else Color(0xFF2957A6)
                Canvas(Modifier.size(84.dp, 66.dp)) {
                    scale(size.width / 84f, size.height / 66f, Offset.Zero) {
                        val dx = if (i == 1) slide.value else 0f
                        drawOval(ink, Offset(dx + 52, 17f), Size(27f, 26f), style = Stroke(7f))
                        drawRoundRect(ink, Offset(dx + 4, 7f), Size(60f, 54f), CornerRadius(12f))
                        drawOval(Color.White, Offset(dx + 4, 3f), Size(60f, 11f))
                        drawOval(Color(0xFF774633), Offset(dx + 8, 5f), Size(52f, 7f))
                        for (y in 26..38 step 12) {
                            if (warm) for (x in 16..46 step 15) drawCircle(Color.White, 3f, Offset(dx + x + 3, y + 3f))
                            else drawRect(Color.White, Offset(dx + 4, y.toFloat()), Size(60f, 4f))
                        }
                    }
                }
            }
        }
        Text(if (count == 1) "Hier ist eine Tasse." else "Hier sind zwei Tassen.", color = Dk.c.fg, style = DkType.inter(18f))
    }
}
