package io.github.prayasj.portkraken.core.wand

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import java.math.BigDecimal

/** One thing a trainer changes in a game. [target] is the trainer's name for it. */
data class WandCheat(
    val id: String,
    val target: String,
    val name: String,
    val group: String,
    val control: Control,
    val description: String = "",
    val help: String = "",
) {
    sealed interface Control {
        data object Switch : Control
        /** Sends [value] when pressed. */
        data class Press(val value: Double) : Control
        /** With [adds] the number is added to what there is, and with [confirm] it counts once a button is pressed. */
        data class Number(val min: Double?, val max: Double?, val step: Double, val start: Double, val slider: Boolean, val confirm: Boolean, val adds: Boolean) : Control {
            fun fit(value: Double) = value.coerceAtLeast(min ?: value).let { it.coerceAtMost(maxOf(max ?: it, min ?: it)) }
        }
        /** One of several, each a label and the value it sends. */
        data class Choice(val options: List<Pair<String, Double>>, val start: Double?, val confirm: Boolean, val adds: Boolean) : Control
        /** Only says something about the game. */
        data object Shown : Control
        /** [broken]: Wand says that it doesn't work now; otherwise it is of a kind that PortKraken doesn't know. */
        data class None(val broken: Boolean) : Control
    }

    val usable: Boolean get() = target.isNotEmpty() && control !is Control.None && control != Control.Shown
}

/** A trainer as Wand describes it to a signed-in player: its cheats, and the file that does the work. */
data class WandTrainer(
    val cheats: List<WandCheat>,
    val notes: String,
    /** The names the trainer is started with: the cheats' targets and the events it tells of. */
    val variables: List<String>,
    /** Null when it is a trainer of a kind that can't be run here. */
    val file: File?,
    /** How it wants to be put into the game (Wand's own bits). */
    val how: Long,
    /** The name of the game's program, when it isn't the one the catalogue tells. */
    val program: String,
) {
    /** Whether it can be run here: some want to hide in the game or run beside it, which PortKraken doesn't do. */
    val runs: Boolean get() = file != null && how and (4L or 8L or 16L) == 0L

    data class File(val url: String, val sha256: String)

    /** The cheats by group, both in Wand's order. */
    val groups: Map<String, List<WandCheat>> get() = cheats.groupBy { it.group }

    companion object {
        private const val EVENT = 22
        private val INFORMATION = setOf("This mod is for information only. Changing it has no effect.", "Selecting an option does nothing.")
        private val json = Json { ignoreUnknownKeys = true }

        fun path(game: WandGame, build: Long) = "/v3/games/${game.id}/trainer?gameVersions=${if (build > 0) build else 0}&locale=en-US&supportedLoaders=artifacts&v=3"

        /** Null when [body] is no trainer. A cheat of another shape is left out. */
        fun parse(body: String): WandTrainer? {
            val trainer = runCatching { json.parseToJsonElement(body).jsonObject["trainer"] as? JsonObject }.getOrNull() ?: return null
            val plan = trainer["blueprint"] as? JsonObject ?: return null
            val broken = trainer.list("brokenCheatUuids").mapNotNull { it.text() }.toSet()
            val cheats = plan.list("cheats").mapNotNull { cheat(it as? JsonObject ?: return@mapNotNull null, broken) }.distinctBy { it.id }
            val events = trainer.list("gameEvents").mapNotNull { ((it as? JsonObject)?.get("key")).text()?.let { key -> "wm_event_${key.take(EVENT)}" } }
            val args = trainer["loaderArgs"] as? JsonObject
            val url = args?.get("binaryUrl").text().orEmpty()
            val hash = args?.get("binaryHash").text().orEmpty().lowercase()
            val good = trainer["loader"].text() == "trainerlib" && url.startsWith("https://") && hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' }
            val how = ((plan["config"] as? JsonObject)?.get("activate") as? JsonObject)?.get("flags").number()?.toLong() ?: 0
            return WandTrainer(cheats, plan["notes"].text().orEmpty().trim(), (cheats.map { it.target }.filter { it.isNotEmpty() } + events).distinct(), if (good) File(url, hash) else null, how, ((plan["config"] as? JsonObject)?.get("target") as? JsonObject)?.get("image").text().orEmpty())
        }

        private fun cheat(raw: JsonObject, broken: Set<String>): WandCheat? {
            val id = raw["uuid"].text()?.ifEmpty { null } ?: return null
            val name = raw["name"].text()?.ifBlank { null } ?: return null
            val help = raw["instructions"].text().orEmpty().trim()
            val control = when {
                id in broken -> WandCheat.Control.None(broken = true)
                help in INFORMATION -> WandCheat.Control.Shown
                else -> control(raw["type"].text().orEmpty(), raw["args"] as? JsonObject ?: JsonObject(emptyMap())) ?: WandCheat.Control.None(broken = false)
            }
            return WandCheat(id, raw["target"].text().orEmpty(), name.trim(), raw["category"].text().orEmpty(), control, raw["description"].text().orEmpty().trim(), help)
        }

        private fun control(type: String, args: JsonObject): WandCheat.Control? {
            val button = args["button"]
            val adds = type == "incremental" || button.text().equals("add", ignoreCase = true)
            val confirm = adds || button is JsonPrimitive && button.contentOrNull.let { it != null && it != "false" }
            val default = args["default"].number()
            return when (type) {
                "toggle" -> WandCheat.Control.Switch
                "button" -> WandCheat.Control.Press(args["value"].number() ?: 1.0)
                "number", "slider" -> {
                    val min = args["min"].number()
                    val max = args["max"].number()
                    val slider = type == "slider" && min != null && max != null && max > min
                    // Without a lower end it doesn't start below nothing.
                    WandCheat.Control.Number(min, max, args["step"].number()?.takeIf { it > 0 } ?: 1.0, 0.0, slider, confirm, adds)
                        .let { it.copy(start = it.fit((default ?: 0.0).coerceAtLeast(min ?: 0.0))) }
                }
                // What is sent is the place in the list.
                "selection" -> args.list("options").mapIndexed { n, one -> label(one) to n.toDouble() }.takeIf { it.isNotEmpty() }?.let { WandCheat.Control.Choice(it, null, confirm, adds) }
                "scalar", "incremental" -> {
                    val values = args.list("options").map { it.number() ?: return null }.ifEmpty { return null }
                    val after = args["postfix"].text().orEmpty()
                    WandCheat.Control.Choice(values.map { (if (type == "incremental" && it > 0) "+" else "") + plain(it) + after to it }, if (adds) null else default ?: 1.0, confirm = type == "incremental", adds = adds)
                }
                else -> null
            }
        }

        private fun label(one: JsonElement): String = ((one as? JsonObject)?.let { it["label"].text() ?: it["value"].text() } ?: one.text()).orEmpty()

        /** 1 rather than 1.0. */
        fun plain(value: Double): String = BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
    }
}

internal fun JsonObject.list(name: String): List<JsonElement> = (this[name] as? JsonArray).orEmpty()
internal fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull
internal fun JsonElement?.number(): Double? = (this as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }?.takeIf { it.isFinite() }
