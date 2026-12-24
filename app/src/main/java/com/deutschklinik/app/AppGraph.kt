package com.deutschklinik.app

import android.content.Context
import android.content.SharedPreferences
import com.deutschklinik.app.data.AtomicStore
import com.deutschklinik.app.feature.dictionary.DictionaryStore
import com.deutschklinik.app.feature.dictionary.EnglishStore
import com.deutschklinik.app.feature.dictionary.PictureStore
import com.deutschklinik.app.feature.dictionary.Speaker
import com.deutschklinik.app.net.Http
import com.deutschklinik.app.net.SiteVersions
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
    val files = AtomicStore(File(context.filesDir, "dk"))
    val http = Http(context.cacheDir)
    val app = AppState(prefs)
    val site = SiteSettingsStore(http, prefs)
    val versions = SiteVersions(http, prefs)
    val dictionary = DictionaryStore(File(context.filesDir, "dictionary"), http, versions, prefs, scope)
    val english = EnglishStore(File(context.filesDir, "english"), http, versions, prefs, scope)
    val pictures = PictureStore(http, File(context.cacheDir, "pictures"))
    val speaker = Speaker(context, http, scope)

    /** Gives a fresh access token while someone is signed in, else null. */
    val session: (suspend () -> String)? get() = null

    fun start() {
        scope.launch { site.refresh() }
    }

    /** Back in front: the website reloads the owner's settings then too. */
    fun onForeground() {
        scope.launch { site.refresh() }
    }

    fun onBackground() { speaker.stop() }
}
