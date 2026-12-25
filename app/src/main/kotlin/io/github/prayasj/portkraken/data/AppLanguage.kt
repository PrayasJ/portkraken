package io.github.prayasj.portkraken.data

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/** PortKraken is in English, whatever the language of the system: dates and sizes match its texts. */
object AppLanguage {
    const val CODE = "en"

    /** [base] in English, for `attachBaseContext` and for texts shown outside the activity. */
    fun wrap(base: Context): Context {
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(Locale.forLanguageTag(CODE)))
        return base.createConfigurationContext(config)
    }

    /** Forgets a language chosen in 1.0.0, which had five: Android would keep using it, also for the games' files. */
    fun forgetChoice(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val manager = context.getSystemService(LocaleManager::class.java) ?: return
        runCatching { if (!manager.applicationLocales.isEmpty) manager.applicationLocales = LocaleList.getEmptyLocaleList() }
    }
}
