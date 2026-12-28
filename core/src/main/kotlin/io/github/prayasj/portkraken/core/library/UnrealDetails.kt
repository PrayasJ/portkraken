package io.github.prayasj.portkraken.core.library

import java.io.File

/**
 * Turns down what costs a game made with Unreal Engine 4 or 5 the most and is missed the least, through the
 * settings file the engine reads for the player (`Engine.ini`). Textures stay as they are: they cost little.
 * What the player or the game wrote there is kept, and [apply] with [FULL] takes everything out again.
 */
object UnrealDetails {
    const val AUTO = -1
    const val FULL = 0
    const val LIGHTER = 1
    const val FASTEST = 2

    /** Slower than this and a game gets lighter by itself. */
    private const val SLOW = 45f
    private const val VERY_SLOW = 30f
    /** Fast enough that a nicer picture may cost something. */
    private const val ROOMY = 56f
    /** The battery's temperature: Android slows a device down not far above the first. */
    const val HOT = 45f
    private const val COOL = 41f

    private const val SECTION = "[SystemSettings]"

    /** Light that is worked out anew for each picture, fog with depth, blur. */
    private val lighter = mapOf(
        "r.DynamicGlobalIlluminationMethod" to "0",
        "r.ReflectionMethod" to "0",
        "r.Lumen.DiffuseIndirect.Allow" to "0",
        "r.Lumen.Reflections.Allow" to "0",
        "r.SSR.Quality" to "0",
        "r.Shadow.Virtual.Enable" to "0",
        "r.ShadowQuality" to "2",
        "r.Shadow.CSM.MaxCascades" to "2",
        "r.Shadow.MaxResolution" to "1024",
        "r.Shadow.MaxCSMResolution" to "1024",
        "r.DistanceFieldShadowing" to "0",
        "r.DistanceFieldAO" to "0",
        "r.AmbientOcclusionLevels" to "0",
        "r.VolumetricFog" to "0",
        "r.MotionBlurQuality" to "0",
        "r.DepthOfFieldQuality" to "0",
        "r.LensFlareQuality" to "0",
        "r.LightFunctionQuality" to "0",
        "r.MaxAnisotropy" to "16",
        "foliage.DensityScale" to "0.6",
        "grass.DensityScale" to "0.6",
    )

    /** Also shadows, small things, and how much detail far away things have. */
    private val fastest = lighter + mapOf(
        "r.ShadowQuality" to "0",
        "r.Shadow.CSM.MaxCascades" to "0",
        "r.Shadow.MaxResolution" to "512",
        "r.Shadow.MaxCSMResolution" to "512",
        "r.VolumetricCloud" to "0",
        "r.AntiAliasingMethod" to "1",
        "r.BloomQuality" to "1",
        "r.StaticMeshLODDistanceScale" to "2",
        "r.SkeletalMeshLODBias" to "1",
        "r.ViewDistanceScale" to "0.6",
        "foliage.DensityScale" to "0",
        "grass.DensityScale" to "0",
    )

    /**
     * What a game with version 5 needs to run here at all: how it picks what is in view by default has parts of one
     * job wait for each other on the graphics chip, and on phones' and tablets' chips they wait forever.
     */
    private val needed = mapOf("r.Nanite.PersistentThreadsCulling" to "0")

    /** Whether the game in [dir] brings its own part of DirectX 12, as those made with version 5 do. */
    fun bringsDirectX12(dir: File): Boolean = dir.walkTopDown().maxDepth(6).any { it.name.equals("D3D12Core.dll", ignoreCase = true) }

    fun values(level: Int): Map<String, String> = when (level) {
        LIGHTER -> lighter
        FASTEST -> fastest
        else -> emptyMap()
    }

    /** The name the game in [dir] goes by inside the engine, or null when it isn't made with Unreal Engine 4 or 5. */
    fun project(dir: File): String? = dir.listFiles().orEmpty().filter { it.isDirectory && it.name != "Engine" }.sortedBy { it.name }.firstOrNull { inner ->
        File(inner, "Content/Paks").isDirectory && File(inner, "Binaries").listFiles().orEmpty().any { it.name.startsWith("Win") }
    }?.name

    /**
     * The names the folder with the settings of the game in [dir] may have: the engine's, and those of its programs,
     * as some games call themselves something else there (It Takes Two is Nuts inside). Empty when it isn't Unreal's.
     */
    fun names(dir: File): List<String> {
        val project = project(dir) ?: return emptyList()
        val programs = File(dir, "$project/Binaries").listFiles().orEmpty().filter { it.name.startsWith("Win") }
            .flatMap { it.listFiles().orEmpty().toList() }.filter { it.isFile && it.name.endsWith(".exe", ignoreCase = true) }
            .map { it.name.dropLast(4).replace(Regex("-Win(64|32|GDK)-.*$"), "") }.filter { it.isNotEmpty() && "crash" !in it.lowercase() }.sorted()
        return (listOf(project) + programs).distinct().take(4)
    }

    /** [apply] for each of [names]: a folder the game doesn't look in does no harm. */
    fun apply(prefix: File, names: List<String>, level: Int, five: Boolean = false) = names.forEach { apply(prefix, it, level, five) }

    /**
     * How light the next start should be, after one at [level] that ran at [speed] pictures a second and had the
     * device at [heat] degrees. With speed to spare on a cool device the next nicer one is tried, unless it is
     * [known] to have been slow: the speeds of earlier starts by their level.
     */
    fun next(level: Int, speed: Float?, heat: Float? = null, known: Map<Int, Float> = emptyMap()): Int = when {
        speed == null -> level
        speed < VERY_SLOW -> FASTEST
        speed < SLOW || heat != null && heat >= HOT -> (level + 1).coerceAtMost(FASTEST)
        level > FULL && speed >= ROOMY && heat != null && heat < COOL && (known[level - 1] ?: ROOMY) >= SLOW -> level - 1
        else -> level
    }

    /** Speeds by level as they are kept: "0=38.5 1=52.0". */
    fun known(text: String?): Map<Int, Float> = text.orEmpty().split(' ').mapNotNull { one ->
        val level = one.substringBefore('=').toIntOrNull()?.takeIf { it in FULL..FASTEST } ?: return@mapNotNull null
        one.substringAfter('=', "").toFloatOrNull()?.let { level to it }
    }.toMap()

    fun written(known: Map<Int, Float>): String = known.entries.joinToString(" ") { "${it.key}=${it.value}" }

    /** Has [project] start with the details of [level], and with what version [five] needs. [prefix] is its Windows folder, where nothing may run now. */
    fun apply(prefix: File, project: String, level: Int, five: Boolean = false) {
        val wanted = values(level) + if (five) needed else emptyMap()
        val config = File(prefix, "drive_c/users/steamuser/AppData/Local/$project/Saved/Config")
        val there = NAMES.map { File(config, it) }.filter { it.isDirectory }
        // Before its first start: version 4 looks in the first, 5 in the second.
        val folders = there.ifEmpty { if (wanted.isEmpty()) emptyList() else NAMES.take(2).map { File(config, it) } }
        for (folder in folders) {
            val file = File(folder, "Engine.ini")
            val note = File(folder, "Engine.ini.portkraken")
            val ours = if (note.isFile) note.readLines().filter { '=' in it } else emptyList()
            if (ours.isEmpty() && wanted.isEmpty()) continue
            val bytes = if (file.isFile) file.readBytes() else ByteArray(0)
            // Unreal writes two bytes a letter when it needs to: rather not than wrong.
            if (bytes.size > 1 && (bytes[0] == 0xFF.toByte() || bytes[0] == 0xFE.toByte())) continue
            val (text, added) = change(String(bytes, Charsets.ISO_8859_1), ours, wanted)
            folder.mkdirs()
            // The note first: lines it names that aren't there do no harm.
            if (added.isNotEmpty()) note.writeText((ours + added).distinct().joinToString("\n"))
            val part = File(folder, "Engine.ini.part")
            part.writeText(text, Charsets.ISO_8859_1)
            if (!part.renameTo(file)) { part.delete(); continue }
            if (added.isEmpty()) note.delete() else note.writeText(added.joinToString("\n"))
        }
    }

    private val NAMES = listOf("WindowsNoEditor", "Windows", "WindowsClient", "WinGDK")

    /** [text] without the lines [ours] and with [wanted], and the lines that were added. A name that has a value of someone else's keeps it. */
    internal fun change(text: String, ours: List<String>, wanted: Map<String, String>): Pair<String, List<String>> {
        val end = if ("\r\n" in text) "\r\n" else "\n"
        val lines = text.lines().toMutableList()
        while (lines.isNotEmpty() && lines.last().isBlank()) lines.removeAt(lines.lastIndex)
        fun start() = lines.indexOfFirst { it.trim().equals(SECTION, ignoreCase = true) }
        fun stop(from: Int) = (from + 1 until lines.size).firstOrNull { lines[it].trimStart().startsWith("[") } ?: lines.size
        fun line(at: Int) = lines[at].substringBefore('=').trim() + "=" + lines[at].substringAfter('=', "").trim()

        var from = start()
        if (from >= 0) {
            val gone = ours.toSet()
            for (at in stop(from) - 1 downTo from + 1) if (line(at) in gone) lines.removeAt(at)
            if (wanted.isEmpty() && ours.isNotEmpty() && (from + 1 until stop(from)).all { lines[it].isBlank() }) {
                repeat(stop(from) - from) { lines.removeAt(from) }
                while (lines.isNotEmpty() && lines.last().isBlank()) lines.removeAt(lines.lastIndex)
            }
        }
        if (wanted.isEmpty()) return lines.joinToString(end, postfix = if (lines.isEmpty()) "" else end) to emptyList()
        from = start()
        if (from < 0) {
            if (lines.isNotEmpty()) lines += ""
            lines += SECTION
            from = lines.lastIndex
        }
        val have = (from + 1 until stop(from)).mapTo(HashSet()) { lines[it].substringBefore('=').trim().lowercase() }
        val added = wanted.filterKeys { it.lowercase() !in have }.map { "${it.key}=${it.value}" }
        lines.addAll(from + 1, added)
        return lines.joinToString(end, postfix = end) to added
    }
}
