package io.github.prayasj.portkraken.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** When each port was last opened from here, for "Continue playing". It stays on the device. */
class PlayLog(private val context: Context) {
    private val prefs = context.getSharedPreferences("play_log", Context.MODE_PRIVATE)
    private val _last = MutableStateFlow(prefs.all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap())
    val last: StateFlow<Map<String, Long>> = _last.asStateFlow()

    /** Times from a backup, where they are newer than what is here. */
    fun add(played: Map<String, Long>) = synchronized(this) {
        val now = System.currentTimeMillis()
        val newer = played.filter { (id, at) -> at in 1..now && at > (_last.value[id] ?: 0) }
        prefs.edit { newer.forEach { (id, at) -> putLong(id, at) } }
        _last.value = _last.value + newer
    }

    fun opened(portId: String) = synchronized(this) {
        val now = System.currentTimeMillis()
        prefs.edit { putLong(portId, now) }
        _last.value = _last.value + (portId to now)
        io.github.prayasj.portkraken.widget.RecentGamesWidget.refresh(context)
    }
}
