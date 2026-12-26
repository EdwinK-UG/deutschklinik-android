package com.deutschklinik.app

import android.content.Context
import android.content.SharedPreferences
import com.deutschklinik.app.data.AtomicStore
import com.deutschklinik.app.feature.account.AccountStore
import com.deutschklinik.app.feature.account.KeystoreVault
import com.deutschklinik.app.feature.account.Message
import com.deutschklinik.app.feature.dictionary.DictionaryStore
import com.deutschklinik.app.feature.dictionary.EnglishStore
import com.deutschklinik.app.feature.dictionary.PictureStore
import com.deutschklinik.app.feature.dictionary.Speaker
import com.deutschklinik.app.feature.film.FilmCatalogStore
import com.deutschklinik.app.feature.grammar.GrammarStore
import com.deutschklinik.app.feature.study.StudyActions
import com.deutschklinik.app.feature.vocabulary.VocabStore
import com.deutschklinik.app.net.Http
import com.deutschklinik.app.net.SiteVersions
import com.deutschklinik.app.net.Supabase
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.app.state.AppState
import com.deutschklinik.app.state.SiteSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/** Everything that lives as long as the app does. Stores hold Compose state and change it on the main thread. */
class AppGraph(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val prefs: SharedPreferences = context.getSharedPreferences("dk", Context.MODE_PRIVATE)
    init { if (BuildConfig.DEBUG && prefs.getBoolean("debug_server", false)) AppConfig.testServer = "http://127.0.0.1:9777" }
    val files = AtomicStore(File(context.filesDir, if (AppConfig.testServer == null) "dk" else "dk-test"))
    val http = Http(context.cacheDir)
    val app = AppState(prefs)
    val site = SiteSettingsStore(http, prefs)
    val versions = SiteVersions(http, prefs)
    val dictionary = DictionaryStore(File(context.filesDir, "dictionary"), http, versions, prefs, scope)
    val english = EnglishStore(File(context.filesDir, "english"), http, versions, prefs, scope)
    val pictures = PictureStore(http, File(context.cacheDir, "pictures"))
    val speaker = Speaker(context, http, scope)

    val account = AccountStore(Supabase(http), http, KeystoreVault(files), files, prefs, app, site, scope)

    val grammar = GrammarStore(http, versions, files, account, site, scope) { context.assets.open(it).bufferedReader().use { r -> r.readText() } }

    val study = StudyActions(this)
    val vocabulary = VocabStore(this)
    val films = FilmCatalogStore(this)

    /** Gives a fresh access token while someone is signed in, else null. */
    val session: (suspend () -> String)? get() = if (account.signedIn) ({ account.token() }) else null

    /** Everything the account has on the server and what still waits on this device. */
    suspend fun exportData(): String = account.export(grammar.practice())

    /** Codes for the speaking trainer. */
    suspend fun redeemSpeaking(code: String) { throw Message("This code can't be used in the app yet.", "Dieser Code kann in der App noch nicht eingelöst werden.") }

    fun start() {
        scope.launch { site.refresh() }
        account.start()
    }

    /** Back in front: the website reloads the owner's settings then too. */
    fun onForeground() {
        scope.launch { site.refresh() }
        account.onForeground(); grammar.onForeground()
    }

    fun onBackground() { speaker.stop(); account.onBackground(); grammar.onBackground() }
}
