package com.deutschklinik.app

import android.app.Application
import android.content.Context
import com.deutschklinik.app.data.AtomicStore
import com.deutschklinik.app.feature.account.AccountStore
import com.deutschklinik.app.feature.account.MemoryVault
import com.deutschklinik.app.feature.account.Message
import com.deutschklinik.app.feature.account.SignOut
import com.deutschklinik.app.net.Http
import com.deutschklinik.app.net.Supabase
import com.deutschklinik.app.net.json
import com.deutschklinik.app.state.AppState
import com.deutschklinik.app.state.Level
import com.deutschklinik.app.state.SheetMode
import com.deutschklinik.app.state.SiteSettingsStore
import com.deutschklinik.core.account.Pkce
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.Collections

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AccountStoreTest {
    private val web = MockWebServer()
    private val seen: MutableList<RecordedRequest> = Collections.synchronizedList(ArrayList())
    /** Answers by path start; the first match wins. */
    private val answers = LinkedHashMap<String, (RecordedRequest) -> MockResponse>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val vault = MemoryVault()
    private lateinit var files: AtomicStore
    private lateinit var app: AppState
    private var clock = 1_000_000_000L

    private fun ok(body: String, code: Int = 200) = MockResponse(code = code, body = body)
    private fun path(r: RecordedRequest) = r.url.encodedPath + (r.url.encodedQuery?.let { "?$it" } ?: "")
    private fun session(user: String, n: Int = 1) = """{"access_token":"a-$user-$n","refresh_token":"r-$user-$n","expires_in":3600,"user":{"id":"$user","email":"$user@example.test"}}"""

    @Before fun start() {
        web.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen.add(request); val p = path(request)
                return answers.entries.firstOrNull { p.startsWith(it.key) }?.value?.invoke(request) ?: ok("[]")
            }
        }
        web.start()
        answers["/rest/v1/profiles?select"] = { r -> val u = r.url.queryParameter("user_id")!!.drop(3); ok("""[{"user_id":"$u","role":"learner","level":"A2","unlocked":["A1","A2"],"ui_lang":"auto","display_name":"$u"}]""") }
        answers["/rest/v1/rpc/email_verification_status"] = { ok("""{"required":false,"verified":true}""") }
        answers["/worker"] = { ok("{}") }
        val c: Context = RuntimeEnvironment.getApplication()
        files = AtomicStore(File(c.filesDir, "t${System.nanoTime()}"))
        app = AppState(c.getSharedPreferences("s", 0))
    }

    @After fun stop() { scope.cancel(); web.close() }

    private fun store(): AccountStore {
        val c = RuntimeEnvironment.getApplication(); val prefs = c.getSharedPreferences("s", 0); val http = Http(null)
        val base = web.url("/").toString().trimEnd('/')
        return AccountStore(Supabase(http, base, "$base/worker", "public"), http, vault, files, prefs, app, SiteSettingsStore(http, prefs), scope) { clock }
    }

    private fun signedIn(user: String = "anna"): AccountStore = runBlocking {
        answers["/auth/v1/token?grant_type=password"] = { ok(session(user)) }
        store().also { it.signInThen("$user@example.test", "secret1") }
    }

    private fun sent(start: String) = seen.count { path(it).startsWith(start) }

    @Test fun signInLoadsTheAccount() {
        val a = signedIn()
        assertEquals("anna@example.test", a.user?.email); assertEquals(Level.A2, a.level); assertTrue(a.canOpen(Level.A1)); assertFalse(a.canOpen(Level.B1))
        assertTrue(seen.all { it.headers["Origin"] == null }); assertEquals("Bearer a-anna-1", seen.last { path(it).startsWith("/rest/v1/user_data") }.headers["Authorization"])
    }

    @Test fun oneRefreshForManyCallers() = runBlocking {
        val a = signedIn(); clock += 3_600_000
        answers["/auth/v1/token?grant_type=refresh_token"] = { Thread.sleep(80); ok(session("anna", 2)) }
        val got = (1..5).map { async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { a.token() } }.awaitAll()
        assertEquals(setOf("a-anna-2"), got.toSet()); assertEquals(1, sent("/auth/v1/token?grant_type=refresh_token"))
    }

    @Test fun aRefusedTokenIsRenewedOnce() = runBlocking {
        val a = signedIn()
        answers["/auth/v1/token?grant_type=refresh_token"] = { ok(session("anna", 2)) }
        answers["/rest/v1/thing"] = { r -> if (r.headers["Authorization"] == "Bearer a-anna-2") ok("[1]") else ok("""{"code":"PGRST301","message":"JWT expired"}""", 401) }
        assertEquals("[1]", a.authed { a.api.call("/rest/v1/thing", token = it) }.toString())
    }

    @Test fun aDeadSessionEndsButKeepsWaitingEdits() = runBlocking {
        val a = signedIn(); answers["/rest/v1/user_data"] = { ok("{}", 503) }
        a.study.edit("lists", json("x" to json("name" to "Reise")))
        clock += 3_600_000; answers["/auth/v1/token?grant_type=refresh_token"] = { ok("""{"error_code":"refresh_token_not_found"}""", 400) }
        try { a.token(); fail() } catch (_: com.deutschklinik.core.account.ServerRefused) {}
        assertNull(a.user); assertTrue(a.study.lists.isEmpty()); assertTrue(files.readText("accounts/anna/study.json")!!.contains("Reise")); assertNull(vault.read("session"))
    }

    @Test fun unsentGrammarResultsAreAskedAboutBeforeSigningOut() = runBlocking {
        val s = signedIn(); var sent = false; var stored = true
        s.unsent.add(object : AccountStore.Unsent { override suspend fun settle() = sent; override val stored get() = stored })
        assertEquals(SignOut.AskFirst, s.signOut()); assertNotNull(s.user)
        stored = false; assertEquals(SignOut.StorageFull, s.signOut(keepOnDevice = true)); assertNotNull(s.user)
        stored = true; sent = true; assertEquals(SignOut.Done, s.signOut()); assertNull(s.user)
    }

    @Test fun noInternetDoesNotSignOut() = runBlocking {
        val a = signedIn(); clock += 3_600_000
        answers["/auth/v1/token?grant_type=refresh_token"] = { ok("busy", 503) }
        try { a.token(); fail() } catch (_: com.deutschklinik.core.account.ServerRefused) {}
        assertNotNull(a.user)
        // The next start without a connection still knows the account and its course.
        web.close(); val b = store(); b.start()
        assertEquals("anna@example.test", b.user?.email); assertEquals(Level.A2, b.level); assertFalse(b.unavailable)
    }

    @Test fun signingOutAsksWhenWorkWouldStayHere() = runBlocking {
        val a = signedIn(); answers["/rest/v1/user_data"] = { ok("{}", 503) }
        a.study.edit("lists", json("x" to json("name" to "Reise")))
        assertEquals(SignOut.AskFirst, a.signOut()); assertNotNull(a.user)
        assertEquals(SignOut.Done, a.signOut(keepOnDevice = true)); assertNull(a.user); assertTrue(files.exists("accounts/anna/study.json"))
        // Another account sees nothing of it.
        answers.remove("/rest/v1/user_data"); val b = signedIn("ben")
        assertTrue(b.study.lists.isEmpty()); assertTrue(files.exists("accounts/anna/study.json"))
    }

    @Test fun guestWorkMovesOnlyWhenAsked() = runBlocking {
        val s = store(); s.study.edit("lists", json("g" to json("name" to "Gast")))
        answers["/auth/v1/token?grant_type=password"] = { ok(session("anna")) }
        s.signInThen("anna@example.test", "secret1")
        assertTrue(s.askGuestImport); assertTrue(s.study.lists.isEmpty())
        answers["/rest/v1/user_data"] = { ok("{}", 503) }
        s.study.importGuest(); assertTrue("g" in s.study.lists); assertFalse(s.study.hasGuestWork)
        s.signOut(keepOnDevice = true); assertTrue(s.study.lists.isEmpty())
    }

    @Test fun onlyAClearYesDeletes() = runBlocking {
        val a = signedIn(); val fn = "/functions/v1/delete-account"
        try { a.delete("someone@example.test"); fail() } catch (_: Message) {}
        assertEquals(0, sent(fn))
        for (answer in listOf(ok("""{"ok":true}"""), ok("""{"deleted":false}"""), ok(""), ok("""{"error":"x"}""", 404))) {
            answers[fn] = { answer }; try { a.delete("anna@example.test"); fail() } catch (_: Message) {}
            assertNotNull(a.user)
        }
        answers[fn] = { ok("""{"deleted":true}""") }; a.delete(" Anna@example.test ")
        assertNull(a.user); assertFalse(files.exists("accounts/anna"))
    }

    @Test fun emailLinksNeedTheSecretFromThisDevice() = runBlocking {
        val s = store()
        s.openAuthLink("deutschklinik://auth-callback?code=stolen-code-1"); assertNull(s.user); assertEquals(0, sent("/auth/v1/token"))
        s.openAuthLink("deutschklinik://auth-callback#access_token=evil&refresh_token=evil"); assertNull(s.user)
        var challenge = ""
        answers["/auth/v1/recover"] = { r -> challenge = Regex("\"code_challenge\":\"([^\"]+)\"").find(r.body!!.utf8())!!.groupValues[1]; ok("{}") }
        s.sendReset("anna@example.test")
        answers["/auth/v1/token?grant_type=pkce"] = { r -> val v = Regex("\"code_verifier\":\"([^\"]+)\"").find(r.body!!.utf8())!!.groupValues[1]; if (Pkce.challenge(v) == challenge && "good-code" in r.body!!.utf8()) ok(session("anna")) else ok("""{"error_code":"bad"}""", 400) }
        s.openAuthLink("deutschklinik://auth-callback?code=wrong-code"); assertNull(s.user)
        s.openAuthLink("deutschklinik://auth-callback?code=good-code"); assertEquals("anna", s.user?.id); assertEquals(SheetMode.NewPassword, app.sheet)
        // Used once.
        s.signOut(); s.openAuthLink("deutschklinik://auth-callback?code=good-code"); assertNull(s.user)
    }

    @Test fun leavingACourse() = runBlocking {
        val a = signedIn(); val bodies = ArrayList<String>()
        answers["/rest/v1/profiles?user_id"] = { r -> bodies.add(r.body!!.utf8()); ok("", 204) }
        a.unenroll(Level.A2); assertEquals("""{"unlocked":["A1"],"level":"A1"}""", bodies.last()); assertEquals(Level.A1, a.level)
        a.unlock(Level.B1); assertEquals("""{"level":"B1","unlocked":["A1","B1"]}""", bodies.last())
        assertEquals(JsonArray(listOf(JsonPrimitive("A1"), JsonPrimitive("B1"))), a.profile!!.raw["unlocked"])
    }

    @Test fun schoolsDecideThePassMark() {
        answers["/rest/v1/profiles?select"] = { ok("""[{"user_id":"anna","role":"learner","unlocked":["A1"],"org_id":"o1"}]""") }
        answers["/rest/v1/rpc/my_org"] = { ok("""{"id":"o1","name":"Schule","kind":"school","owner":false,"pass_mark":60,"class":{"name":"K","level":"A1","pass_mark":85}}""") }
        assertEquals(85, signedIn().passMark)
    }
}
