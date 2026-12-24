package com.deutschklinik.app

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.deutschklinik.app.ui.Lucide
import kotlin.concurrent.thread

class DkApplication : Application() {
    lateinit var graph: AppGraph
        private set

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
