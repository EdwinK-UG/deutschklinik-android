package com.deutschklinik.app

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.deutschklinik.app.ui.Lucide
import kotlin.concurrent.thread

class DkApplication : Application(), SingletonImageLoader.Factory {
    lateinit var graph: AppGraph
        private set

    /** Pictures use the app's own network client: its headers, its cache, no second connection pool. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { graph.http.client })) }.crossfade(180).build()

    override fun onCreate() {
        super.onCreate()
        thread(name = "icons") { Lucide.load(this) }
        graph = AppGraph(this)
        graph.start()
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            private var first = true
            override fun onStart(owner: LifecycleOwner) { if (first) first = false else graph.onForeground() }
            override fun onStop(owner: LifecycleOwner) = graph.onBackground()
        })
    }
}
