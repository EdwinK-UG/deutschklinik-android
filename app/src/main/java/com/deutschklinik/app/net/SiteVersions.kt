package com.deutschklinik.app.net

import android.content.SharedPreferences
import androidx.core.content.edit
import com.deutschklinik.app.state.AppConfig
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The website gives every data file and script a version (`core.bin?v=2a68…`) in its start page. The app reads
 * them there, so new words, chapters and films arrive without an app update.
 */
class SiteVersions(private val http: Http, private val prefs: SharedPreferences) {
    @Volatile private var known: Map<String, String> = prefs.getString("site_versions", null)?.let(::decode).orEmpty()
    private var checkedAt = 0L
    private val mutex = Mutex()

    fun version(path: String): String? = known[path]
    fun url(path: String): String = "${AppConfig.SITE}/$path" + (known[path]?.let { "?v=$it" } ?: "")

    /** Looks again unless that happened in the last [maxAgeMs]. False when the site can't be reached. */
    suspend fun refresh(maxAgeMs: Long = 10 * 60_000L): Boolean = mutex.withLock {
        val now = System.currentTimeMillis()
        if (known.isNotEmpty() && now - checkedAt in 0 until maxAgeMs) return true
        val page = attempt { http.getText("${AppConfig.SITE}/index.html", fresh = true) }.getOrElse { return false }
        val found = parse(page)
        if (found.isEmpty()) return false
        known = found
        checkedAt = now
        prefs.edit { putString("site_versions", found.entries.joinToString("\n") { "${it.key}\t${it.value}" }) }
        true
    }

    companion object {
        private val VERSIONED = Regex("""["'(]((?:[A-Za-z0-9_.-]+/)*[A-Za-z0-9_.{}-]+\.(?:js|json|bin|css))\?v=([0-9a-fA-F]{6,40})""")
        fun parse(html: String): Map<String, String> = VERSIONED.findAll(html).associate { it.groupValues[1] to it.groupValues[2] }
        private fun decode(s: String) = s.lines().mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
    }
}
