package com.deutschklinik.app.state

import com.deutschklinik.app.BuildConfig

/**
 * Public endpoints, the same as in the website's `config.js`. The Supabase key is the public browser key;
 * accounts are protected on the server. No secrets here, ever.
 */
object AppConfig {
    const val SITE = "https://deutschklinik.com"
    const val MEDIA = "https://media.deutschklinik.com"
    /** Debug builds only: `tools/fake-server.cjs` on the developer's own computer. */
    var testServer: String? = null
        set(v) { if (BuildConfig.DEBUG) field = v }
    val SUPABASE: String get() = testServer ?: "https://vnnhyhicppkexdibuqyu.supabase.co"
    const val SUPABASE_PUBLIC_KEY = "sb_publishable_sNNNyEu6D9_Sjy0O0MaS5Q_VyReD7Tj"
    val WORKER: String get() = testServer?.let { "$it/worker" } ?: "https://woerterbuch-bilder.edwin1kitaka.workers.dev"
    const val SUPPORT_EMAIL = "support@deutschklinik.com"
    const val AUTH_CALLBACK = "deutschklinik://auth-callback"

    const val CLIENT_HEADER = "X-Deutschklinik-Client"
    val clientHeaderValue: String = clientHeader(BuildConfig.VERSION_NAME)

    /** The server accepts `^(ios|android)\/[0-9A-Za-z.\-]{1,20}$`; the app never sends an `Origin`. */
    fun clientHeader(version: String?): String {
        val clean = version.orEmpty().filter { it in '0'..'9' || it in 'A'..'Z' || it in 'a'..'z' || it == '.' || it == '-' }.take(20)
        return "android/" + clean.ifEmpty { "1.0" }
    }
}
