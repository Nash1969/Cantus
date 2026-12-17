package com.cantus.player.sharing

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.cantus.player.CantusApplication
import com.cantus.player.MainActivity
import com.cantus.player.data.ImportEvent
import com.cantus.player.data.ShareImporter
import com.cantus.player.data.ShareLinks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Share → Cantus" from Pinterest, Chrome, Gallery, Files…
 *
 * It has no screen of its own. It copies the shared picture straight away (the other app's
 * permission to read it is temporary), keeps the links, saves it all in cantus.json, then opens
 * Cantus's Import picture screen. Opening Cantus this way reuses the running app (no second copy
 * of Cantus, music keeps playing).
 */
class ShareReceiverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Recreated (e.g. rotated) after we already handled it: nothing to do twice.
        if (savedInstanceState != null) { finish(); return }
        val received = intent
        val action = received?.action
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) { finish(); return }
        // Which app shared it (android-app://com.pinterest). Only used for the label and the report.
        // Many apps (Pinterest too) don't say who they are; then the link itself tells (see ShareImporter.intake).
        val source = referrer?.takeIf { it.scheme == "android-app" }?.host ?: callingPackage
            ?: (if (android.os.Build.VERSION.SDK_INT >= 34) launchedFromPackage else null) ?: ""
        lifecycleScope.launch {
            val share = withContext(Dispatchers.IO) { runCatching { ShareImporter(applicationContext).intake(received, source) }.getOrNull() }
            val store = CantusApplication.store
            if (share != null) {
                val pending = store.data.value.pendingImport?.takeIf { !it.expired() }
                store.update { d ->
                    d.copy(incoming = share, imports = (listOf(ImportEvent(share.at, ShareLinks.appName(source), share.action.substringAfterLast('.'), share.mime, share.payload,
                        pending?.id ?: "none", pending?.title ?: "", pending?.purpose ?: "", if (share.files.isNotEmpty()) "copied from the app" else "waiting", "received",
                        share.problems.joinToString("; "))) + d.imports).take(50))
                }
                withContext(Dispatchers.IO) { store.flush() }
            }
            startActivity(Intent(this@ShareReceiverActivity, MainActivity::class.java).setAction(MainActivity.ACTION_IMPORT)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            finish()
        }
    }
}
