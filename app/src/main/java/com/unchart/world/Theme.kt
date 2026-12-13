package com.unchart.world

/**
 * Whether worlds show their day or their night. By default they follow the phone's dark mode; the app's settings can
 * keep them always light (even with the phone in dark mode) or always at night. The signature never decides it.
 */
enum class Theme(val label: String) {
    System("System"),
    Day("Day"),
    Night("Night");

    /** Night or day, given whether the phone is in dark mode right now. */
    fun night(systemDark: Boolean): Boolean = when (this) {
        System -> systemDark
        Day -> false
        Night -> true
    }
}
