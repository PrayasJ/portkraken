package io.github.prayasj.portkraken.data

/**
 * How the whole app looks: not only its colours, but how the library and a port's page are laid
 * out. Stored by [id], so renaming an entry would reset the user's choice.
 */
enum class AppStyle(val id: String) {
    /** PortKraken's own look: platforms on a side rail, a featured game, big plastic keys. Dark or light. */
    CONSOLE("console");

    companion object {
        fun fromId(id: String?): AppStyle = entries.firstOrNull { it.id == id } ?: CONSOLE
    }
}

/** The colours of the app. */
enum class ThemeChoice(val id: String) {
    /** Black and purple. */
    DARK("dark"),

    /** Light gray, like the plastic of an old console. */
    LIGHT("light"),

    /** Whichever the device uses. */
    SYSTEM("system");

    companion object {
        fun fromId(id: String?): ThemeChoice = entries.firstOrNull { it.id == id } ?: DARK
    }
}
