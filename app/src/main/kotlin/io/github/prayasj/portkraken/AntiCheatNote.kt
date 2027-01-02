package io.github.prayasj.portkraken

import android.content.Context
import io.github.prayasj.portkraken.core.library.PcAntiCheat
import java.io.File

/** What a failed session says first of a game with an anti-cheat, found by its `steam_appid.txt` or else by [title]. */
internal fun antiCheatNote(context: Context, title: String, exePath: String?): String? = runCatching {
    val list = context.assets.open("pc-anticheat.json").bufferedReader().use { PcAntiCheat.parse(it.readText()) }
    val steam = exePath?.let { File(File(it).parentFile, "steam_appid.txt") }
        ?.takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull() ?: 0
    val by = list.of(steam, title).ifEmpty { list.of(0, title) }
    if (by.isEmpty()) null else context.getString(R.string.session_anti_cheat, by.joinToString(", "))
}.getOrNull()
