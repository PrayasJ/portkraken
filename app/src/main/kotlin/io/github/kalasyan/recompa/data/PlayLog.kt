package io.github.kalasyan.recompa.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** When each port was last opened from here, for "Continue playing". It stays on the device. */
class PlayLog(context: Context) {
    private val prefs = context.getSharedPreferences("play_log", Context.MODE_PRIVATE)
    private val _last = MutableStateFlow(prefs.all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap())
    val last: StateFlow<Map<String, Long>> = _last.asStateFlow()

    fun opened(portId: String) = synchronized(this) {
        val now = System.currentTimeMillis()
        prefs.edit { putLong(portId, now) }
        _last.value = _last.value + (portId to now)
    }
}
