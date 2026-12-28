package io.github.prayasj.portkraken.core.library

/** One run of a PC game, as the engine notes it. Zero, or -1 for the battery, is what wasn't known. */
data class PlayRun(
    val started: Long, val seconds: Long, val fps: Int, val slowFps: Int, val heat: Float,
    val batteryFirst: Int, val batteryLast: Int, val charged: Boolean, val watts: Float, val size: String,
) {
    /** Percent of the battery; null while charging, or when it isn't known. */
    val battery: Int? get() = if (charged || batteryFirst < 0 || batteryLast < 0) null else (batteryFirst - batteryLast).coerceAtLeast(0)
}

/** What the runs of a game say together. */
data class PlayReport(val runs: List<PlayRun>) {
    val seconds: Long get() = runs.sumOf { it.seconds }

    /** Hours that a full battery lasts, once enough was played without charging to say so. */
    val batteryHours: Float? get() {
        val told = runs.filter { it.battery != null }
        val used = told.sumOf { it.battery ?: 0 }
        return if (used < 3) null else 100f / used * told.sumOf { it.seconds } / 3600f
    }

    companion object {
        /** The newest first; lines that aren't right are left out. */
        fun read(text: String): PlayReport = PlayReport(text.lineSequence().mapNotNull(::run).sortedByDescending { it.started }.toList())

        private fun run(line: String): PlayRun? {
            val p = line.split('\t')
            if (p.size != 10) return null
            return PlayRun(p[0].toLongOrNull() ?: return null, p[1].toLongOrNull() ?: return null, p[2].toIntOrNull() ?: return null, p[3].toIntOrNull() ?: return null, p[4].toFloatOrNull() ?: return null,
                p[5].toIntOrNull() ?: return null, p[6].toIntOrNull() ?: return null, p[7] == "1", p[8].toFloatOrNull() ?: return null, p[9])
        }
    }
}
