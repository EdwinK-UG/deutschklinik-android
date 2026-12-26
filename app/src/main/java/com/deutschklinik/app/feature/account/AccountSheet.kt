package com.deutschklinik.app.feature.account

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.net.plain
import com.deutschklinik.app.net.text
import com.deutschklinik.app.state.Level
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.SheetMode
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.ui.AskSheet
import com.deutschklinik.app.ui.Avatar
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
import com.deutschklinik.app.ui.Hairline
import com.deutschklinik.app.ui.IconBtn
import com.deutschklinik.app.ui.LevelBadge
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LucideIcon
import com.deutschklinik.app.ui.Segments
import com.deutschklinik.app.ui.TextLink
import com.deutschklinik.app.ui.Tip
import com.deutschklinik.app.ui.TwoTabs
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.account.EmailCheck
import com.deutschklinik.core.account.JoinCode
import com.deutschklinik.core.account.MergeChoice
import com.deutschklinik.core.account.TeachingInfo
import kotlinx.coroutines.launch

val HELP_NAMES = mapOf("en" to "English", "fr" to "Français", "sw" to "Kiswahili")
@Composable fun helpOptions(): List<Pair<String, String>> = listOf("de" to tr("German (no translation)", "Deutsch (ohne Übersetzung)")) + HELP_NAMES.toList()

/** What a failed step tells the learner. */
fun Exception.say(l: com.deutschklinik.app.state.UiLang): String = (this as? Message)?.of(l) ?: plain(l)

/** `sheet(mode)` (`index.html`): sign in, sign up, forgotten password, new password, my account. */
@Composable
fun AccountSheet() {
    val app = LocalApp.current; val account = LocalGraph.current.account
    if (account.askGuestImport && app.sheet == null) AskSheet(
        tr("Import the guest lists and cards on this device?", "Listen und Karten ohne Konto auf diesem Gerät übernehmen?"),
        tr("They were made on this device without an account. They will be added to yours.", "Sie wurden auf diesem Gerät ohne Konto angelegt und kommen in deinem Konto dazu."),
        tr("Import", "Übernehmen"), tr("Not now", "Nicht jetzt"), onNo = { account.askGuestImport = false }, onYes = { account.askGuestImport = false; account.study.importGuest() },
    )
    val mode = app.sheet ?: return
    DkSheet({ app.sheet = null }) {
        when {
            mode == SheetMode.Me && account.signedIn -> Me()
            mode == SheetMode.NewPassword -> NewPassword()
            mode == SheetMode.Reset -> Reset()
            mode == SheetMode.SignUp -> SignUp()
            else -> SignIn()
        }
    }
}

@Composable
private fun Title(text: String, intro: String) {
    Text(text, Modifier.semantics { heading() }, color = Dk.c.fg, style = DkType.section)
    Text(intro, Modifier.padding(top = 5.dp, bottom = 12.dp), color = Dk.c.mut, style = DkType.sub)
}

@Composable
private fun Tabs(mode: SheetMode) {
    val app = LocalApp.current
    TwoTabs(mode, listOf(SheetMode.SignIn to tr("Sign in", "Anmelden"), SheetMode.SignUp to tr("Sign up", "Registrieren")), { app.sheet = it }, Modifier.padding(bottom = 12.dp))
}

@Composable
private fun EmailField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, error: Boolean = false, action: ImeAction = ImeAction.Next) = DkField(
    value, onChange, modifier, label = tr("E-mail", "E-Mail"), placeholder = "name@gmail.com", error = error, fieldModifier = Modifier.semantics { contentType = ContentType.EmailAddress },
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = action),
)

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, isNew: Boolean, onDone: () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    DkField(
        value, onChange, label = tr("Password", "Passwort"), placeholder = if (isNew) tr("At least 6 characters", "Mindestens 6 Zeichen") else tr("Password", "Passwort"),
        fieldModifier = Modifier.semantics { contentType = if (isNew) ContentType.NewPassword else ContentType.Password },
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        trailing = { IconBtn(if (shown) "eye-off" else "eye", if (shown) tr("Hide password", "Passwort verbergen") else tr("Show password", "Passwort zeigen"), { shown = !shown }, size = 18.dp) },
    )
}

/** Cancel and the one main action. */
@Composable
private fun Actions(text: String, busy: Boolean, onGo: () -> Unit) {
    val app = LocalApp.current
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
        DkButton({ app.sheet = null }, text = tr("Cancel", "Abbrechen"))
        DkButton(onGo, kind = BtnKind.Primary, busy = busy, text = text)
    }
}

/** Runs one server step at a time and shows what went wrong. The work outlives the sheet. */
private class Step(private val scope: kotlinx.coroutines.CoroutineScope, private val lang: () -> com.deutschklinik.app.state.UiLang) {
    var busy by mutableStateOf(false); var error by mutableStateOf<String?>(null)
    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null
        scope.launch { try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = e.say(lang()) } finally { busy = false } }
    }
}
@Composable private fun rememberStep(): Step { val g = LocalGraph.current; return remember { Step(g.scope) { g.app.lang } } }

@Composable
private fun SignIn() {
    val app = LocalApp.current; val account = LocalGraph.current.account; val step = rememberStep()
    var email by rememberSaveable { mutableStateOf(app.sheetEmail) }; var password by remember { mutableStateOf("") }
    fun go() {
        if (email.isBlank() || password.isEmpty()) { step.error = app.t("Please enter your e-mail and password.", "Bitte gib E-Mail und Passwort ein."); return }
        step.run {
            // The sheet closes as soon as the account is known; lists and course load behind it.
            val before = app.sheet
            account.signInThen(email, password) { if (app.sheet == before) app.sheet = null; app.showToast(app.t("Signed in as ", "Angemeldet als ") + account.user?.email) }
        }
    }
    Title(tr("Sign in", "Anmelden"), tr("Sign in to get your course, lists and cards on every device.", "Melde dich an, um deinen Kurs, deine Listen und Karten auf jedem Gerät zu haben."))
    Tabs(SheetMode.SignIn)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        EmailField(email, { email = it; app.sheetEmail = it })
        PasswordField(password, { password = it }, isNew = false, onDone = ::go)
        FormMessage(step.error)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextLink(tr("Forgot password?", "Passwort vergessen?"), { app.sheet = SheetMode.Reset }, Modifier.weight(1f))
            DkButton(::go, kind = BtnKind.Primary, busy = step.busy, text = tr("Sign in", "Anmelden"))
        }
    }
}

@Composable
private fun Reset() {
    val app = LocalApp.current; val account = LocalGraph.current.account; val step = rememberStep()
    var email by rememberSaveable { mutableStateOf(app.sheetEmail) }; var sent by remember { mutableStateOf(false) }
    Title(tr("Forgot password", "Passwort vergessen"), tr("Enter your e-mail address. We send you a link to set a new password.", "Gib deine E-Mail-Adresse ein. Wir schicken dir einen Link, mit dem du ein neues Passwort festlegst."))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        EmailField(email, { email = it; app.sheetEmail = it }, action = ImeAction.Done)
        if (sent) FormMessage(tr("If there is an account with this address, a link is on its way. Check your inbox and open the link on this device.", "Falls es ein Konto mit dieser Adresse gibt, ist ein Link unterwegs. Schau in dein Postfach und öffne den Link auf diesem Gerät."), good = true)
        FormMessage(step.error)
        TextLink(tr("Back to sign in", "Zurück zur Anmeldung"), { app.sheet = SheetMode.SignIn }, icon = "arrow-left")
        Actions(tr("Send link", "Link senden"), step.busy) {
            if (EmailCheck.problem(email) == EmailCheck.Problem.Invalid) step.error = app.t("Please enter a complete email address, for example name@gmail.com.", "Bitte gib eine vollständige E-Mail-Adresse ein, zum Beispiel name@gmail.com.")
            else step.run { sent = false; account.sendReset(email); sent = true }
        }
    }
}

@Composable
private fun NewPassword() {
    val app = LocalApp.current; val account = LocalGraph.current.account; val step = rememberStep()
    var password by remember { mutableStateOf("") }
    fun go() {
        if (password.length < 6) step.error = app.t("The password needs at least 6 characters.", "Das Passwort muss mindestens 6 Zeichen haben.")
        else step.run { account.changePassword(password); app.sheet = null; app.showToast(app.t("Password changed", "Passwort geändert")) }
    }
    Title(tr("New password", "Neues Passwort"), tr("Choose a new password for your account.", "Lege ein neues Passwort für dein Konto fest."))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PasswordField(password, { password = it }, isNew = true, onDone = ::go)
        FormMessage(step.error)
        Actions(tr("Save", "Speichern"), step.busy, ::go)
    }
}

@Composable
private fun SignUp() {
    val app = LocalApp.current; val study = LocalGraph.current.study; val account = LocalGraph.current.account; val step = rememberStep(); val c = Dk.c
    val invite = account.invite
    var role by remember(invite) { mutableStateOf(invite?.fixedRole ?: Role.of(app.signUpRole) ?: Role.Learner) }
    var name by rememberSaveable { mutableStateOf(if (invite?.toOrg == false && role != Role.School) invite.json.text("name").orEmpty() else "") }
    var email by rememberSaveable { mutableStateOf(app.sheetEmail.ifEmpty { if (invite?.toOrg == false) invite.json.text("email").orEmpty() else "" }) }
    var password by remember { mutableStateOf("") }
    var level by rememberSaveable { mutableStateOf(invite?.level) }
    var help by rememberSaveable { mutableStateOf(account.helpLang) }
    var info by remember { mutableStateOf(TeachingInfo(name = if (invite?.toOrg == false && invite.fixedRole == Role.School) invite.json.text("name").orEmpty() else "")) }
    var logo by remember { mutableStateOf<Logo?>(null) }
    var checked by remember { mutableStateOf(false) }; var confirmed by remember { mutableStateOf("") }
    var inbox by remember { mutableStateOf(false) }

    if (inbox) { Inbox(email); return }
    val problem = if (checked && email.isNotBlank()) EmailCheck.problem(email)?.takeUnless { it is EmailCheck.Problem.Typo && confirmed == email.trim() } else null

    fun go() {
        checked = true
        val bad = EmailCheck.problem(email)?.takeUnless { it is EmailCheck.Problem.Typo && confirmed == email.trim() }
        step.error = when {
            role != Role.Learner && name.trim().length < 2 -> app.t("Please enter your name.", "Bitte geben Sie Ihren Namen ein.")
            role == Role.School && info.nameMissing -> app.t("Please enter the name of the school.", "Bitte geben Sie den Namen der Schule ein.")
            role != Role.Learner && info.websiteWrong -> app.t("Please check the website address.", "Bitte prüfen Sie die Website-Adresse.")
            bad != null -> if (email.isBlank()) app.t("Please enter your e-mail address.", "Bitte gib deine E-Mail-Adresse ein.") else app.t("Please check your e-mail address above.", "Bitte prüfe oben deine E-Mail-Adresse.")
            password.length < 6 -> app.t("The password needs at least 6 characters.", "Das Passwort muss mindestens 6 Zeichen haben.")
            else -> null
        }
        if (step.error != null) return
        val school = role == Role.School
        val details = if (role == Role.Learner) null else info.copy(orgType = info.orgType.ifEmpty { orgTypes(app.lang).first() }).json(school)
        val data = account.signUpData(role, name, level.takeIf { invite?.toOrg != true || invite.className == null }, help.takeIf { role == Role.Learner }, details)
        step.run {
            val now = account.signUp(email, password, data, logo.takeIf { role != Role.Learner }) { app.sheet = null; app.showToast(app.t("Account created", "Konto erstellt")); app.popToRoot(Tab.Start); app.tab = Tab.Start }
            if (!now) { study.keepWish(); inbox = true }
        }
    }

    Title(tr("Create account", "Konto erstellen"), tr("Free. Your lists and cards stay private. Your school can follow your course progress.", "Kostenlos. Deine Listen und Karten bleiben privat. Deine Schule kann deinen Kursfortschritt verfolgen."))
    Tabs(SheetMode.SignUp)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (invite != null) InviteCard(invite)
        else Segments(role, listOf(Triple(Role.Learner, "user-round", tr("Learner", "Lernende/r")), Triple(Role.Teacher, "presentation", tr("Teacher", "Lehrkraft")), Triple(Role.School, "school", tr("School", "Schule"))), { role = it; app.signUpRole = it.key })
        DkField(name, { name = it.take(60) }, label = (if (role == Role.School) tr("Your name (contact person)", "Ihr Name (Ansprechperson)") else tr("Your name", "Dein Name")) + if (role == Role.Learner) "" else " *", placeholder = tr("First and last name", "Vor- und Nachname"),
            fieldModifier = Modifier.semantics { contentType = ContentType.PersonFullName }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next))
        if (role == Role.Learner) {
            val classLevel = invite?.takeIf { it.toOrg && it.className != null }?.level
            if (classLevel != null) Tip(tr("Your class is at level ${classLevel.name}. Confirm your email to join.", "Deine Klasse ist auf Niveau ${classLevel.name}. Bestätige deine E-Mail, um beizutreten."), icon = "lock-open")
            else {
                DkSelect(tr("My level", "Mein Niveau"), level, listOf<Pair<Level?, String>>(null to tr("Not sure yet", "Noch nicht sicher")) + Level.entries.map { it to "${it.name} · ${it.title(app.lang)}" }, { level = it })
                if (invite?.toOrg == true) Tip(tr("Your teacher unlocks your level for you.", "Deine Lehrkraft schaltet dein Niveau für dich frei."))
            }
            DkSelect(tr("Grammar explanations in (A1–B1, optional)", "Grammatik-Erklärungen auf (A1–B1, freiwillig)"), help, helpOptions(), { help = it })
        } else {
            TeachingForm(role == Role.School, info, { info = it }, logo, { logo = it })
            if (invite == null) Tip(tr("You can sign in straight away. Confirm your email to open your teaching space: it opens by itself as soon as you have confirmed.", "Sie können sich sofort anmelden. Bestätigen Sie Ihre E-Mail, um Ihren Unterrichtsbereich zu öffnen: Er öffnet sich von selbst, sobald Sie bestätigt haben."), icon = "shield-check")
        }
        EmailField(email, { email = it; app.sheetEmail = it; checked = false }, Modifier.onFocusChanged { if (!it.hasFocus && email.isNotBlank()) checked = true }, error = problem != null)
        when (problem) {
            EmailCheck.Problem.Invalid -> FormMessage(tr("Please enter a complete email address, for example name@gmail.com.", "Bitte gib eine vollständige E-Mail-Adresse ein, zum Beispiel name@gmail.com."))
            is EmailCheck.Problem.Typo -> Column {
                FormMessage(tr("Please check your email address. Did you mean ${problem.suggestion}?", "Bitte prüfe deine E-Mail-Adresse. Meintest du ${problem.suggestion}?"))
                TextLink(tr("Use ${problem.suggestion}", "${problem.suggestion} verwenden"), { email = problem.suggestion; app.sheetEmail = email })
                TextLink(tr("This address is correct", "Diese Adresse ist richtig"), { confirmed = email.trim() }, color = c.mut)
            }
            null -> {}
        }
        PasswordField(password, { password = it }, isNew = true, onDone = ::go)
        FormMessage(step.error)
        Actions(tr("Sign up", "Registrieren"), step.busy, ::go)
    }
}

/** `.ks-invite`: who invites, and to what. */
@Composable
private fun InviteCard(i: Invite) {
    val c = Dk.c; val colour = parseColor(i.json.text("theme")) ?: c.ac
    Row(Modifier.fillMaxWidth().clip(DkShapeMd).background(c.panel).border(1.dp, colour, DkShapeMd).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val logo = i.json.text("logo_url")?.takeIf(Org::safeUrl)
        if (logo != null) AsyncImage(logo, null, Modifier.size(44.dp).clip(DkShapeMd)) else LucideIcon(if (i.toOrg) "school" else "mail-open", size = 24.dp, tint = colour)
        Column(Modifier.weight(1f)) {
            Text(if (i.toOrg) i.orgName else tr("You are invited", "Sie sind eingeladen"), color = c.fg, style = DkType.bodySemi)
            Text(when {
                i.toOrg && i.fixedRole == Role.Teacher -> tr("invites you to teach with them", "lädt Sie als Lehrkraft ein")
                i.toOrg && i.className != null -> tr("invites you to the class ${i.className}", "lädt dich in die Klasse ${i.className} ein") + (i.level?.let { " (${it.name})" } ?: "")
                i.toOrg -> tr("invites you to learn with them", "lädt dich zum Lernen ein")
                i.fixedRole == Role.School -> tr("to set up your school on Deutschklinik", "Ihre Schule bei Deutschklinik einzurichten")
                i.fixedRole == Role.Teacher -> tr("to teach with Deutschklinik", "mit Deutschklinik zu unterrichten")
                else -> tr("to learn German with Deutschklinik", "mit Deutschklinik Deutsch zu lernen")
            }, color = c.mut, style = DkType.small)
        }
    }
}

@Composable
private fun Inbox(email: String) {
    val app = LocalApp.current; val c = Dk.c
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        LucideIcon("mail", size = 38.dp, tint = c.ac)
        Text(tr("Check your inbox", "Schau in dein Postfach"), Modifier.semantics { heading() }, color = c.fg, style = DkType.section)
        Text(tr("We sent an e-mail to $email. Tap the link in it on this device to confirm your account – then you are signed in and your course opens.", "Wir haben eine E-Mail geschickt an $email. Tippe auf diesem Gerät auf den Link darin, um dein Konto zu bestätigen – dann bist du angemeldet und dein Kurs öffnet sich."), color = c.mut, style = DkType.sub, textAlign = TextAlign.Center)
        DkButton({ app.sheet = null }, text = tr("Close", "Schließen"))
    }
}

/** The line under the e-mail address: what is saved where. */
@Composable
fun syncText(): String = when (LocalGraph.current.account.study.status) {
    StudyStore.Status.Saved -> tr("saved ✓", "gespeichert ✓")
    StudyStore.Status.Saving -> tr("saving …", "wird gespeichert …")
    StudyStore.Status.Guest -> ""
    else -> tr("on this device · sync pending", "auf diesem Gerät · Abgleich ausstehend")
}

@Composable
private fun Me() {
    val g = LocalGraph.current; val app = LocalApp.current; val account = g.account; val c = Dk.c
    val user = account.user ?: return; val p = account.profile; val study = account.study
    var code by rememberSaveable { mutableStateOf("") }; val step = rememberStep(); val leaving = rememberSignOut()
    fun page(r: Route) { app.sheet = null; app.open(r, Tab.Start) }
    Text(tr("Your account", "Dein Konto"), Modifier.semantics { heading() }, color = c.fg, style = DkType.section)
    Row(Modifier.padding(top = 10.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar(user.email)
        Column(Modifier.weight(1f)) {
            Text(user.email, color = c.fg, style = DkType.bodySemi)
            val n = study.lists.size; val k = study.decks.size
            Text("$n ${if (n == 1) tr("list", "Liste") else tr("lists", "Listen")} · $k ${if (k == 1) tr("deck", "Stapel") else tr("decks", "Stapel")} · ${syncText()}", color = c.mut, style = DkType.small)
        }
    }
    if (study.conflicts.isNotEmpty()) ConflictCard()
    if (p == null) {
        if (account.unavailable) { Text(tr("Your account could not be loaded.", "Dein Konto konnte nicht geladen werden."), color = c.mut, style = DkType.sub); DkButton({ g.scope.launch { account.load() } }, small = true, icon = "rotate-ccw", busy = account.loading, text = tr("Retry connection", "Verbindung erneut versuchen")) }
        else Text(tr("Loading profile …", "Profil wird geladen …"), color = c.mut, style = DkType.small)
    } else Column(Modifier.fillMaxWidth().clip(DkShapeMd).background(c.panel).padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        InfoRow(tr("Role", "Rolle")) { Text(p.role.label(app.lang) + (p.requestedRole?.let { " (${it.label(app.lang)} · ${tr("confirm email", "E-Mail bestätigen")})" } ?: ""), color = c.fg, style = DkType.bodySemi) }
        account.org?.takeIf { it.name.isNotEmpty() }?.let { o -> InfoRow(if (o.isSchool) tr("School", "Schule") else tr("Teacher", "Lehrkraft")) { Text(o.name + (o.className?.let { " · $it" } ?: ""), color = c.fg, style = DkType.bodySemi) } }
        if (p.role == Role.Learner) InfoRow(tr("Levels", "Niveaus")) {
            if (p.unlocked.isEmpty()) Text(tr("none yet", "noch keins"), color = c.mut, style = DkType.small) else ChipRow(gap = 5.dp) { p.unlocked.forEach { LevelBadge(it.name) } }
        }
        ChipRow(gap = 8.dp) {
            DkButton({ app.sheet = null; app.popToRoot(Tab.Start); app.tab = Tab.Start }, kind = BtnKind.Primary, small = true, icon = "layout-dashboard", text = tr("My home", "Meine Startseite"))
            DkButton({ page(Route.Settings()) }, small = true, icon = "settings", text = tr("Settings", "Einstellungen"))
            if (p.isStaff && p.role != Role.Founder) DkButton({ page(Route.Classes()) }, small = true, icon = "users", text = tr("Classes", "Klassen"))
            if (p.role == Role.Founder) DkButton({ page(Route.Founder) }, small = true, icon = "shield-check", text = tr("Owner dashboard", "Übersicht"))
        }
        Hairline()
        CodeRow(code, { code = it }, step.busy) { step.run { useCode(g, code); code = "" } }
        FormMessage(step.error)
    }
    Text(tr("Your lists and cards belong only to this account and load on every device where you sign in.", "Deine Listen und Karten gehören nur zu diesem Konto und werden auf jedem Gerät geladen, auf dem du dich anmeldest."), Modifier.padding(vertical = 12.dp), color = c.mut, style = DkType.small)
    ExportLink()
    TextLink(tr("Change password", "Passwort ändern"), { app.sheet = SheetMode.NewPassword }, icon = "key-round", color = c.fg)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
        DkButton({ app.sheet = null }, text = tr("Close", "Schließen"))
        DkButton({ leaving.go() }, icon = "log-out", busy = leaving.busy, text = tr("Sign out", "Abmelden"))
    }
    leaving.Ask()
}

@Composable
fun InfoRow(label: String, content: @Composable () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(label, Modifier.width(82.dp), color = Dk.c.mut, style = DkType.smallSemi); content()
}

/** The invitation code of a school, a teacher or the speaking trainer. */
@Composable
fun CodeRow(value: String, onChange: (String) -> Unit, busy: Boolean, onUse: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    DkField(value, { onChange(it.take(80)) }, Modifier.weight(1f), placeholder = tr("Invitation code", "Einladungscode"), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { onUse() }))
    DkButton(onUse, enabled = value.isNotBlank(), busy = busy, text = tr("Use", "Einlösen"))
}

suspend fun useCode(g: com.deutschklinik.app.AppGraph, code: String) { if (JoinCode.isSpeaking(code)) g.redeemSpeaking(code) else g.account.join(code) }

@Composable
fun ConflictCard() {
    val g = LocalGraph.current; val c = Dk.c; val study = g.account.study
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(DkShapeMd).background(c.warn.copy(alpha = .12f)).border(1.dp, c.warn.copy(alpha = .4f), DkShapeMd).padding(14.dp)) {
        Text(tr("Both devices changed the same items. Choose which conflicting edits to keep.", "Beide Geräte haben dieselben Einträge geändert. Welche Änderungen möchtest du behalten?"), color = c.fg, style = DkType.sub)
        val list = tr("list ", "Liste "); val deck = tr("deck ", "Stapel ")
        Text(study.conflicts.take(5).joinToString(", ") { it.replace("lists / ", list).replace("decks / ", deck) }, Modifier.padding(vertical = 5.dp), color = c.mut, style = DkType.small)
        ChipRow(gap = 8.dp) {
            DkButton({ g.scope.launch { study.resolve(MergeChoice.Local) } }, small = true, text = tr("Keep this device’s edits", "Änderungen dieses Geräts behalten"))
            DkButton({ g.scope.launch { study.resolve(MergeChoice.Server) } }, small = true, text = tr("Keep the saved edits", "Gespeicherte Änderungen behalten"))
        }
    }
}

/** Signing out: uploads first and asks when something would stay only here. */
class SignOutFlow(private val g: com.deutschklinik.app.AppGraph) {
    var busy by mutableStateOf(false); private var asking by mutableStateOf(false)
    fun go(keep: Boolean = false) {
        if (busy) return
        busy = true; asking = false
        g.scope.launch {
            try {
                when (g.account.signOut(keep)) {
                    SignOut.Done -> { g.app.sheet = null; g.app.showToast(g.app.t("Signed out", "Abgemeldet")) }
                    SignOut.AskFirst -> asking = true
                    SignOut.StorageFull -> g.app.showToast(g.app.t("Device storage is full. Keep the app open until your work syncs.", "Gerätespeicher voll. Bitte die App offen lassen, bis deine Änderungen synchronisiert sind."))
                }
            } finally { busy = false }
        }
    }
    @Composable fun Ask() {
        if (asking) AskSheet(tr("Sign out?", "Abmelden?"), tr("Your changes are only on this device. Sign out and resume the save next time?", "Die Änderungen sind nur auf diesem Gerät. Abmelden und beim nächsten Anmelden synchronisieren?"),
            tr("Sign out", "Abmelden"), tr("Stay signed in", "Angemeldet bleiben"), onNo = { asking = false }, onYes = { go(keep = true) })
    }
}
@Composable fun rememberSignOut(): SignOutFlow { val g = LocalGraph.current; return remember { SignOutFlow(g) } }

@Composable
fun ExportLink() {
    val g = LocalGraph.current; val app = LocalApp.current; val context = LocalContext.current
    var data by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val text = data; data = null
        if (uri != null && text != null) app.showToast(if (attempt { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess) app.t("Your data is saved.", "Deine Daten sind gespeichert.") else app.t("The file could not be saved.", "Die Datei konnte nicht gespeichert werden."))
    }
    LaunchedEffect(data) { if (data != null) attempt { save.launch("deutschklinik-data.json") }.onFailure { data = null; app.showToast(app.t("This device has no app to save files.", "Auf diesem Gerät gibt es keine App zum Speichern von Dateien.")) } }
    TextLink(tr("Download my data", "Meine Daten herunterladen"), { if (!busy) { busy = true; g.scope.launch { try { data = g.exportData() } catch (e: Exception) { app.showToast(e.say(app.lang)) } finally { busy = false } } } }, icon = "download", color = Dk.c.fg)
}
