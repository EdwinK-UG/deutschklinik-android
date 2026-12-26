package com.deutschklinik.app.feature.account

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.deutschklinik.app.data.AtomicStore
import com.deutschklinik.app.net.AppJson
import com.deutschklinik.app.net.Http
import com.deutschklinik.app.net.HttpError
import com.deutschklinik.app.net.Supabase
import com.deutschklinik.app.net.arr
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.net.bool
import com.deutschklinik.app.net.json
import com.deutschklinik.app.net.long
import com.deutschklinik.app.net.obj
import com.deutschklinik.app.net.one
import com.deutschklinik.app.net.plain
import com.deutschklinik.app.net.rows
import com.deutschklinik.app.net.text
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.app.state.AppState
import com.deutschklinik.app.state.Feature
import com.deutschklinik.app.state.FeatureMode
import com.deutschklinik.app.state.Level
import com.deutschklinik.app.state.SheetMode
import com.deutschklinik.app.state.SiteSettingsStore
import com.deutschklinik.app.state.Tab
import com.deutschklinik.app.state.UiLang
import com.deutschklinik.core.account.AuthLink
import com.deutschklinik.core.account.JoinCode
import com.deutschklinik.core.account.Pkce
import com.deutschklinik.core.account.ServerRefused
import com.deutschklinik.core.account.SignUpData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException

/**
 * Sign-in, profile, school and what may be opened: `ACCT` (`index.html`) and the account half of `KONTO` (`konto.js`).
 * The server decides about every right; this class only knows what to show.
 */
class AccountStore(
    val api: Supabase, private val http: Http, private val vault: Vault, private val files: AtomicStore, private val prefs: SharedPreferences,
    private val app: AppState, private val site: SiteSettingsStore, private val scope: CoroutineScope, private val now: () -> Long = System::currentTimeMillis,
) {
    private var session: AuthSession? = vault.read(SESSION)?.let { attempt { AppJson.decodeFromString(AuthSession.serializer(), it) }.getOrNull() }
        set(v) { field = v; user = v?.user }
    var user by mutableStateOf(session?.user); private set
    val signedIn get() = user != null

    var profile by mutableStateOf(user?.let { cached(it.id, "profile") }?.let(::Profile)); private set
    /** The learner's school or teacher, or a staff member's own page. */
    var org by mutableStateOf(user?.let { cached(it.id, "org") }?.let(::Org)); private set
    var ownOrgs by mutableStateOf(emptyList<Org>()); private set
    /** Schools where I teach without owning them. */
    var staffOrgIds by mutableStateOf(emptyList<String>()); private set
    var loading by mutableStateOf(false); private set
    /** The profile could not be loaded and nothing is remembered from last time. */
    var unavailable by mutableStateOf(false); private set
    var mail by mutableStateOf<MailStatus?>(null); private set
    var invite by mutableStateOf(prefs.getString("invite", null)?.let { attempt { AppJson.decodeFromString(Invite.serializer(), it) }.getOrNull() }); private set
    var askGuestImport by mutableStateOf(false)
    /** The level sheets that are open. */
    var askLevel by mutableStateOf(false)
    var locked by mutableStateOf<Level?>(null)

    val study = StudyStore(files, UserDataTable(api) { block -> authed(block) }, scope)
    /** Called with the account's id when it is signed in or out; other stores load and drop their data here. */
    val onChange = ArrayList<(AuthUser?) -> Unit>()
    /** Other stores with work of the account that may still wait on this device. */
    val unsent = ArrayList<Unsent>()
    interface Unsent {
        /** Sends what waits. False when something is still only here. */
        suspend fun settle(): Boolean
        /** What waits is stored on the device and survives until the next sign-in. */
        val stored: Boolean
    }

    private var generation = 0
    private var refreshing: Pair<AuthSession, Deferred<String>>? = null

    private fun cached(user: String, what: String): JsonObject? = files.readText(accountDir(user) + "/$what.json")?.let { attempt { AppJson.parseToJsonElement(it) as? JsonObject }.getOrNull() }
    private fun remember(user: String, what: String, value: JsonObject?) { attempt { val f = accountDir(user) + "/$what.json"; if (value == null) files.delete(f) else files.writeText(f, value.toString()) } }

    // --- session ---

    fun start() { user?.let { u -> scope.launch { afterLogin(fresh = false) }; onChange.forEach { it(u) } } }

    private fun keep(answer: JsonObject): AuthSession {
        val access = answer.text("access_token"); val refresh = answer.text("refresh_token")
        val u = answer.obj("user") ?: JsonObject(emptyMap())
        val id = u.text("id") ?: session?.user?.id
        if (access.isNullOrEmpty() || refresh.isNullOrEmpty() || id == null) throw ServerRefused(502, null, "HTTP 502")
        val help = u.obj("user_metadata")?.text("help_lang") ?: session?.user?.takeIf { it.id == id }?.helpLang
        // Counted from now, so a phone with a wrong clock keeps working.
        val s = AuthSession(access, refresh, now() / 1000 + (answer.long("expires_in") ?: 3600), AuthUser(id, u.text("email") ?: session?.user?.email.orEmpty(), help))
        session = s
        vault.write(SESSION, AppJson.encodeToString(AuthSession.serializer(), s))
        return s
    }

    /** A token that is valid for at least another minute. One refresh at a time; the answer counts only for the session it was made for. */
    suspend fun token(force: Boolean = false): String {
        val s = session ?: throw ServerRefused(401, "session_ended", "Not signed in")
        if (!force && s.expiresAt - 60 > now() / 1000) return s.access
        refreshing?.takeIf { it.first === s }?.let { return it.second.await() }
        val job = scope.async {
            try {
                val answer = api.call("/auth/v1/token?grant_type=refresh_token", "POST", json("refresh_token" to s.refresh)).one() ?: throw ServerRefused(502, null, "HTTP 502")
                if (session !== s) throw ServerRefused(401, "session_ended", "Session changed")
                Result.success(keep(answer).access)
            } catch (e: ServerRefused) {
                if (session === s && e.status in 400..499 && e.status != 429) {
                    endSession(); app.showToast(app.t("Your session has ended. Please sign in again.", "Sitzung abgelaufen – bitte neu anmelden."))
                    Result.failure(ServerRefused(401, "session_ended", "Session ended"))
                } else Result.failure(e)
            } finally { if (refreshing?.first === s) refreshing = null }
        }
        val single = scope.async { job.await().getOrThrow() }
        refreshing = s to single
        return single.await()
    }

    /** Runs [block] with a token; one that the server no longer accepts is renewed once. */
    suspend fun <T> authed(block: suspend (String) -> T): T {
        val t = token()
        return try { block(t) } catch (e: ServerRefused) { if (e.status == 401 && user != null) block(token(force = true)) else throw e }
    }

    /** [known] is called as soon as the password is accepted, before profile and lists are loaded. */
    suspend fun signInThen(email: String, password: String, known: () -> Unit = {}) {
        val answer = api.call("/auth/v1/token?grant_type=password", "POST", json("email" to email.trim(), "password" to password)).one() ?: throw ServerRefused(502, null, "HTTP 502")
        begin(answer, fresh = true, known)
    }

    private suspend fun begin(answer: JsonObject, fresh: Boolean, known: () -> Unit = {}) {
        val other = answer.obj("user")?.text("id")
        if (session != null && other != session?.user?.id) endSession()
        val s = keep(answer)
        profile = cached(s.user.id, "profile")?.let(::Profile); org = cached(s.user.id, "org")?.let(::Org)
        onChange.forEach { it(s.user) }
        known()
        afterLogin(fresh)
    }

    private suspend fun afterLogin(fresh: Boolean) {
        val gen = ++generation; val u = user ?: return
        val welcome = scope.launch { attempt { authed { api.workerCall("/welcome", token = it) } } }
        val account = scope.async { load(); if (gen == generation) finishTeachingSetup() }
        val state = scope.async { refreshMail() }
        study.sync.start(u.id)
        account.await(); state.await(); welcome.join()
        if (gen != generation) return
        if (fresh && study.hasGuestWork) askGuestImport = true
        acceptInvite()
    }

    /** What sign-up does with [answer]: signed in at once, or a letter in the inbox (false). */
    suspend fun signUp(email: String, password: String, data: JsonObject, logo: Logo?, known: () -> Unit = {}): Boolean {
        val pkce = newLink("signup")
        val answer = try {
            api.call("/auth/v1/signup?redirect_to=${Supabase.enc(AppConfig.AUTH_CALLBACK)}", "POST",
                json("email" to email.trim(), "password" to password, "data" to data, "code_challenge" to pkce.first, "code_challenge_method" to "s256")).one()
        } catch (e: Exception) { dropLink(pkce.second); throw e }
        val u = answer?.obj("user") ?: answer
        if (answer?.text("access_token") == null && (u?.get("identities") as? kotlinx.serialization.json.JsonArray)?.isEmpty() == true) {
            dropLink(pkce.second); throw ServerRefused(422, "user_already_exists", "User already registered")
        }
        data.text("help_lang")?.let(::storeHelpLang)
        prefs.edit { putString("signup", json("email" to email.trim().lowercase(), "data" to data).toString()) }
        if (logo != null) attempt { files.writeText(PENDING_LOGO, AppJson.encodeToString(PendingLogo.serializer(), PendingLogo(email.trim().lowercase(), logo))) }
        if (answer?.text("access_token") == null) return false
        dropLink(pkce.second); begin(answer, fresh = true, known)
        return true
    }

    suspend fun sendReset(email: String) {
        val pkce = newLink("recovery")
        try {
            api.call("/auth/v1/recover?redirect_to=${Supabase.enc(AppConfig.AUTH_CALLBACK)}", "POST", json("email" to email.trim(), "code_challenge" to pkce.first, "code_challenge_method" to "s256"))
        } catch (e: Exception) { dropLink(pkce.second); throw e }
    }

    suspend fun changePassword(next: String) { authed { api.call("/auth/v1/user", "PUT", json("password" to next), it) } }

    /** Uploads first. Edits that would stay only on this device need the learner's yes ([keepOnDevice]). */
    suspend fun signOut(keepOnDevice: Boolean = false): SignOut {
        val s = session ?: return SignOut.Done
        val lists = study.sync.settle(); val rest = unsent.filterNot { it.settle() }
        if (!lists || rest.isNotEmpty()) {
            if ((!lists && !study.sync.keep()) || rest.any { !it.stored }) return SignOut.StorageFull
            if (!keepOnDevice) return SignOut.AskFirst
        }
        if (session !== s && session?.user?.id != s.user.id) return SignOut.Done
        val access = session?.access ?: s.access
        scope.launch { attempt { api.call("/auth/v1/logout", "POST", token = access) } }
        endSession()
        return SignOut.Done
    }

    /** Waiting edits stay on the device for this account's next sign-in; everything else of it leaves the app. */
    private fun endSession(forget: Boolean = false) {
        val u = user ?: return
        generation++
        study.sync.end(forget)
        session = null; vault.delete(SESSION); vault.delete("pkce_recovery")
        profile = null; org = null; ownOrgs = emptyList(); staffOrgIds = emptyList(); mail = null; unavailable = false; loading = false; askGuestImport = false
        onChange.forEach { it(null) }
        if (forget) files.deleteTree(accountDir(u.id)) else { remember(u.id, "profile", null); remember(u.id, "org", null) }
        for (t in listOf(Tab.Vocab, Tab.Grammar)) app.popToRoot(t)
        if (app.tab !in listOf(Tab.Start, Tab.Words, Tab.Games)) app.tab = Tab.Start
    }

    // --- e-mail links ---

    @Serializable private data class PendingLink(val verifier: String, val at: Long)
    private fun newLink(kind: String): Pair<String, String> {
        val v = Pkce.verifier()
        vault.write("pkce_$kind", AppJson.encodeToString(PendingLink.serializer(), PendingLink(v, now())))
        return Pkce.challenge(v) to kind
    }
    private fun dropLink(kind: String) = vault.delete("pkce_$kind")

    /** An opened link from a confirmation or password e-mail. Only a code that fits a request from this device counts. */
    suspend fun openAuthLink(link: String) {
        val l = AuthLink.parse(link) ?: return
        val expired = app.t("This link has expired or was already used. Please request a new one.", "Der Link ist abgelaufen oder wurde schon benutzt. Bitte fordere einen neuen an.")
        if (l is AuthLink.Failed) { app.presentSheet(SheetMode.SignIn); app.showToast(if (l.expired) expired else app.t("Sign-in did not work. Please try again.", "Anmeldung fehlgeschlagen. Bitte versuche es erneut.")); return }
        val code = (l as AuthLink.Code).code
        val waiting = listOf("recovery", "signup").mapNotNull { k -> vault.read("pkce_$k")?.let { v -> attempt { k to AppJson.decodeFromString(PendingLink.serializer(), v) }.getOrNull() } }.sortedByDescending { it.second.at }
        if (waiting.isEmpty()) { app.presentSheet(SheetMode.SignIn); app.showToast(app.t("Please open the link on the device where you asked for it, or sign in here.", "Bitte öffne den Link auf dem Gerät, auf dem du ihn angefordert hast, oder melde dich hier an.")); return }
        var last: ServerRefused? = null
        for ((kind, p) in waiting) {
            val answer = try { api.call("/auth/v1/token?grant_type=pkce", "POST", json("auth_code" to code, "code_verifier" to p.verifier)).one() } catch (e: ServerRefused) { last = e; if (e.status == 0) break; continue }
            if (answer?.text("access_token") == null) continue
            dropLink(kind)
            app.sheet = null
            app.showToast(if (kind == "recovery") app.t("Please choose a new password", "Bitte neues Passwort festlegen") else app.t("E-mail confirmed – you are signed in", "E-Mail bestätigt – du bist angemeldet"))
            if (kind == "recovery") app.presentSheet(SheetMode.NewPassword) else { app.popToRoot(Tab.Start); app.tab = Tab.Start }
            begin(answer, fresh = true)
            return
        }
        app.presentSheet(SheetMode.SignIn); app.showToast(if (last?.status == 0) last.plain(app.lang) else expired)
    }

    // --- profile and school ---

    private suspend fun q(path: String, method: String = "GET", body: JsonElement? = null, prefer: String? = null): JsonElement? =
        authed { api.call(path, method, body, it, prefer?.let { p -> mapOf("Prefer" to p) } ?: emptyMap()) }
    suspend fun rpc(name: String, body: JsonObject = JsonObject(emptyMap())): JsonElement? = authed { api.rpc(name, body, it) }

    /** `load()` (`konto.js`). What is remembered stays visible while loading and without a connection. */
    suspend fun load() {
        val u = user ?: return; val gen = generation
        fun current() = gen == generation && user?.id == u.id
        loading = true
        try {
            var p = q("/rest/v1/profiles?select=*&user_id=eq.${u.id}").rows().firstOrNull()
            if (p == null && current()) { createProfile(u); p = q("/rest/v1/profiles?select=*&user_id=eq.${u.id}").rows().firstOrNull() }
            if (!current()) return
            val found = Profile(p ?: throw ServerRefused(404, null, "Profile unavailable"))
            prefs.edit { remove("signup") }
            var school = if (found.orgId != null) attempt { rpc("my_org").one() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let(::Org) else null
            var own = emptyList<Org>(); var staff = emptyList<String>()
            if (found.isStaff) attempt {
                own = q("/rest/v1/orgs?select=*&owner=eq.${u.id}&order=created_at").rows().map(::Org)
                staff = q("/rest/v1/org_members?select=org_id&member_role=eq.teacher&user_id=eq.${u.id}").rows().mapNotNull { it.text("org_id") }.filter { id -> own.none { it.id == id } }
            }
            if (!current()) return
            school = school ?: own.firstOrNull()
            profile = found; org = school; ownOrgs = own; staffOrgIds = staff; unavailable = false
            remember(u.id, "profile", found.raw); remember(u.id, "org", school?.raw)
            UiLang.of(found.uiLang)?.let { if (it != app.lang) app.chooseLang(it) }
        } catch (e: ServerRefused) {
            if (current()) unavailable = profile == null
        } finally { if (current()) loading = false }
    }

    /** Older accounts may have no profile row yet; the site creates it the same way. */
    private suspend fun createProfile(u: AuthUser) {
        val su = prefs.getString("signup", null)?.let { attempt { AppJson.parseToJsonElement(it) as? JsonObject }.getOrNull() }?.takeIf { it.text("email").equals(u.email, true) }?.obj("data")
        val b = LinkedHashMap<String, JsonElement>(); b["user_id"] = JsonPrimitive(u.id)
        su?.text("name")?.let { b["display_name"] = JsonPrimitive(it.take(60)) }
        su?.text("level")?.takeIf { Level.of(it) != null }?.let { b["level"] = JsonPrimitive(it); if (su.text("join") == null) b["unlocked"] = kotlinx.serialization.json.JsonArray(listOf(JsonPrimitive(it))) }
        if (su?.text("role") in setOf("teacher", "school") && su?.text("invite") == null) { b["requested_role"] = JsonPrimitive(su!!.text("role")); b["request_info"] = su.obj("info") ?: JsonNull }
        su?.text("lang")?.takeIf { UiLang.of(it) != null }?.let { b["ui_lang"] = JsonPrimitive(it) }
        try { q("/rest/v1/profiles", "POST", JsonObject(b), "return=minimal") } catch (e: ServerRefused) {
            if (e.status == 400) q("/rest/v1/profiles", "POST", json("user_id" to u.id), "return=minimal") else if (e.status != 409) throw e
        }
    }

    /** Saves only the given columns. */
    suspend fun saveProfile(body: JsonObject) {
        val u = user ?: return; val p = profile ?: return
        q("/rest/v1/profiles?user_id=eq.${u.id}", "PATCH", body, "return=minimal")
        if (user?.id != u.id) return
        profile = Profile(JsonObject(p.raw + body)).also { remember(u.id, "profile", it.raw) }
        UiLang.of(body.text("ui_lang"))?.let { if (it != app.lang) app.chooseLang(it) }
    }

    /** The menu language; with an account it is saved there, because the account decides on every device. */
    fun toggleLang() {
        app.toggleLang()
        val chosen = app.lang.code
        if (profile != null && profile?.uiLang != chosen) scope.launch { attempt { saveProfile(json("ui_lang" to chosen)) } }
    }

    suspend fun setCourse(l: Level) = saveProfile(json("level" to l.name))
    suspend fun unlock(l: Level) {
        val p = profile ?: return
        saveProfile(if (p.orgId != null) json("level" to l.name) else json("level" to l.name, "unlocked" to (p.unlocked + l).distinct().sorted().map { it.name }))
    }
    suspend fun unenroll(l: Level) {
        val p = profile ?: return; val rest = p.unlocked - l
        saveProfile(if (p.level == l) json("unlocked" to rest.map { it.name }, "level" to rest.lastOrNull()?.name) else json("unlocked" to rest.map { it.name }))
    }

    private suspend fun finishTeachingSetup() {
        val p = profile ?: return
        if (p.requestedRole != null) attempt { rpc("complete_teacher_onboarding"); load() }
        attempt { uploadPendingLogo() }
    }

    // --- rights: what to show (`konto.js`) ---

    val isFounder get() = profile?.role == Role.Founder
    val isStaff get() = profile?.isStaff == true

    fun canOpen(l: Level): Boolean = site.openAccess || signedIn && (isStaff || profile?.unlocked?.contains(l) == true)
    fun isPending(l: Level): Boolean = !canOpen(l) && profile?.orgId != null && profile?.level == l
    /** The learner's current course. */
    val level: Level? get() = profile?.takeIf { it.role == Role.Learner }?.let { p -> p.level?.takeIf(::canOpen) ?: p.unlocked.lastOrNull() }
    val passMark: Int get() = org?.passMark ?: 70

    fun can(f: Feature): Boolean {
        if (isFounder || site.openAccess) return true
        return when (site.settings.mode(f)) {
            FeatureMode.Everyone -> true
            FeatureMode.Off -> false
            FeatureMode.Account -> signedIn
            FeatureMode.Enrolled -> signedIn && (isStaff || profile?.unlocked?.isNotEmpty() == true)
        }
    }
    /** Switched off by the owner: the part disappears from the menus. */
    fun isOff(f: Feature) = site.settings.mode(f) == FeatureMode.Off && !isFounder

    // --- language of the grammar explanations ---

    var deviceHelpLang by mutableStateOf(prefs.getString("help_lang", null)); private set
    private fun storeHelpLang(l: String) { deviceHelpLang = l; prefs.edit { putString("help_lang", l) } }
    val helpLang: String get() = listOf(user?.helpLang, deviceHelpLang).firstOrNull { it in HELP_LANGS } ?: "de"

    /** False when only this device knows it. */
    suspend fun setHelpLang(l: String): Boolean {
        if (l !in HELP_LANGS) return false
        storeHelpLang(l)
        val s = session ?: return true
        if (s.user.helpLang == l) return true
        // chosen here: it counts at once, also without a connection
        session = s.copy(user = s.user.copy(helpLang = l)).also { vault.write(SESSION, AppJson.encodeToString(AuthSession.serializer(), it)); user = it.user }
        return attempt { authed { api.call("/auth/v1/user", "PUT", json("data" to json("help_lang" to l)), it) } }.isSuccess
    }

    // --- confirming the e-mail address (`js/email-verification.js`) ---

    suspend fun refreshMail() {
        val u = user ?: return; val gen = generation
        attempt { rpc("email_verification_status").one() }.getOrNull()?.let { r ->
            if (gen != generation || user?.id != u.id) return
            mail = MailStatus(r.bool("required") == true, r.bool("verified") == true, r.text("email") ?: u.email, r.bool("stopped") == true)
            if (r.bool("initial_pending") == true) attempt { sendConfirmation() }
        }
    }
    val mailPending get() = mail?.let { it.required && !it.verified && !it.stopped } == true
    private suspend fun sendConfirmation() { authed { api.workerCall("/email-verification/send", token = it) } }

    suspend fun resendMail(): Message {
        val r = rpc("request_email_verification").one()
        if (r?.bool("verified") == true) { refreshMail(); return Message("Your e-mail is confirmed.", "Deine E-Mail ist bestätigt.") }
        if (r?.bool("wait") == true || (r?.long("wait") ?: 0) > 0) return Message("Please wait before requesting another email. Check your inbox and spam folder.", "Bitte warte vor der nächsten Anfrage. Prüfe auch den Spamordner.")
        attempt { sendConfirmation() }
        return Message("Confirmation email requested. Check your inbox and spam folder.", "Bestätigungs-E-Mail angefordert. Prüfe auch den Spamordner.")
    }

    /** Stopping reminders needs only the link; confirming also needs a sign-in to the same account. */
    suspend fun confirmMail(userId: String, token: String, stop: Boolean) {
        val body = json("p_user" to userId, "p_token" to token, "p_stop" to stop)
        val r = if (stop) api.rpc("confirm_email_token", body) else rpc("confirm_email_token", body)
        if (r.one()?.bool("ok") == false || (r as? JsonPrimitive)?.content == "false") throw ServerRefused(400, null, "invalid")
        if (user?.id.equals(userId, true)) { refreshMail(); load(); finishTeachingSetup(); acceptInvite() }
    }

    // --- invitations and codes ---

    private fun keepInvite(i: Invite?) { invite = i; prefs.edit { if (i == null) remove("invite") else putString("invite", AppJson.encodeToString(Invite.serializer(), i)) } }

    /** A link or code from a school, a teacher or the owner. */
    suspend fun openInvite(raw: String) {
        val code = JoinCode.clean(raw); if (code.isEmpty()) return
        val pv = try { api.rpc("invite_preview", json("p_code" to code)).one()?.takeIf { it.isNotEmpty() } } catch (e: ServerRefused) { if (e.status == 0) { app.showToast(e.plain(app.lang)); return }; null }
        if (pv == null) { keepInvite(null); app.showToast(app.t("This invitation is no longer valid. Please ask for a new link.", "Diese Einladung ist nicht mehr gültig. Bitte frag nach einem neuen Link.")); return }
        keepInvite(Invite(code, pv))
        if (signedIn) acceptInvite() else app.presentSheet(SheetMode.SignUp)
    }

    private suspend fun acceptInvite() {
        val i = invite ?: return; val u = user ?: return
        if (profile == null || mail?.let { it.required && !it.verified } == true) return
        try {
            rpc(if (i.toOrg) "join_with_code" else "redeem_invite", json("p_code" to i.code))
            if (user?.id != u.id) return
            keepInvite(null); app.showToast(app.t("Invitation accepted", "Einladung angenommen")); load()
        } catch (e: ServerRefused) {
            if (user?.id != u.id) return
            if (Regex("invalid code|expired", RegexOption.IGNORE_CASE).containsMatchIn(e.message.orEmpty())) keepInvite(null)
            app.showToast(e.plain(app.lang))
        }
    }

    /** `join(code)`: a school's or teacher's code, else one from the owner. */
    suspend fun join(raw: String) {
        val code = JoinCode.clean(raw)
        if (code.isEmpty()) throw Message("This code is invalid or has expired.", "Dieser Code ist ungültig oder abgelaufen.")
        if (!signedIn) return openInvite(code)
        val welcome = try {
            val r = rpc("join_with_code", json("p_code" to code)).one(); val name = r?.text("org").orEmpty()
            app.t("Welcome to $name!", "Willkommen bei $name!")
        } catch (e: ServerRefused) {
            if (!e.message.orEmpty().contains("invalid code", true)) throw e
            rpc("redeem_invite", json("p_code" to code)); app.t("Invitation accepted", "Einladung angenommen")
        }
        app.showToast(welcome); app.sheet = null; load(); app.popToRoot(Tab.Start); app.tab = Tab.Start
    }

    suspend fun leaveSchool() {
        val o = org ?: return; val u = user ?: return
        q("/rest/v1/org_members?org_id=eq.${o.id}&user_id=eq.${u.id}", "DELETE"); org = null; load()
    }

    /** Assignments for a school learner (`viewLearner()`, `konto.js:567`). Quietly empty offline or if not installed. */
    suspend fun learnerAssignments(): List<com.deutschklinik.core.grammar.CourseStats.LearnerTask> {
        if (!signedIn || profile?.orgId == null) return emptyList()
        val rows = attempt { q("/rest/v1/assignments?select=*&order=due_at.asc.nullslast").rows() }.getOrDefault(emptyList())
        return rows.mapNotNull { r ->
            val id = r.text("id") ?: return@mapNotNull null
            val title = r.text("title").orEmpty()
            val dueRaw = r.text("due_at")?.takeIf { it.isNotBlank() }
            val dueMs = dueRaw?.let { com.deutschklinik.core.Iso.ms(it) ?: parseDateOnly(it) }
            val pm = r.long("pass_mark")?.toInt()?.takeIf { it > 0 }
            val items = r.arr("items").orEmpty().filterIsInstance<JsonObject>().mapNotNull { itObj ->
                val ch = com.deutschklinik.core.grammar.CourseStats.validChapter(itObj.long("ch")?.toInt()) ?: return@mapNotNull null
                val ex = com.deutschklinik.core.grammar.CourseStats.validExercise(itObj.text("ex"))
                val req = itObj.arr("required")?.mapNotNull { el -> (el as? JsonPrimitive)?.content?.let(com.deutschklinik.core.grammar.CourseStats::validExercise) }
                com.deutschklinik.core.grammar.CourseStats.TaskItem(ch, ex, req)
            }
            com.deutschklinik.core.grammar.CourseStats.LearnerTask(id, title, dueRaw, dueMs, pm, items)
        }
    }

    private fun parseDateOnly(s: String): Long? = attempt {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.parse(s.take(10))?.time
    }.getOrNull()

    // --- teachers and schools ---

    /** True when the workspace is open; false while the e-mail still has to be confirmed. */
    suspend fun registerTeaching(kind: Role, info: JsonObject, logo: Logo?): Boolean {
        val full = if (logo != null) JsonObject(info + ("logo_url" to JsonPrimitive(uploadLogo(logo)))) else info
        val made = try { rpc("register_teaching_account", json("p_kind" to kind.key, "p_info" to full)) } catch (e: ServerRefused) { if (e.message.orEmpty().contains("confirm your email", true)) null else throw e }
        load()
        return made != null && made !is JsonNull && profile?.requestedRole == null
    }

    /** The picture's public address. */
    suspend fun uploadLogo(logo: Logo): String {
        val u = user ?: throw ServerRefused(401, "session_ended", "Not signed in")
        val path = "${u.id}/logo-${now()}.${logo.extension}"
        authed { t ->
            val r = try { http.upload(api.base + "/storage/v1/object/logos/$path", logo.bytes, logo.type, mapOf("apikey" to AppConfig.SUPABASE_PUBLIC_KEY, "Authorization" to "Bearer $t", "x-upsert" to "true")) } catch (e: HttpError) { throw ServerRefused(e.status, null, "HTTP ${e.status}") } catch (e: IOException) { throw ServerRefused(0, null, "No connection") }
            r
        }
        return api.base + "/storage/v1/object/public/logos/$path"
    }

    /** The logo chosen at sign-up waits on the device until the account exists. */
    private suspend fun uploadPendingLogo() {
        val u = user ?: return; val p = profile ?: return
        val w = files.readText(PENDING_LOGO)?.let { attempt { AppJson.decodeFromString(PendingLogo.serializer(), it) }.getOrNull() } ?: return
        if (!w.email.equals(u.email, true)) return
        val own = ownOrgs.firstOrNull()
        if (own == null && p.requestedRole == null) return
        val url = uploadLogo(w.logo)
        if (own != null) q("/rest/v1/orgs?id=eq.${own.id}", "PATCH", json("logo_url" to url), "return=minimal")
        else q("/rest/v1/profiles?user_id=eq.${u.id}", "PATCH", json("request_info" to JsonObject((p.raw.obj("request_info") ?: JsonObject(emptyMap())) + ("logo_url" to JsonPrimitive(url)))), "return=minimal")
        files.delete(PENDING_LOGO); load()
    }

    fun signUpData(role: Role, name: String, level: Level?, help: String?, info: JsonObject?): JsonObject =
        SignUpData.of(role.key, app.lang.code, name, level?.name, help, info, invite?.takeIf { it.toOrg }?.code, invite?.takeIf { !it.toOrg }?.code)

    // --- my data ---

    /** `exportData()`: profile, lists, cards and preferences; [practice] adds the results. */
    suspend fun export(practice: JsonObject = JsonObject(emptyMap())): String {
        val u = user ?: throw ServerRefused(401, "session_ended", "Not signed in")
        val row = q("/rest/v1/profiles?select=*&user_id=eq.${u.id}").rows().firstOrNull()
        val all = JsonObject(json("exported_at" to isoNow(now()), "profile" to row, "lists" to study.lists, "decks" to study.decks, "prefs" to study.prefs) + practice)
        return Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), all)
    }

    /** Deletes the account on the server. Only its clear yes removes the data on this device. */
    suspend fun delete(typed: String) {
        val u = user ?: return
        if (!typed.trim().equals(u.email.trim(), true)) throw Message("The e-mail address does not match your account.", "Die E-Mail-Adresse stimmt nicht mit deinem Konto überein.")
        val r = try { authed { api.call("/functions/v1/delete-account", "POST", json("email" to u.email), it) } } catch (e: ServerRefused) {
            if (e.status == 404 || e.status == 501) throw Message("Your account can't be deleted in the app right now. Please write to ${AppConfig.SUPPORT_EMAIL}; we will delete it for you.", "Dein Konto kann gerade nicht in der App gelöscht werden. Bitte schreib an ${AppConfig.SUPPORT_EMAIL}; wir löschen es für dich.")
            if (e.status == 403) throw Message("The site owner's account can't be deleted from the app.", "Das Konto des Betreibers kann nicht in der App gelöscht werden.")
            if (e.status == 409 && e.message.orEmpty().contains("school", true)) throw Message("You run a school that still has members. Hand it over or close it on deutschklinik.com first.", "Du leitest eine Schule, die noch Mitglieder hat. Übergib oder schließe sie zuerst auf deutschklinik.com.")
            throw e
        }
        if ((r as? JsonObject)?.bool("deleted") != true) throw Message("The server did not confirm the deletion. Your account still exists.", "Der Server hat die Löschung nicht bestätigt. Dein Konto besteht weiter.")
        if (user?.id == u.id) endSession(forget = true)
    }

    fun onForeground() { if (signedIn) scope.launch { study.sync.refresh(); if (mailPending) refreshMail(); if (unavailable) load() } }
    fun onBackground() { if (signedIn) scope.launch { study.sync.push() } }

    companion object {
        private const val SESSION = "session"
        private const val PENDING_LOGO = "guest/logo.json"
        val HELP_LANGS = listOf("de", "en", "fr", "sw")
        private fun isoNow(ms: Long) = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.ROOT).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(ms))
    }
}
