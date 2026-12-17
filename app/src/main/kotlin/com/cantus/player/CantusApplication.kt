package com.cantus.player

import android.app.Application
import com.cantus.player.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Starts once when the app process starts. Holds the one shared [Store]. */
class CantusApplication : Application(), coil.ImageLoaderFactory {
    /** Pictures are fetched with Cantus's name (Wikimedia refuses unnamed apps). */
    override fun newImageLoader(): coil.ImageLoader = coil.ImageLoader.Builder(this)
        .okHttpClient {
            okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", "Cantus/1.0.0 (Android music player)").build())
            }.build()
        }
        // A framed picture (moved / zoomed by you) is still just a file to load.
        .components { add(coil.map.Mapper<com.cantus.player.data.Framed, java.io.File> { data, _ -> data.file }) }
        // Keep downloaded search pictures in the disk cache even when a site says "don't cache", so going back to the
        // same results (or saving one you just viewed) doesn't download them again.
        .respectCacheHeaders(false)
        .build()


    override fun onCreate() {
        super.onCreate()
        app = this
        com.cantus.player.data.Perf.init(this)
        store = com.cantus.player.data.Perf.time("Store (cantus.json) load") { Store(this) }
        com.cantus.player.data.ArtResolver.init(filesDir)
    }

    companion object {
        lateinit var store: Store
            private set

        lateinit var app: Application
            private set

        /** For long jobs (song info lookups) that should keep going when you leave a screen. */
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }
}
