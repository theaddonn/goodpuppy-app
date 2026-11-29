package dev.theaddonn.goodpuppy

import android.app.Application
import android.content.Context

class GpApp : Application() {
    lateinit var graph: Graph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = Graph(AndroidPlatform(this), BuildConfig.BASE_URL)
        graph.start()
    }
}

val Context.graph: Graph get() = (applicationContext as GpApp).graph
