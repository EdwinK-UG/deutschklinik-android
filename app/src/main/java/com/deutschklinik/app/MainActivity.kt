package com.deutschklinik.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.deutschklinik.app.state.ThemePref
import com.deutschklinik.app.ui.DkTheme
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalReducedMotion
import com.deutschklinik.app.ui.Shell

class MainActivity : ComponentActivity() {
    private val graph get() = (application as DkApplication).graph

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) graph.app.restore(savedInstanceState.getString("nav"))
        else handleLink(intent)
        setContent {
            val dark = when (graph.app.theme) { ThemePref.System -> isSystemInDarkTheme(); ThemePref.Light -> false; ThemePref.Dark -> true }
            LaunchedEffect(dark) {
                val bars = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0x55000000)
                enableEdgeToEdge(bars, bars)
            }
            val reduced = remember { Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
            CompositionLocalProvider(LocalApp provides graph.app, LocalReducedMotion provides reduced, LocalGraph provides graph) {
                val frame = graph.app.testFrame; val now = LocalDensity.current
                val density = if (frame == null) now else Density(resources.displayMetrics.widthPixels / frame.first, frame.second)
                CompositionLocalProvider(LocalDensity provides density) { DkTheme(dark) { key(frame) { Shell() } } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLink(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("nav", graph.app.save())
    }

    private fun handleLink(intent: Intent?) {
        val uri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        // The code of an e-mail link works once; a re-created activity must not use it again.
        intent.data = null
        Links.open(uri, graph)
    }
}
