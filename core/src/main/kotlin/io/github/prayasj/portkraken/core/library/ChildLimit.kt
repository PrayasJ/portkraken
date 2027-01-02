package io.github.prayasj.portkraken.core.library

/**
 * How a player lifts Android's limits on an app's child processes, by Android version. The app only
 * says how; it changes no setting. Android 12 is API 31, 12L is 32, 14 is 34.
 */
object ChildLimit {
    /** The global setting Android 12L and later read before applying the limits. */
    const val SETTING = "settings_enable_monitor_phantom_procs"

    private const val COMPUTER = "Connect the device to a computer that has Android's platform-tools (adb), and run:"
    private const val DEVELOPER = "In Android's Settings, open About phone or About tablet (on Samsung, then Software information) and tap Build number seven times. This shows Developer options."

    /** [steps] come first, then [command] for a computer if any, then [after]. */
    data class Way(val steps: List<String>, val command: String? = null, val after: List<String> = emptyList())

    /** Whether [value] of [SETTING] says the limits are already off. Android 12 doesn't read it. */
    fun lifted(sdk: Int, value: String?): Boolean = sdk >= 32 && value != null && value.isNotEmpty() && !value.equals("true", ignoreCase = true)

    /** Null when nothing lifts it: Android 12 has no switch for the limit on processor use ([cpu]). */
    fun way(sdk: Int, cpu: Boolean): Way? = when {
        sdk >= 34 -> Way(
            listOf(
                DEVELOPER,
                "Open Developer options and turn on \"Disable child process restrictions\".",
                "Leave Developer options on: turning them off brings the limit back.",
            ),
        )
        sdk >= 32 -> Way(
            listOf(DEVELOPER, "In Developer options, turn on USB debugging.", COMPUTER),
            "adb shell settings put global $SETTING false",
            listOf("To undo it: adb shell settings delete global $SETTING"),
        )
        sdk == 31 && !cpu -> Way(
            listOf(DEVELOPER, "In Developer options, turn on USB debugging.", COMPUTER),
            "adb shell \"/system/bin/device_config set_sync_disabled_for_tests persistent; " +
                "/system/bin/device_config put activity_manager max_phantom_processes 2147483647\"",
            listOf(
                "This also stops Google's servers from changing Android's feature settings on this device until you undo it.",
                "To undo it: adb shell \"/system/bin/device_config set_sync_disabled_for_tests none; " +
                    "/system/bin/device_config delete activity_manager max_phantom_processes\"",
            ),
        )
        else -> null
    }
}
