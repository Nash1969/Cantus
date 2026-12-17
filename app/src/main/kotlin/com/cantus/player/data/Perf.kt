package com.cantus.player.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log

/**
 * Timing notes for the developer (logcat tag "CantusPerf"), written only in debug builds.
 * Read them with: adb logcat -s CantusPerf
 */
object Perf {
    @Volatile var on = false
    fun init(context: Context) { on = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }
    fun log(what: String) { if (on) Log.d("CantusPerf", what) }
    inline fun <T> time(what: String, block: () -> T): T {
        if (!on) return block()
        val t = System.nanoTime()
        return block().also { log("$what: ${(System.nanoTime() - t) / 1_000_000} ms") }
    }
    /** Milliseconds since Android started this app's process. */
    fun sinceStart(): Long = android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()
}
