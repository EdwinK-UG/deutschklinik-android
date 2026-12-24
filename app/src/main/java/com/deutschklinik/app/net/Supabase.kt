package com.deutschklinik.app.net

import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.app.state.UiLang
import com.deutschklinik.core.account.ServerRefused
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.URLEncoder

/** The account server, called like the site's `api()`. Errors arrive as [ServerRefused]; status 0 means unreachable. */
class Supabase(private val http: Http, val base: String = AppConfig.SUPABASE, val worker: String = AppConfig.WORKER, private val key: String = AppConfig.SUPABASE_PUBLIC_KEY) {
    suspend fun call(path: String, method: String = "GET", body: JsonElement? = null, token: String? = null, headers: Map<String, String> = emptyMap()): JsonElement? =
        send(base + path, method, body, buildMap { put("apikey", key); put("Content-Type", "application/json"); token?.let { put("Authorization", "Bearer $it") }; putAll(headers) })

    suspend fun rpc(name: String, body: JsonObject = JsonObject(emptyMap()), token: String? = null): JsonElement? = call("/rest/v1/rpc/$name", "POST", body, token)

    /** The site's own Worker (e-mails, AI entries, live classes …). */
    suspend fun workerCall(path: String, method: String = "POST", body: JsonElement? = null, token: String?): JsonElement? =
        send(worker + path, method, body, buildMap { put("Content-Type", "application/json"); token?.let { put("Authorization", "Bearer $it") } })

    private suspend fun send(url: String, method: String, body: JsonElement?, headers: Map<String, String>): JsonElement? {
        val r = try { http.request(method, url, body, headers) } catch (e: IOException) { throw ServerRefused(0, null, "No connection") }
        val j = if (r.body.isEmpty()) null else attempt { AppJson.parseToJsonElement(r.text) }.getOrNull()
        if (!r.ok) {
            val o = j as? JsonObject
            throw ServerRefused(r.status, o?.text("error_code") ?: o?.text("code"), listOf("msg", "message", "error_description", "error").firstNotNullOfOrNull { o?.text(it) } ?: "HTTP ${r.status}")
        }
        return j
    }

    companion object {
        fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    }
}

/** A string, or a number as text; `null` for anything else. */
fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toDoubleOrNull()?.toLong() }
fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
fun JsonElement?.rows(): List<JsonObject> = (this as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
/** An RPC answers with an object or with an array of one. */
fun JsonElement?.one(): JsonObject? = this as? JsonObject ?: rows().firstOrNull()
fun json(vararg pairs: Pair<String, Any?>): JsonObject = JsonObject(pairs.associate { (k, v) -> k to toJson(v) })
fun toJson(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is JsonElement -> v
    is String -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is Iterable<*> -> JsonArray(v.map(::toJson))
    is Map<*, *> -> JsonObject(v.entries.associate { (k, x) -> k.toString() to toJson(x) })
    else -> error("Not JSON: ${v::class}")
}

/** `de()` (`index.html`): what went wrong, in the learner's words. Server texts without a translation stay as they are. */
fun Throwable.plain(l: UiLang): String {
    val e = this as? ServerRefused ?: return if (this is IOException) l.t("No connection. Please try again.", "Keine Verbindung. Bitte versuche es erneut.") else l.t("Something went wrong. Please try again.", "Etwas hat nicht geklappt. Bitte versuche es erneut.")
    val m = e.message.orEmpty(); val c = e.code.orEmpty()
    fun has(vararg s: String) = s.any { m.contains(it, true) || c.equals(it, true) }
    return when {
        e.status == 0 -> l.t("No connection. Please try again.", "Keine Verbindung. Bitte versuche es erneut.")
        has("invalid login", "invalid_credentials") -> l.t("Wrong e-mail or password.", "E-Mail oder Passwort ist falsch.")
        has("not confirmed", "email_not_confirmed") -> l.t("Please confirm your e-mail address first (link in your inbox).", "Bitte bestätige zuerst deine E-Mail-Adresse (Link im Postfach).")
        has("already registered", "already been registered", "user_already_exists", "email_exists") -> l.t("There is already an account for this e-mail. Please sign in.", "Für diese E-Mail gibt es schon ein Konto. Bitte melde dich an.")
        has("same_password", "different from the old") -> l.t("Please choose a password you haven't used before.", "Bitte wähle ein anderes Passwort als bisher.")
        has("weak_password", "at least 6", "password should") -> l.t("Please choose a longer password (at least 6 characters).", "Bitte wähle ein längeres Passwort (mindestens 6 Zeichen).")
        e.status == 429 || has("rate limit", "security purposes") -> l.t("Too many tries. Please wait a few minutes.", "Zu viele Versuche. Bitte warte ein paar Minuten.")
        has("invalid email", "email_address_invalid", "validate email") -> l.t("Please enter a valid e-mail address.", "Bitte gib eine gültige E-Mail-Adresse ein.")
        has("invalid code") -> l.t("This code is invalid or has expired.", "Dieser Code ist ungültig oder abgelaufen.")
        has("unlocked by your teacher") -> l.t("Your teacher unlocks your levels.", "Deine Niveaus schaltet deine Lehrkraft frei.")
        has("confirm your email") -> l.t("Please confirm your e-mail address first (link in your inbox).", "Bitte bestätige zuerst deine E-Mail-Adresse (Link im Postfach).")
        has("sending confirmation email", "sending recovery email") -> l.t("The e-mail could not be sent. Please try again later.", "Die E-Mail konnte nicht gesendet werden. Bitte versuche es später erneut.")
        Regex("PGRST20[0-9]|42P01|42883|42703").containsMatchIn(c) -> l.t("This is not set up yet.", "Diese Funktion ist noch nicht eingerichtet.")
        c == "session_ended" -> l.t("Please sign in again.", "Bitte melde dich erneut an.")
        e.status >= 500 || m.startsWith("HTTP ") -> l.t("The server isn't answering right now. Please try again later.", "Der Server antwortet gerade nicht. Bitte versuche es später erneut.")
        else -> m
    }
}
