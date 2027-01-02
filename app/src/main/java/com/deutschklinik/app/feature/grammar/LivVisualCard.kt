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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.ui.*
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.core.grammar.LivReview
import com.deutschklinik.core.grammar.LivTopic
import com.deutschklinik.core.grammar.LivVisualPractice
import com.deutschklinik.core.grammar.LivVisualPractice.Phase
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight

@Composable
internal fun LivVisualCard(o: OpenChapter) {
    val p = o.visualPractice ?: return
    if (p.phase == Phase.Dismissed) return
    val g = LocalGraph.current
    val app = LocalApp.current
    val c = Dk.c
    val topic = p.topic
    val i = p.current
    var replay by remember(o) { mutableIntStateOf(0) }
    var failed by remember(o) { mutableStateOf(false) }
    val status = LivReview.status(o.reviewAt, System.currentTimeMillis())
    fun update(next: LivVisualPractice) {
        if (o.visualPractice !== p) return
        o.visualPractice = next
        if (next.later && next.phase == Phase.Summary) failed = !g.grammar.saveVisualDate(o, null)
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 12.dp).clip(DkShapeLg).background(c.card)
            .border(1.dp, c.line, DkShapeLg).padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(app.t("Liv · Extra practice · No grade", "Liv · Zusatzübung · Ohne Note"), color = c.ac, style = DkType.sub)
        if (i != null) {
            Text("${p.round.indexOf(i)+1} / ${p.round.size}   ${topic.stems[i].replace("_", "___")}",
                color = c.fg, style = DkType.fraunces(21f))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                topic.words.forEachIndexed { side, word ->
                    DkButton({ update(p.answer(i, side)) }, text = word)
                }
            }
        } else when (p.phase) {
            Phase.Ready -> {
                Text(app.t(topic.title[0],topic.title[1]), color = c.fg, style = DkType.fraunces(21f))
                if (status == LivReview.Due) {
                    DkButton({ update(p.start(review = true)) }, kind = BtnKind.Primary, text = app.t("Review now", "Jetzt wiederholen"))
                }
                DkButton({ update(p.start()) }, kind = BtnKind.Primary,
                    text = if (p.focus == null) app.t("Try four sentences", "Vier Sätze üben") else app.t("Show me", "Zeig es mir"))
                if (p.focus == null) DkButton({ update(p.start(example = true)) }, text = app.t("Show an example", "Beispiel zeigen"))
            }
            Phase.Offer -> {
                Text(app.t("Would a visual example help?", "Möchtest du ein Beispiel sehen?"), color = c.fg)
                DkButton({ update(p.advance()) }, kind = BtnKind.Primary, text = app.t("Show me", "Zeig es mir"))
            }
            Phase.Compare -> {
                key(replay) { for (side in p.order) key(side) { VisualScene(topic, side) } }
                Text(app.t(topic.tip[0],topic.tip[1]), color = c.fg)
                p.focus?.takeIf { it < 2 }?.let { side ->
                    Text(app.t("Look closely at ", "Achte besonders auf ") + topic.words[side] + ".", color = c.ac)
                }
                DkButton({ update(p.advance()) }, kind = BtnKind.Primary, text = app.t("Try two new sentences", "Zwei neue Sätze probieren"))
                DkButton({ replay++ }, text = app.t("Replay", "Noch einmal"))
            }
            Phase.Summary -> {
                val score = p.round.count { p.choices[it] == true }
                Text(app.t("First try", "Erster Versuch") + " · $score / ${p.round.size}", color = c.fg)
                for (idx in p.round) {
                    val label = if (p.choices[idx] == true) app.t("Correct", "Richtig") else app.t("Review", "Wiederholen")
                    Text("$label · ${topic.solution(idx)}", color = c.fg)
                }
                if (!p.later && g.account.user != null && status == LivReview.None) {
                    Text(app.t("Optionally save a review date here for up to 7 days.", "Speichere auf Wunsch einen Termin für bis zu 7 Tage auf diesem Gerät."), color = c.fg, style = DkType.sub)
                    DkButton({ failed = !g.grammar.saveVisualDate(o, System.currentTimeMillis()+2*LivReview.DAY) },
                        text = app.t("Review in two days", "In zwei Tagen wiederholen"))
                }
            }
            else -> Unit
        }
        if ((p.phase == Phase.Ready || p.phase == Phase.Summary) && status != LivReview.None) {
            DkButton({ failed = !g.grammar.saveVisualDate(o,null) }, text = app.t("Cancel saved review", "Termin löschen"))
        }
        if (failed) Text(app.t("Could not save the change.", "Änderung nicht gespeichert."), color = c.fg)
        if (p.phase != Phase.Ready || status != LivReview.None || p.focus != null) {
            DkButton({ update(p.dismiss()) }, text = app.t("Back to lesson", "Zurück zur Lektion"))
        }
    }
}

@Composable
private fun VisualScene(topic: LivTopic, side: Int) {
    val reduced = LocalReducedMotion.current
    val slide = remember(side,reduced) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(slide) { if (slide.value != 1f) slide.animateTo(1f,tween(750)) }
    val blue=Color(0xFF284EA5)
    val teal=Color(0xFF047365)
    val red=Color(0xFFAD3936)
    val ink=if (side==0) blue else teal
    val sand=Color(0xFFFFEDC7)
    val sentence=topic.examples[side].split("_")
    val drawing=topic.scene in setOf("people","cups","apples","route","clock","light")
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
        if (drawing) Canvas(Modifier.fillMaxWidth().height(100.dp).clip(DkShapeMd).background(sand)) {
            val unit=minOf(size.width/480f,size.height/200f)
            val mid=size.width/2f
            fun point(x:Float,y:Float)=Offset(mid+x*unit,y*unit)
            fun circle(x:Float,y:Float,r:Float,color:Color)=drawCircle(color,r*unit,point(x,y))
            fun box(x:Float,y:Float,w:Float,h:Float,color:Color)=drawRoundRect(color,point(x,y), Size(w*unit,h*unit),CornerRadius(8*unit))
            val t=slide.value
            when(topic.scene) {
                "light" -> {
                    box(-23f,124f,46f,58f,blue)
                    circle(0f,83f,69f,if (side==0) Color(0xFFFFB11A) else Color(0xFF8191AB))
                    box(-15f,158f,30f,6f,Color.White)
                }
                "clock" -> if (side==0) {
                    box(-90f,24f,180f,152f,Color.White);box(-90f,24f,180f,39f,blue)
                    for(y in 0..2) for(x in 0..4) circle(-63f+32*x,85f+33*y,9f,if(x==0) red else Color(0xFFCEDAF0))
                } else {
                    circle(0f,100f,88f,teal);circle(0f,100f,78f,Color.White)
                    drawLine(blue,point(0f,100f),point(0f,40f),9*unit)
                    drawLine(red,point(0f,100f),point(-38*t,100+22*t),9*unit)
                }
                "route" -> {
                    box(63f,112f,132f,50f,Color(0xFF965D35))
                    if(side==1)drawLine(red,point(-155f,80f),point(130f,80f),5*unit)
                    circle(130f-285*side*(1-t),80f,32f,ink)
                }
                else -> for (j in 0..side) {
                    val x=if(side==0) 0f else -103f+j*(206+270*(1-t))
                    val color=if(j==0)blue else red
                    when(topic.scene){
                        "people" -> {box(x-59,89f,118f,88f,color);circle(x,52f,34f,Color(0xFF89513A))}
                        "apples" -> {
                            circle(x-22,111f,54f,if(j==0)teal else red);circle(x+22,111f,54f,if(j==0)teal else red)
                            drawLine(blue,point(x,71f),point(x+13,26f),9*unit);circle(x-28,96f,9f,Color.White)
                        }
                        else -> {
                            drawCircle(color,31*unit,point(x+46,99f),style=Stroke(12*unit))
                            box(x-65,42f,125f,116f,color);box(x-65,70f,125f,9f,Color.White);box(x-65,95f,125f,9f,Color.White)
                        }
                    }
                }
            }
        }
        Text(buildAnnotatedString {
            append(sentence[0])
            withStyle(SpanStyle(color=if(drawing)Dk.c.ac else ink,fontWeight=FontWeight.Bold)) { append(topic.words[side]) }
            append(sentence[1])
        },modifier=if (drawing) Modifier else Modifier.offset(y=((-12)*(1-slide.value)).dp).clip(DkShapeMd).background(sand).padding(16.dp),
            color=if(drawing) Dk.c.fg else Color(0xFF172453),style=DkType.inter(18f))
    }
}
