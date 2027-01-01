package io.github.prayasj.portkraken.core.library

import java.io.File

/** A program a game brings along, wherever in its folder it keeps it. */
internal object BroughtProgram {
    /** Installers lie near the top; a game's data further down can be a hundred thousand files. */
    private const val DEPTH = 3

    /** The first file in [dir] with one of [names], in any case of letters; the one nearest the top wins. */
    fun find(dir: File, vararg names: String): File? {
        var here = listOf(dir)
        repeat(DEPTH) {
            val inside = here.flatMap { it.listFiles()?.sortedBy(File::getName).orEmpty() }
            names.firstNotNullOfOrNull { name -> inside.firstOrNull { it.name.equals(name, ignoreCase = true) && it.isFile } }?.let { return it }
            here = inside.filter(File::isDirectory)
        }
        return null
    }
}
