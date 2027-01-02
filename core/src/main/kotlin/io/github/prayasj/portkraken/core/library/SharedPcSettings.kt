package io.github.prayasj.portkraken.core.library

import kotlin.math.abs
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * The picture settings a player found to work for a game, for others with the same kind of device. Only choices the app
 * offers itself: no start options, libraries or programs, which could do harm. Nothing says who sent it.
 */
@Serializable
data class SharedPcSetting(
    /** "steam:220" and the like. */
    val id: String,
    val game: String = "",
    /** The graphics chip's number: 735 for an Adreno 735. */
    val gpu: Int,
    /** Of the picture, in rows; 0 for whatever fits. */
    val height: Int = 0,
    val limit: Int = 0,
    val details: Int = UnrealDetails.AUTO,
    val sharp: Boolean = true,
    val generate: Boolean = false,
    /** How fast it ran. */
    val fps: Int = 0,
) {
    val fits: Boolean get() = ID.matches(id) && game.length <= 120 && gpu in 100..9999 && (height == 0 || height in 360..4320) &&
        (limit == 0 || limit == PcChoices.STEADY || limit in PcChoices.LIMITS) && details in UnrealDetails.AUTO..UnrealDetails.FASTEST && fps in 0..240

    /** [mine] with these; the picture's size is the one of [sizes] that is closest. */
    fun over(mine: PcChoices, sizes: List<PcResolution>): PcChoices = mine.copy(
        size = if (height == 0) "" else sizes.minByOrNull { abs(it.height - height) }?.toString().orEmpty(),
        // 0 is what was shared before there was a usual limit, so it says nothing.
        limit = if (limit == 0) PcChoices.USUAL_LIMIT else limit, details = details, sharp = sharp, generate = generate,
    )

    companion object { private val ID = Regex("(steam|gog|epic):[0-9A-Za-z_-]{1,64}|amazon:[0-9A-Za-z_.-]{1,80}") }
}

object SharedPcSettings {
    private val json = Json { ignoreUnknownKeys = true }
    private val list = ListSerializer(SharedPcSetting.serializer())

    /** What was sent for the players' list; entries that aren't right are left out. */
    fun read(text: String): List<SharedPcSetting>? = try { json.decodeFromString(list, text).filter { it.fits } } catch (_: SerializationException) { null } catch (_: IllegalArgumentException) { null }

    /** For the page where the player sends it. */
    fun write(one: SharedPcSetting): String = json.encodeToString(SharedPcSetting.serializer(), one)

    /** The best for a game on this chip: the same one's, or a slower one's of its kind, whose settings this one can only run better. */
    fun best(all: List<SharedPcSetting>, ids: Collection<String>, gpu: Int): SharedPcSetting? =
        all.filter { it.id in ids && it.gpu / 100 == gpu / 100 && it.gpu <= gpu }.maxWithOrNull(compareBy({ it.gpu }, { it.fps }))

    /** Whether the player left the picture alone, so that others' settings are used. */
    fun untouched(choices: PcChoices): Boolean = PcChoices().let { it.size == choices.size && it.limit == choices.limit && it.details == choices.details && it.sharp == choices.sharp && it.generate == choices.generate }

    fun of(id: String, game: String, gpu: Int, choices: PcChoices, last: PcRun): SharedPcSetting = SharedPcSetting(
        id, game.take(120), gpu, last.size.substringAfter('x', "").toIntOrNull() ?: 0, choices.limit, choices.details, choices.sharp, choices.generate, last.fps,
    )

    /** What [of] takes of the last time it was played. */
    data class PcRun(val size: String, val fps: Int)

    fun chip(renderer: String?): Int? = renderer?.takeIf { "adreno" in it.lowercase() }?.let { Regex("(\\d{3,4})").find(it) }?.value?.toInt()
}
