package com.example.fixstreet

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/**
 * ThemeManager
 *
 * Small helper to persist and apply the app's theme:
 * - Modes: "system" | "light" | "dark"
 * - Persists choice in SharedPreferences and applies AppCompat night mode.
 *
 * Usage:
 * - Call ThemeManager.applySaved(context) early (e.g., in Application.onCreate()).
 * - Call ThemeManager.saveAndApply(context, "light"|"dark"|"system") on user selection.
 */
object ThemeManager {
    private const val PREFS = "fixstreet_prefs"
    private const val KEY_THEME = "theme_mode" // values: "system" | "light" | "dark"

    /** Applies the last saved theme choice (defaults to "system" if none saved). */
    fun applySaved(ctx: Context) = apply(getSaved(ctx))

    /**
     * Saves the given theme mode and applies it immediately.
     * @param mode One of "system", "light", or "dark".
     */
    fun saveAndApply(ctx: Context, mode: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_THEME, mode).apply()
        apply(mode)
    }

    /** Returns the saved theme mode; falls back to "system". */
    fun getSaved(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_THEME, "system") ?: "system"

    /**
     * Maps the string mode to AppCompat's night mode and applies it process-wide.
     */
    private fun apply(mode: String) {
        val m = when (mode) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark"  -> AppCompatDelegate.MODE_NIGHT_YES
            else    -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(m)
    }
}
