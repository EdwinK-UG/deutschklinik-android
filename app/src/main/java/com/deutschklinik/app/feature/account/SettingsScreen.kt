package com.deutschklinik.app.feature.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.net.json
import com.deutschklinik.app.state.Level
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.SheetMode
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.ui.AskSheet
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.ChipRow
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkField
import com.deutschklinik.app.ui.DkSelect
import com.deutschklinik.app.ui.DkShapeMd
import com.deutschklinik.app.ui.DkSheet
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.FormMessage
import com.deutschklinik.app.ui.LevelBadge
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.PageTitle
import com.deutschklinik.app.ui.SectionCard
import com.deutschklinik.app.ui.TextLink
import com.deutschklinik.app.ui.Tip
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.account.TeachingInfo
import kotlinx.coroutines.launch

/** A page that needs an account: asks to sign in (`need()`), or says that the profile is missing. */
@Composable
fun NeedsAccount(title: String, content: @Composable () -> Unit) {
    val g = LocalGraph.current; val app = LocalApp.current; val account = g.account
    if (account.signedIn && account.profile != null) { content(); return }
    Page {
        if (!account.signedIn) {
            PageTitle(tr("Please sign in", "Bitte anmelden"))
            Text(tr("Sign in or create a free account to see this page.", "Melde dich an oder erstelle ein kostenloses Konto, um diese Seite zu sehen."), Modifier.padding(vertical = 12.dp), color = Dk.c.mut, style = DkType.sub)
            ChipRow(gap = 8.dp) {
                DkButton({ app.presentSheet(SheetMode.SignUp) }, kind = BtnKind.Primary, text = tr("Create account", "Konto erstellen"))
                DkButton({ app.presentSheet(SheetMode.SignIn) }, text = tr("Sign in", "Anmelden"))
            }
        } else {
            PageTitle(title)
            if (account.unavailable) {
                Text(tr("Your account could not be loaded.", "Dein Konto konnte nicht geladen werden."), Modifier.padding(vertical = 12.dp), color = Dk.c.mut, style = DkType.sub)
                DkButton({ g.scope.launch { account.load() } }, icon = "rotate-ccw", busy = account.loading, text = tr("Retry connection", "Verbindung erneut versuchen"))
            } else com.deutschklinik.app.ui.Loading(text = tr("Loading …", "Wird geladen …"))
        }
    }
}

@Composable
fun SettingsScreen(route: Route.Settings) = NeedsAccount(tr("Settings", "Einstellungen")) {
    var deleting by rememberSaveable { mutableStateOf(route.deleteAccount) }
    Page(maxWidth = 720.dp) {
        PageTitle(tr("Settings", "Einstellungen"), Modifier.padding(bottom = 14.dp))
        MailBanner()
        ProfileSection()
        val p = LocalGraph.current.account.profile
        if (p?.role == Role.Learner) LevelsSection()
        SchoolSection()
        if (p?.role == Role.Learner) TeachSection()
        SecuritySection { deleting = true }
    }
    if (deleting) DeleteSheet { deleting = false }
}

@Composable
private fun ProfileSection() {
    val g = LocalGraph.current; val app = LocalApp.current; val account = g.account; val p = account.profile ?: return
    var name by rememberSaveable(p.userId) { mutableStateOf(p.name) }
    var menu by rememberSaveable(p.userId) { mutableStateOf(p.uiLang) }
    var help by rememberSaveable(p.userId) { mutableStateOf(account.helpLang) }
    var busy by remember { mutableStateOf(false) }
    SectionCard("user-round", tr("Profile", "Profil")) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DkField(account.user?.email.orEmpty(), {}, label = tr("E-mail", "E-Mail"), enabled = false)
            DkField(name, { name = it.take(60) }, label = tr("Name", "Name"), placeholder = tr("How teachers and classmates see you", "So sehen dich Lehrkräfte"), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
            DkSelect(tr("Language of menus and account pages", "Sprache der Menüs und Kontoseiten"), menu, listOf("auto" to tr("Automatic (English)", "Automatisch (Englisch)"), "en" to "English", "de" to "Deutsch"), { menu = it })
            DkSelect(tr("Grammar explanations (A1–B1)", "Grammatik-Erklärungen (A1–B1)"), help, helpOptions(), { help = it })
        }
        Tip(tr("Explanations and exercise instructions of the A1–B1 grammar chapters can be shown in English, French or Swahili. The German examples, the exercises and the answers stay German.", "Erklärungen und Arbeitsanweisungen der Grammatik-Kapitel A1–B1 können auf Englisch, Französisch oder Swahili erscheinen. Die deutschen Beispiele, die Übungen und die Lösungen bleiben auf Deutsch."))
        DkButton({
            busy = true
            g.act(null, { busy = false }) {
                val kept = account.setHelpLang(help)
                account.saveProfile(json("display_name" to name.trim().ifEmpty { null }, "ui_lang" to menu))
                app.showToast(if (kept) app.t("Saved", "Gespeichert") else app.t("The explanation language could not be saved in your account. It is kept on this device.", "Die Sprache der Erklärungen konnte nicht im Konto gespeichert werden. Sie bleibt auf diesem Gerät."))
            }
        }, Modifier.align(Alignment.End).padding(top = 10.dp), kind = BtnKind.Primary, busy = busy, text = tr("Save", "Speichern"))
    }
}

@Composable
private fun LevelsSection() {
    val g = LocalGraph.current; val app = LocalApp.current; val account = g.account; val p = account.profile ?: return; val c = Dk.c
    var leaving by remember { mutableStateOf<Level?>(null) }
    val school = p.orgId != null
    SectionCard("graduation-cap", tr("My levels", "Meine Niveaus")) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (l in Level.entries) {
                val mine = l in p.unlocked; val pending = !mine && school && p.level == l
                Column(Modifier.fillMaxWidth().clip(DkShapeMd).background(if (mine) c.card else c.panel).border(1.dp, c.line, DkShapeMd).padding(horizontal = 12.dp, vertical = 9.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LevelBadge(l.name)
                        Column(Modifier.weight(1f)) {
                            Text(l.title(app.lang), color = c.fg, style = DkType.bodySemi)
                            Text(when { mine -> tr("enrolled", "eingeschrieben") + if (l == account.level) " · " + tr("my course", "mein Kurs") else ""; pending -> tr("asked – waiting for your teacher", "angefragt – wartet auf Lehrkraft"); else -> tr("not enrolled", "nicht eingeschrieben") }, color = c.mut, style = DkType.small)
                        }
                        if (!mine && !pending) DkButton({ account.locked = l }, small = true, icon = if (school) "hand" else "lock-open", text = if (school) tr("Ask", "Anfragen") else tr("Enroll", "Einschreiben"))
                    }
                    if (mine) ChipRow(gap = 8.dp) {
                        if (l != account.level) DkButton({ g.act(app.t("${l.name} is now your course", "${l.name} ist jetzt dein Kurs")) { account.setCourse(l) } }, small = true, text = tr("Make my course", "Als Kurs wählen"))
                        DkButton({ leaving = l }, small = true, icon = "log-out", text = tr("Unenroll", "Abmelden"))
                    }
                }
            }
        }
        if (school) Tip(tr("Your teacher enrolls you in new levels. You can open every level you are enrolled in until you unenroll.", "In neue Niveaus schreibt dich deine Lehrkraft ein. Jedes Niveau, in dem du eingeschrieben bist, bleibt offen, bis du dich abmeldest."))
    }
    leaving?.let { l ->
        AskSheet(tr("Unenroll from ${l.name}?", "Von ${l.name} abmelden?"), tr("Its topics and exercises close for you; your results are kept.", "Die Themen und Übungen schließen sich für dich; deine Ergebnisse bleiben gespeichert.") + if (school) " " + tr("Only your teacher can enroll you again.", "Nur deine Lehrkraft kann dich wieder einschreiben.") else "",
            tr("Unenroll", "Abmelden"), tr("Cancel", "Abbrechen"), danger = true, onNo = { leaving = null }, onYes = { leaving = null; g.act(app.t("You left ${l.name}.", "Du hast dich von ${l.name} abgemeldet.")) { account.unenroll(l) } })
    }
}

@Composable
private fun SchoolSection() {
    val g = LocalGraph.current; val app = LocalApp.current; val account = g.account; val p = account.profile ?: return
    val org = account.org
    if (p.role != Role.Learner && (p.orgId == null || org?.owner != false || account.ownOrgs.any { it.id == org.id })) return
    var code by rememberSaveable { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }; var leaving by remember { mutableStateOf(false) }
    SectionCard("school", tr("School", "Schule")) {
        if (org != null) {
            Text(org.name + (org.className?.let { " · $it" } ?: ""), color = Dk.c.fg, style = DkType.bodySemi)
            TextLink(tr("School page", "Schulseite"), { app.open(Route.School(org.id)) }, trailingIcon = "arrow-right")
            DkButton({ leaving = true }, Modifier.padding(bottom = 8.dp), small = true, icon = "log-out", text = tr("Leave this school", "Schule verlassen"))
        } else Text(tr("You are learning on your own.", "Du lernst selbstständig."), Modifier.padding(bottom = 8.dp), color = Dk.c.mut, style = DkType.sub)
        CodeRow(code, { code = it }, busy) { busy = true; error = null; g.scope.launch { try { useCode(g, code); code = "" } catch (e: Exception) { error = e.say(app.lang) } finally { busy = false } } }
        FormMessage(error)
    }
    if (leaving && org != null) AskSheet(tr("Leave ${org.name}?", "${org.name} verlassen?"), tr("Your unlocked levels stay.", "Deine freigeschalteten Niveaus bleiben."), tr("Leave", "Verlassen"), tr("Cancel", "Abbrechen"), danger = true,
        onNo = { leaving = false }, onYes = { leaving = false; g.act(app.t("You left the school", "Du hast die Schule verlassen")) { account.leaveSchool() } })
}

@Composable
private fun TeachSection() {
    val p = LocalGraph.current.account.profile ?: return
    var open by rememberSaveable { mutableStateOf(false) }
    SectionCard("presentation", tr("Teacher or school?", "Lehrkraft oder Schule?")) {
        if (p.requestedRole != null) Tip(tr("Confirm your email to finish setting up your teaching account.", "Bestätige deine E-Mail, um dein Lehrkonto fertig einzurichten."), icon = "hourglass")
        else {
            Text(tr("Teachers and schools get classes, invitation links, assignments and their own home page.", "Lehrkräfte und Schulen bekommen Klassen, Einladungslinks, Aufgaben und eine eigene Startseite."), Modifier.padding(bottom = 8.dp), color = Dk.c.mut, style = DkType.sub)
            DkButton({ open = true }, text = tr("Start teaching", "Unterrichten starten"))
        }
    }
    if (open) TeachSheet { open = false }
}

/** `request()` / `sendRequest()` (`konto.js`). */
@Composable
private fun TeachSheet(onClose: () -> Unit) {
    val g = LocalGraph.current; val app = LocalApp.current; val account = g.account
    var school by rememberSaveable { mutableStateOf(false) }; var info by remember { mutableStateOf(TeachingInfo()) }; var logo by remember { mutableStateOf<Logo?>(null) }
    var busy by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    DkSheet(onClose) {
        Text(tr("Account for teachers and schools", "Konto für Lehrkräfte und Schulen"), Modifier.semantics { heading() }, color = Dk.c.fg, style = DkType.section)
        Text(tr("With it you create classes, invite learners, set assignments with deadlines and your own pass mark, and get your own home page. Your confirmed email activates your teaching workspace immediately.", "Damit legen Sie Klassen an, laden Lernende ein, stellen Aufgaben mit Termin und eigener Bestehensgrenze und bekommen eine eigene Startseite. Mit Ihrer bestätigten E-Mail wird Ihr Unterrichtsbereich sofort aktiviert."), Modifier.padding(top = 6.dp, bottom = 12.dp), color = Dk.c.mut, style = DkType.sub)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DkSelect(null, school, listOf(false to tr("I am a teacher", "Ich bin Lehrkraft"), true to tr("We are a school / organisation", "Wir sind eine Schule / Organisation")), { school = it })
            TeachingForm(school, info, { info = it }, logo, { logo = it })
            FormMessage(error)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                DkButton(onClose, text = tr("Cancel", "Abbrechen"))
                DkButton({
                    error = when { school && info.nameMissing -> app.t("Please enter the name of the school.", "Bitte den Namen der Schule eingeben."); info.websiteWrong -> app.t("Please check the website address.", "Bitte prüfen Sie die Website-Adresse."); else -> null }
                    if (error == null) {
                        busy = true
                        val full = info.copy(orgType = info.orgType.ifEmpty { orgTypes(app.lang).first() }).json(school)
                        g.scope.launch {
                            try {
                                val open = account.registerTeaching(if (school) Role.School else Role.Teacher, full, logo)
                                onClose(); app.popToRoot(Tab.Start); app.tab = Tab.Start
                                app.showToast(if (open) app.t("Your teaching workspace is ready", "Ihr Unterrichtsbereich ist bereit") else app.t("Confirm your email to open your teaching space. Check your inbox and spam folder.", "Bestätigen Sie Ihre E-Mail, um Ihren Unterrichtsbereich zu öffnen. Prüfen Sie Posteingang und Spam."))
                            } catch (e: Exception) { error = e.say(app.lang) } finally { busy = false }
                        }
                    }
                }, kind = BtnKind.Primary, busy = busy, text = tr("Create my teaching workspace", "Unterrichtsbereich erstellen"))
            }
        }
    }
}

@Composable
private fun SecuritySection(onDelete: () -> Unit) {
    val app = LocalApp.current; val leaving = rememberSignOut()
    SectionCard("lock-keyhole", tr("Security", "Sicherheit")) {
        ChipRow(gap = 8.dp) {
            DkButton({ app.presentSheet(SheetMode.NewPassword) }, icon = "key-round", text = tr("Change password", "Passwort ändern"))
            DkButton({ leaving.go() }, icon = "log-out", busy = leaving.busy, text = tr("Sign out", "Abmelden"))
        }
        ExportLink()
        TextLink(tr("Delete account", "Konto löschen"), onDelete, icon = "trash-2", color = Dk.c.bad)
    }
    leaving.Ask()
}

@Composable
private fun DeleteSheet(onClose: () -> Unit) {
    val g = LocalGraph.current; val app = LocalApp.current; val account = g.account; val c = Dk.c
    val email = account.user?.email.orEmpty()
    var typed by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(account.signedIn) { if (!account.signedIn) onClose() }
    DkSheet({ if (!busy) onClose() }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Delete account permanently", "Konto dauerhaft löschen"), Modifier.semantics { heading() }, color = c.fg, style = DkType.section)
            Text(tr("This action cannot be undone. Deleting your account removes your login, profile, saved word lists, flashcard decks, and course progress.", "Dieser Schritt kann nicht rückgängig gemacht werden. Dein Zugang, Profil, gespeicherte Wortlisten, Lernkarten und Kursfortschritte werden entfernt."), Modifier.widthIn(max = 520.dp), color = c.mut, style = DkType.sub)
            DkField(typed, { typed = it }, label = tr("Type your e-mail address ($email) to confirm:", "Gib deine E-Mail-Adresse ($email) zur Bestätigung ein:"), placeholder = email, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email))
            FormMessage(error)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                DkButton(onClose, enabled = !busy, text = tr("Cancel", "Abbrechen"))
                DkButton({
                    busy = true; error = null
                    g.scope.launch { try { account.delete(typed); app.popToRoot(Tab.Start); app.tab = Tab.Start; app.showToast(app.t("Account deleted.", "Konto gelöscht.")) } catch (e: Exception) { error = e.say(app.lang) } finally { busy = false } }
                }, kind = BtnKind.Danger, enabled = email.isNotEmpty() && typed.trim().equals(email, true), busy = busy, text = tr("Permanently delete account", "Konto endgültig löschen"))
            }
        }
    }
}
