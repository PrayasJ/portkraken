package io.github.prayasj.portkraken

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/** A game's shortcut on the home screen: opens the port, or its page here when it is gone, or starts a PC game. It shows nothing. */
class PlayActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra(PC)?.let { key ->
            val page = Intent(Intent.ACTION_VIEW, Uri.parse("portkraken://pc/${Uri.encode(key)}"), this, MainActivity::class.java)
            runCatching { startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        val port = intent.getStringExtra(PORT)
        val game = intent.getStringExtra(PACKAGE)?.let { packageManager.getLaunchIntentForPackage(it) }
        if (port != null) {
            if (game != null) (application as PortKrakenApplication).playLog.opened(port)
            val page = Intent(Intent.ACTION_VIEW, Uri.parse("portkraken://port/${Uri.encode(port)}"), this, MainActivity::class.java)
            runCatching { startActivity((game ?: page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        finish()
    }

    companion object {
        private const val PORT = "port"
        private const val PC = "pc"
        private const val PACKAGE = "package"

        /** Starts the PC game with this [key] of [io.github.prayasj.portkraken.sources.PcGame]. */
        fun pcIntent(context: Context, key: String): Intent = Intent(Intent.ACTION_MAIN, null, context, PlayActivity::class.java).putExtra(PC, key)

        fun intent(context: Context, portId: String, packageName: String): Intent =
            Intent(Intent.ACTION_MAIN, null, context, PlayActivity::class.java).putExtra(PORT, portId).putExtra(PACKAGE, packageName)
    }
}
