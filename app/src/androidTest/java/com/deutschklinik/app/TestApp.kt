package com.deutschklinik.app

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.deutschklinik.app.state.AppConfig
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkTheme
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.LocalReducedMotion
import java.io.File

/** The app's stores in folders of their own: a test never sees or changes what the app on this device has saved, and reaches no server. */
fun testGraph(): AppGraph {
    val base = InstrumentationRegistry.getInstrumentation().targetContext
    val root = File(base.cacheDir, "ui-test").apply { deleteRecursively(); mkdirs() }
    AppConfig.testServer = "http://127.0.0.1:9"
    return AppGraph(object : ContextWrapper(base) {
        override fun getFilesDir() = File(root, "files").apply { mkdirs() }
        override fun getCacheDir() = File(root, "cache").apply { mkdirs() }
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("ui-test-$name", mode).also { it.edit().clear().commit() }
    })
}

@Composable
fun TestApp(g: AppGraph, dark: Boolean = false, font: Float = 1f, content: @Composable () -> Unit) {
    val d = androidx.compose.ui.platform.LocalDensity.current
    CompositionLocalProvider(LocalApp provides g.app, LocalReducedMotion provides true, LocalGraph provides g, androidx.compose.ui.platform.LocalDensity provides Density(d.density, font)) {
        DkTheme(dark) { Box(Modifier.background(Dk.c.bg).padding(12.dp)) { content() } }
    }
}

/** Pictures for looking at: `adb pull /sdcard/Android/data/com.deutschklinik.app/files/shots`. */
fun SemanticsNodeInteraction.save(name: String) {
    val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "shots").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use { captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
}
