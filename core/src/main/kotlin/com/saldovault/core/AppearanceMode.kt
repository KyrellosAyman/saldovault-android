package com.saldovault.core

/** Persist the selected mode, never the phone's currently resolved light/dark value. */
enum class AppearanceMode {
    SYSTEM, LIGHT, DARK;
    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }
    companion object {
        fun fromStored(value: String?): AppearanceMode = entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SYSTEM
    }
}
