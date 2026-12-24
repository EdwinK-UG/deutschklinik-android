package com.deutschklinik.app

import android.content.Context
import android.content.SharedPreferences
import com.deutschklinik.app.data.AtomicStore
import com.deutschklinik.app.net.Http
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

    fun start() {
        scope.launch { site.refresh() }
    }

    /** Back in front: the website reloads the owner's settings then too. */
    fun onForeground() {
        scope.launch { site.refresh() }
    }

    fun onBackground() {}
}
