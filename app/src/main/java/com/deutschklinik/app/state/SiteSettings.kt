package com.deutschklinik.app.state

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.deutschklinik.app.net.AppJson
import com.deutschklinik.app.net.Http
import com.deutschklinik.app.net.attempt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Parts the owner can open or close (`FEAT` / `FDEF`, `konto.js:164-165`). */
enum class Feature(val key: String, val en: String, val de: String, val default: FeatureMode) {
    Dict("dict", "Dictionary", "Wörterbuch", FeatureMode.Everyone),
    Games("games", "Games", "Spiele", FeatureMode.Everyone),
    Lists("lists", "Word lists", "Wortlisten", FeatureMode.Enrolled),
    Cards("cards", "Flashcards", "Lernkarten", FeatureMode.Enrolled),
    Vocab("vocab", "Vocabulary courses", "Wortschatz-Kurse", FeatureMode.Enrolled),
    Grammar("grammar", "Grammar courses", "Grammatik-Kurse", FeatureMode.Enrolled),
}

enum class FeatureMode(val key: String) { Everyone("everyone"), Account("account"), Enrolled("enrolled"), Off("off") }

/** The owner's row in `site_settings`; unknown values fall back like `mode(f)` on the site. */
data class SiteSettings(val features: JsonObject = JsonObject(emptyMap()), val welcome: JsonObject = JsonObject(emptyMap())) {
    fun mode(f: Feature): FeatureMode {
        val raw = (features[f.key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return FeatureMode.entries.firstOrNull { it.key == raw } ?: f.default
    }

    private fun welcomeText(key: String) = (welcome[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.ifEmpty { null }
    fun headline(l: UiLang) = welcomeText("headline") ?: l.t("Your German starts here.", "Hier beginnt dein Deutsch.")
    fun message(l: UiLang) = welcomeText("message")
        ?: l.t("Words, pictures and practice. A little more German, every day.", "Wörter, Bilder und Übungen. Jeden Tag ein bisschen mehr Deutsch.")

    val freeFeatures: List<Feature> get() = listOf(Feature.Dict, Feature.Games).filter { mode(it) == FeatureMode.Everyone }

    companion object {
        /** The answer is an array of rows; only a first row replaces what is known. */
        fun parse(json: String): SiteSettings? {
            val row = attempt { AppJson.parseToJsonElement(json) as? JsonArray }.getOrNull()?.firstOrNull() as? JsonObject ?: return null
            return SiteSettings(row["features"] as? JsonObject ?: JsonObject(emptyMap()), row["welcome"] as? JsonObject ?: JsonObject(emptyMap()))
        }
    }
}

/**
 * Loads the owner's settings and whether everything is open without an account (`openAccess` in the site's
 * `config.js`). Both come from the server at run time and are remembered for offline starts.
 */
class SiteSettingsStore(private val http: Http, private val prefs: SharedPreferences) {
    var settings by mutableStateOf(prefs.getString("site_settings", null)?.let(SiteSettings::parse) ?: SiteSettings()); private set
    var openAccess by mutableStateOf(prefs.getBoolean("open_access", false)); private set

    suspend fun refresh() {
        attempt {
            val r = http.get(
                "${AppConfig.SUPABASE}/rest/v1/site_settings?select=features,welcome&id=eq.1",
                mapOf("apikey" to AppConfig.SUPABASE_PUBLIC_KEY), fresh = true,
            ).text
            SiteSettings.parse(r)?.let { settings = it; prefs.edit { putString("site_settings", r) } }
        }
        attempt {
            parseOpenAccess(http.getText("${AppConfig.SITE}/config.js", fresh = true))?.let {
                openAccess = it; prefs.edit { putBoolean("open_access", it) }
            }
        }
    }

    companion object {
        private val OPEN = Regex("""(?m)^\s*openAccess\s*:\s*(true|false)\b""")
        fun parseOpenAccess(js: String): Boolean? = OPEN.find(js)?.groupValues?.get(1)?.toBooleanStrictOrNull()
    }
}
