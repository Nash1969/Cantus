package com.cantus.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cantus.player.ui.CantusApp
import com.cantus.player.ui.MainViewModel
import com.cantus.player.ui.theme.CantusTheme

/** The one screen of the app. Everything inside is drawn with Jetpack Compose. */
class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var firstFrame = false

    override fun onCreate(savedInstanceState: Bundle?) {
        com.cantus.player.data.Perf.log("activity onCreate at ${com.cantus.player.data.Perf.sinceStart()} ms")
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        com.cantus.player.data.Perf.time("view model") { vm }
        handleWidget(intent)
        // A share that arrived before Android closed the app (or this one): show Import picture again.
        vm.openIncoming()
        com.cantus.player.data.Perf.log("setContent at ${com.cantus.player.data.Perf.sinceStart()} ms")
        setContent {
            val data by vm.data.collectAsStateWithLifecycle()
            androidx.compose.runtime.SideEffect { if (!firstFrame) { firstFrame = true; com.cantus.player.data.Perf.log("first composition at ${com.cantus.player.data.Perf.sinceStart()} ms") } }
            CantusTheme(data.settings.themeMode, data.settings.dynamicColor, data.settings.accent) { CantusApp(vm) }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleWidget(intent)
    }

    /** A tap on a widget's cover or song name opens the full player; a share (via ShareReceiverActivity) opens Import picture. */
    private fun handleWidget(intent: android.content.Intent?) {
        if (intent?.action == ACTION_IMPORT) { vm.openIncoming(); intent.action = null } // handled once, not again after rotation
        if (intent?.getBooleanExtra(com.cantus.player.widget.Widgets.EXTRA_OPEN_PLAYER, false) == true) vm.openPlayer.value = true
    }

    companion object { const val ACTION_IMPORT = "com.cantus.player.IMPORT_PICTURE" }
}
