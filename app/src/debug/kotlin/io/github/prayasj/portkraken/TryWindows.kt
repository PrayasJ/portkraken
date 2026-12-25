package io.github.prayasj.portkraken

import android.app.Activity
import android.os.Bundle
import android.util.Log
import com.winlator.WindowsEngine
import java.io.File
import kotlin.concurrent.thread

/** adb shell am start -n <app>/io.github.prayasj.portkraken.TryWindows --es exe /path/game.exe */
class TryWindows : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val exe = File(intent.getStringExtra("exe") ?: return finish())
        thread {
            try {
                if (!WindowsEngine.isInstalled(this)) Log.i("TryWindows", "install: ${WindowsEngine.install(this)}")
                WindowsEngine.launchIntent(this, "", exe.parentFile!!, exe)?.let(::startActivity) ?: Log.e("TryWindows", "no container")
            } catch (e: Exception) { Log.e("TryWindows", "failed", e) }
            finish()
        }
    }
}
