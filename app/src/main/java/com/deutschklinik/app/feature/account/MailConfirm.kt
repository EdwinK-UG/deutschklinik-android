package com.deutschklinik.app.feature.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.LocalGraph
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.SheetMode
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.ui.BtnKind
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkShapeLg
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.Eyebrow
import com.deutschklinik.app.ui.FormMessage
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.Page
import com.deutschklinik.app.ui.PageTitle
import com.deutschklinik.app.ui.TextLink
import com.deutschklinik.app.ui.tr
import kotlinx.coroutines.launch

/** `.email-nudge`: learning goes on; the confirmation can wait a little. */
@Composable
fun MailBanner() {
    val g = LocalGraph.current; val app = LocalApp.current; val account = g.account; val c = Dk.c
    if (!account.signedIn || !account.mailPending) return
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp).clip(DkShapeLg).background(c.card).border(1.dp, c.line, DkShapeLg).padding(14.dp)) {
        Text(tr("Keep learning. Confirm your email when you can.", "Lerne weiter. Bestätige deine E-Mail, sobald du kannst."), color = c.fg, style = DkType.smallSemi)
        Text("${account.mail?.email} · " + tr("Check your inbox or spam folder.", "Prüfe Posteingang und Spamordner."), Modifier.padding(top = 4.dp, bottom = 6.dp), color = c.mut, style = DkType.small)
        DkButton({
            busy = true
            g.scope.launch { try { app.showToast(account.resendMail().of(app.lang)) } catch (e: Exception) { app.showToast(e.say(app.lang)) } finally { busy = false } }
        }, Modifier.align(Alignment.End), small = true, busy = busy, text = tr("Send again", "Erneut senden"))
    }
}

/** `#/confirm-email/…` and `#/stop-email/…`. */
@Composable
fun MailConfirmScreen(route: Route.EmailConfirm) {
    val g = LocalGraph.current; val app = LocalApp.current; val account = g.account
    val stop = route.stop
    val valid = remember(route) { Regex("[a-fA-F0-9-]{36}").matches(route.userId) && Regex("[a-fA-F0-9]{64}").matches(route.token) }
    var busy by remember { mutableStateOf(false) }; var done by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }; var waiting by rememberSaveable { mutableStateOf(false) }
    val mine = account.user?.id.equals(route.userId, true)
    fun go() {
        if (!stop && !mine) {
            error = if (account.signedIn) app.t("This link belongs to a different account. Sign out, then sign in with the account you created with this email address.", "Dieser Link gehört zu einem anderen Konto. Melde dich ab und dann mit dem Konto an, das du mit dieser E-Mail-Adresse erstellt hast.")
            else app.t("Sign in to the account you created with this email address. Your email is confirmed right after that. Did not create an account? Then ignore this email; nothing happens without your password.", "Melde dich mit dem Konto an, das du mit dieser E-Mail-Adresse erstellt hast. Deine E-Mail wird gleich danach bestätigt. Kein Konto erstellt? Dann ignoriere diese E-Mail; ohne dein Passwort passiert nichts.")
            if (!account.signedIn) { waiting = true; app.presentSheet(SheetMode.SignIn) }
            return
        }
        if (busy) return
        busy = true; error = null
        g.scope.launch {
            try {
                account.confirmMail(route.userId, route.token, stop); done = true
                if (!stop) { app.showToast(app.t("Email confirmed. Welcome!", "E-Mail bestätigt. Willkommen!")); app.popToRoot(Tab.Start) }
            } catch (e: Exception) {
                val status = (e as? com.deutschklinik.core.account.ServerRefused)?.status
                error = if (status == 0 || status == 401) e.say(app.lang) else app.t("This link is invalid or expired. Sign in and request a new confirmation email.", "Dieser Link ist ungültig oder abgelaufen. Melde dich an und fordere eine neue Bestätigung an.")
            } finally { busy = false }
        }
    }
    LaunchedEffect(mine, waiting) { if (waiting && mine) { waiting = false; error = null; go() } }
    Page {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Eyebrow("Deutschklinik")
            PageTitle(if (stop) tr("Stop email reminders?", "E-Mail-Erinnerungen beenden?") else tr("One small step.", "Ein kleiner Schritt."))
            Text(if (stop) tr("We will stop these confirmation reminders. Your account will remain available.", "Wir beenden diese Bestätigungserinnerungen. Dein Konto bleibt verfügbar.") else tr("Confirm that this email address belongs to you. You can already use your account.", "Bestätige, dass diese E-Mail-Adresse dir gehört. Du kannst dein Konto bereits nutzen."), color = Dk.c.mut, style = DkType.body)
            if (done) FormMessage(if (stop) tr("Reminders stopped.", "Erinnerungen beendet.") else tr("Email confirmed. Your account is ready.", "E-Mail bestätigt. Dein Konto ist bereit."), good = true) else FormMessage(error)
            if (!valid) Text(tr("Open the link in your latest email, or sign in to request another confirmation email.", "Öffne den Link in deiner neuesten E-Mail oder melde dich an, um einen neuen Link anzufordern."), color = Dk.c.fg, style = DkType.sub)
            else if (!done) DkButton(::go, kind = BtnKind.Primary, busy = busy, text = if (stop) tr("Stop reminders", "Erinnerungen beenden") else tr("Confirm my email", "Meine E-Mail bestätigen"))
            TextLink(tr("Go to my dashboard", "Zu meiner Übersicht"), { app.popToRoot(Tab.Start) }, trailingIcon = "arrow-up-right")
        }
    }
}
