package com.deutschklinik.app.feature.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.AppGraph
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.state.Feature
import com.deutschklinik.app.state.FeatureMode
import com.deutschklinik.app.state.Level
import com.deutschklinik.app.state.SheetMode
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.ChipRow
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkSelect
import com.deutschklinik.app.ui.DkShapeLg
import com.deutschklinik.app.ui.DkSheet
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Eyebrow
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.tr
import kotlinx.coroutines.launch

/** Runs an account change, then says what happened. */
fun AppGraph.act(done: String?, onEnd: () -> Unit = {}, block: suspend () -> Unit) {
    scope.launch { try { block(); if (done != null) app.showToast(done) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { app.showToast(e.say(app.lang)) } finally { onEnd() } }
}

/** Shows [content] if this part may be used, else why not and what to do (`gate(f)`, `konto.js`). */
@Composable
fun Gated(f: Feature, content: @Composable () -> Unit) {
    val g = LocalGraph.current; val app = LocalApp.current; val account = g.account; val c = Dk.c
    if (account.can(f)) { content(); return }
    val name = tr(f.en, f.de); val mode = g.site.settings.mode(f); val school = account.org?.name ?: tr("your school", "deine Schule")
    Page {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 26.dp).clip(DkShapeLg).background(c.card).border(1.dp, c.line, DkShapeLg).padding(horizontal = 20.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val waiting = account.signedIn && account.profile?.orgId != null
            Box(Modifier.size(56.dp).clip(DkShapeLg).background(c.acSoft), contentAlignment = Alignment.Center) { LucideIcon(if (waiting) "hourglass" else "lock", size = 26.dp, tint = c.ac) }
            Eyebrow(name)
            @Composable fun say(title: String, text: String) {
                Text(title, Modifier.semantics { heading() }, color = c.fg, style = DkType.fraunces(25f), textAlign = TextAlign.Center)
                if (text.isNotEmpty()) Text(text, color = c.mut, style = DkType.sub, textAlign = TextAlign.Center)
            }
            when {
                account.signedIn && account.profile == null -> {
                    say(if (account.unavailable) tr("Your course access could not be checked", "Dein Kurszugang konnte nicht geprüft werden") else tr("Checking your course access …", "Dein Kurszugang wird geprüft …"), "")
                    if (account.unavailable) DkButton({ g.scope.launch { account.load() } }, icon = "rotate-ccw", busy = account.loading, text = tr("Retry connection", "Verbindung erneut versuchen"))
                }
                mode == FeatureMode.Off -> {
                    say(tr("Not available right now", "Im Moment nicht verfügbar"), tr("$name: this part of Deutschklinik is switched off at the moment.", "$name: Dieser Teil von Deutschklinik ist im Moment ausgeschaltet."))
                    DkButton({ app.popToRoot(Tab.Start); app.tab = Tab.Start }, kind = BtnKind.Primary, text = tr("Home", "Startseite"))
                }
                !account.signedIn -> {
                    if (mode == FeatureMode.Account) say(tr("Sign in to continue", "Bitte anmelden"), tr("$name are for members. Create a free account – it takes 20 seconds.", "$name gibt es für Mitglieder. Erstelle ein kostenloses Konto – das dauert 20 Sekunden."))
                    else say(tr("Enroll to unlock this", "Einschreiben und freischalten"), tr("$name open when you enroll in a level. Create a free account, choose your level (A1 to C1) and your course starts right away.", "$name öffnen sich, wenn du dich für ein Niveau einschreibst. Erstelle ein kostenloses Konto, wähle dein Niveau (A1 bis C1) und dein Kurs beginnt sofort."))
                    ChipRow(gap = 8.dp) {
                        DkButton({ app.presentSheet(SheetMode.SignUp) }, kind = BtnKind.Primary, text = tr("Create free account", "Kostenloses Konto"))
                        DkButton({ app.presentSheet(SheetMode.SignIn) }, text = tr("Sign in", "Anmelden"))
                    }
                }
                waiting -> {
                    say(tr("Waiting for your teacher", "Wartet auf deine Lehrkraft"), tr("$name open as soon as your teacher at $school unlocks a level for you.", "$name öffnen sich, sobald deine Lehrkraft ($school) ein Niveau für dich freischaltet."))
                    DkButton({ app.popToRoot(Tab.Start); app.tab = Tab.Start }, kind = BtnKind.Primary, text = tr("My home", "Meine Startseite"))
                }
                else -> {
                    say(tr("Choose your level", "Wähle dein Niveau"), tr("$name open when you enroll in a level. Choose yours – you can change it later.", "$name öffnen sich, wenn du dich für ein Niveau einschreibst. Wähle deins – du kannst es später ändern."))
                    DkButton({ account.askLevel = true }, kind = BtnKind.Primary, text = tr("Choose my level", "Niveau wählen"))
                }
            }
        }
    }
}

/** The level sheets: asking for a level, and what a locked level needs (`askLevel`, `lockSheet`). */
@Composable
fun LevelSheets() {
    val g = LocalGraph.current; val app = LocalApp.current; val account = g.account; val c = Dk.c
    if (account.askLevel) DkSheet({ account.askLevel = false }) {
        var level by remember { mutableStateOf(account.profile?.level) }; var busy by remember { mutableStateOf(false) }
        Text(tr("Which level are you learning?", "Auf welchem Niveau lernst du?"), Modifier.semantics { heading() }, color = c.fg, style = DkType.section)
        Text(tr("Your home page then shows your course: vocabulary, grammar and games for your level. The dictionary is always free. You can change this in Settings.", "Deine Startseite zeigt dann deinen Kurs: Wortschatz, Grammatik und Spiele für dein Niveau. Das Wörterbuch ist immer frei. Du kannst das in den Einstellungen ändern."), Modifier.padding(top = 6.dp, bottom = 14.dp), color = c.mut, style = DkType.sub)
        DkSelect(null, level, listOf<Pair<Level?, String>>(null to tr("Not sure yet", "Noch nicht sicher")) + Level.entries.map { it to "${it.name} · ${it.title(app.lang)}" }, { level = it })
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            DkButton({ account.askLevel = false }, text = tr("Later", "Später"))
            DkButton({ val l = level; if (l == null) account.askLevel = false else { busy = true; g.act(app.t("Saved", "Gespeichert"), { busy = false; account.askLevel = false }) { account.unlock(l) } } }, kind = BtnKind.Primary, busy = busy, text = tr("Save", "Speichern"))
        }
    }
    account.locked?.let { l ->
        val school = account.profile?.orgId != null; val pending = account.isPending(l); val name = account.org?.name ?: tr("your school", "deine Schule")
        DkSheet({ account.locked = null }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LucideIcon("lock", size = 20.dp, tint = c.fg)
                Text(tr("Level", "Niveau") + " ${l.name} · ${l.title(app.lang)}", Modifier.semantics { heading() }, color = c.fg, style = DkType.section)
            }
            Text(when {
                !account.signedIn -> tr("Create a free account and choose your level.", "Erstelle ein kostenloses Konto und wähle dein Niveau.")
                pending -> tr("You asked for ${l.name}. Your teacher at $name will unlock it.", "Du hast ${l.name} angefragt. Deine Lehrkraft ($name) schaltet es frei.")
                school -> tr("Your teacher at $name unlocks new levels for you. Ask for ${l.name} and they will see your request.", "Neue Niveaus schaltet deine Lehrkraft ($name) frei. Frag nach ${l.name} – sie sieht deine Anfrage.")
                else -> tr("Enroll in ${l.name} to open its topics and exercises. They stay open for you until you unenroll.", "Schreib dich für ${l.name} ein, um seine Themen und Übungen zu öffnen. Sie bleiben offen, bis du dich abmeldest.")
            }, Modifier.padding(top = 8.dp), color = c.mut, style = DkType.sub)
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                DkButton({ account.locked = null }, text = tr("Not now", "Später"))
                if (!account.signedIn) DkButton({ account.locked = null; app.presentSheet(SheetMode.SignUp) }, kind = BtnKind.Primary, text = tr("Sign up", "Registrieren"))
                else if (!pending) DkButton({ account.locked = null; g.enroll(l) }, kind = BtnKind.Primary, text = if (school) tr("Ask my teacher", "Lehrkraft fragen") else tr("Enroll", "Einschreiben") + " " + l.name)
            }
        }
    }
}

fun AppGraph.enroll(l: Level) = act(
    if (account.profile?.orgId != null) app.t("Your teacher has been asked to unlock ${l.name}.", "Deine Lehrkraft wurde gebeten, ${l.name} freizuschalten.")
    else app.t("You are enrolled in ${l.name} – have fun!", "Du bist für ${l.name} eingeschrieben – viel Spaß!"),
) { account.unlock(l) }
