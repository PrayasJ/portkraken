package io.github.prayasj.portkraken.core.library

/** A picture size a PC game can run at. */
data class PcResolution(val width: Int, val height: Int) {
    override fun toString() = "${width}x$height"

    /** Whether a picture of this size leaves bars on a screen of [other]'s shape. */
    fun leavesBarsOn(other: PcResolution): Boolean {
        val mine = width.toDouble() / height
        val its = other.width.toDouble() / other.height
        return maxOf(mine, its) / minOf(mine, its) > 1.03
    }

    companion object {
        /** A game this fast needs no smaller picture. */
        const val SMOOTH = 50f

        /** A smaller picture has to be this much faster to be worth it: otherwise the picture isn't what slows the game. */
        const val WORTH_IT = 1.15f

        /** Slower than this, the next size down won't do either: it goes straight to the one after. */
        const val HOPELESS = 20f

        fun parse(text: String?): PcResolution? = Regex("""(\d{3,4})x(\d{3,4})""").matchEntire(text.orEmpty())
            ?.let { PcResolution(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }

        /** The sizes for a screen, all in its shape: its own first, then the smaller ones. */
        fun sizes(screenWidth: Int, screenHeight: Int): List<PcResolution> {
            val long = maxOf(screenWidth, screenHeight)
            val short = minOf(screenWidth, screenHeight)
            if (short <= 0) return listOf(PcResolution(1280, 720))
            // Drivers want the width in steps of 8, and Wine's desktop stops at 4K.
            fun at(height: Int) = PcResolution((height.toLong() * long / short).toInt() / 8 * 8, height / 2 * 2)
            var top = minOf(short, 2160)
            while (at(top).width > 3840) top -= 2
            return (listOf(top) + listOf(1080, 720).filter { it < top * 0.87 }).map(::at)
        }

        /**
         * The size for a game's next start, from how fast it ran at each one: the biggest that is smooth, or
         * the next one down when that is still to be tried. A game that gains nothing keeps the bigger picture.
         */
        fun pick(sizes: List<PcResolution>, speeds: Map<PcResolution, Float>): PcResolution {
            sizes.forEachIndexed { i, size ->
                val speed = speeds[size] ?: return size
                val below = sizes.getOrNull(i + 1)
                val next = sizes.getOrNull(i + 2)?.takeIf { speed < HOPELESS && speeds[below] == null } ?: below
                if (speed >= SMOOTH || next == null) return size
                val then = speeds[next] ?: return next
                // Two starts seldom show the same scene. For a game that crawls, no gain is no reason to go back up.
                if (speed >= HOPELESS && then < speed * WORTH_IT) return size
                if (next != below) return next
            }
            return sizes.last()
        }

        /** [sizes] without those down to [hot], at which the device got too hot. The smallest always stays. */
        fun cooler(sizes: List<PcResolution>, hot: PcResolution?): List<PcResolution> {
            val at = sizes.indexOf(hot)
            return if (at < 0) sizes else sizes.drop(at + 1).ifEmpty { sizes.takeLast(1) }
        }

        /** The size a Unity game last ran at, from the registry Wine keeps in a text file. */
        fun ofUnity(registry: Sequence<String>): PcResolution? {
            var width = 0
            var height = 0
            for (line in registry) {
                val found = Unity.find(line) ?: continue
                val value = found.groupValues[2].toLong(16).toInt()
                if (found.groupValues[1] == "Width") width = value else height = value
            }
            return if (width > 0 && height > 0) PcResolution(width, height) else null
        }

        private val Unity = Regex("""^"Screenmanager Resolution (Width|Height)_h\d+"=dword:([0-9a-f]{8})""")

        /** What the engine noted down while the game ran: a line with the size and the speed for each. */
        fun speeds(text: String?): Map<PcResolution, Float> = text.orEmpty().lines().mapNotNull { line ->
            val size = parse(line.substringBefore(' ')) ?: return@mapNotNull null
            line.substringAfter(' ', "").toFloatOrNull()?.takeIf { it > 0 }?.let { size to it }
        }.toMap()
    }
}
