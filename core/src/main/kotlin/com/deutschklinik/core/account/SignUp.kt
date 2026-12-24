package com.deutschklinik.core.account

import com.deutschklinik.core.JsText
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** `signupEmailProblem` (`index.html`): a likely typo is a question, not an error. */
object EmailCheck {
    sealed interface Problem { data object Invalid : Problem; data class Typo(val suggestion: String) : Problem }

    private val ADDRESS = Regex("""^[^\s@<>]+@(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.)+[a-z]{2,63}$""", RegexOption.IGNORE_CASE)
    private val TYPOS = ("hmail.com:gmail.com gmai.com:gmail.com gmial.com:gmail.com gamil.com:gmail.com gmail.con:gmail.com gmail.co:gmail.com gmail.cm:gmail.com gnail.com:gmail.com " +
        "hotmial.com:hotmail.com hotmail.con:hotmail.com outlok.com:outlook.com outlook.con:outlook.com yaho.com:yahoo.com yahoo.con:yahoo.com icloud.con:icloud.com").split(' ').associate { it.substringBefore(':') to it.substringAfter(':') }

    fun problem(value: String): Problem? {
        val a = JsText.trim(value); val at = a.lastIndexOf('@')
        if (a.isEmpty() || a.length > 254 || at < 1 || at > 64) return Problem.Invalid
        val local = a.substring(0, at)
        if (!ADDRESS.matches(a) || ".." in local || local.startsWith('.') || local.endsWith('.')) return Problem.Invalid
        return TYPOS[a.substring(at + 1).lowercase()]?.let { Problem.Typo(a.substring(0, at + 1) + it) }
    }
}

/** What a teacher or school tells about itself (`detailFields`, `readDetails`, `konto.js`). */
data class TeachingInfo(
    val name: String = "", val orgType: String = "", val tagline: String = "", val about: String = "", val city: String = "", val country: String = "",
    val languages: String = "", val website: String = "", val theme: String = DEFAULT_THEME,
) {
    fun json(school: Boolean): JsonObject {
        val o = LinkedHashMap<String, JsonElement>()
        fun put(k: String, v: String, max: Int) { val t = JsText.trim(v).take(max); if (t.isNotEmpty()) o[k] = JsonPrimitive(t) }
        put("tagline", tagline, TAGLINE); put("about", about, ABOUT); put("city", city, PLACE); put("country", country, PLACE)
        site().takeIf { it.isNotEmpty() }?.let { o["website"] = JsonPrimitive(it) }
        if (school) {
            o["name"] = JsonPrimitive(JsText.trim(name).take(NAME)); o["org_type"] = JsonPrimitive(orgType)
            o["theme"] = JsonPrimitive(if (THEME.matches(theme)) theme.lowercase() else DEFAULT_THEME)
        } else put("languages", languages, TAGLINE)
        return JsonObject(o)
    }

    private fun site(): String { val s = JsText.trim(website).take(200); return if (s.isEmpty() || Regex("^https?://").containsMatchIn(s)) s else "https://$s" }
    val nameMissing: Boolean get() = JsText.trim(name).length < 2
    val websiteWrong: Boolean get() = site().let { it.isNotEmpty() && !Regex("""^https?://[^\s<>"]+$""").matches(it) }

    companion object {
        const val DEFAULT_THEME = "#1f6feb"
        const val NAME = 80; const val TAGLINE = 120; const val ABOUT = 2000; const val PLACE = 80
        private val THEME = Regex("^#[0-9a-fA-F]{6}$")
    }
}

object SignUpData {
    /** `signupData` (`konto.js:412-421`): the account's metadata. */
    fun of(role: String, lang: String, name: String, level: String?, helpLang: String?, info: JsonObject?, join: String?, invite: String?): JsonObject {
        val o = LinkedHashMap<String, JsonElement>()
        o["role"] = JsonPrimitive(role); o["lang"] = JsonPrimitive(lang)
        JsText.trim(name).take(60).takeIf { it.isNotEmpty() }?.let { o["name"] = JsonPrimitive(it) }
        if (role == "learner") {
            level?.let { o["level"] = JsonPrimitive(it) }
            helpLang?.takeIf { it in setOf("de", "en", "fr", "sw") }?.let { o["help_lang"] = JsonPrimitive(it) }
        } else o["info"] = info ?: JsonObject(emptyMap())
        val j = join?.trim().orEmpty(); val i = invite?.trim().orEmpty()
        if (j.isNotEmpty()) o["join"] = JsonPrimitive(j) else if (i.isNotEmpty()) o["invite"] = JsonPrimitive(i)
        return JsonObject(o)
    }
}
