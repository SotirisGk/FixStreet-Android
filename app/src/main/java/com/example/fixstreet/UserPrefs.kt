// UserPrefs.kt
package com.example.fixstreet

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

// Backing DataStore instance scoped to Context (file name: "user_prefs")
private val Context.dataStore by preferencesDataStore(name = "user_prefs")

/**
 * UserPrefs
 *
 * A small wrapper around Jetpack DataStore (Preferences) for user-level settings.
 * Exposes reactive Flows for observing preference changes and suspend setters/getters.
 *
 * Keys:
 * - username: display name stored locally (can mirror Firebase profile).
 * - notifications_enabled: whether local notifications are enabled (app-level toggle).
 * - default_severity: default selected severity for new reports ("low" | "medium" | "high").
 * - theme_mode: theme preference ("system" | "light" | "dark").
 */
object UserPrefs {
    // Preference keys
    private val KEY_USERNAME = stringPreferencesKey("username")
    private val KEY_NOTIFS = booleanPreferencesKey("notifications_enabled")
    private val KEY_DEFAULT_SEVERITY = stringPreferencesKey("default_severity") // "low"|"medium"|"high"
    private val KEY_THEME = stringPreferencesKey("theme_mode") // "system"|"light"|"dark"

    // ----- Reactive flows (cold) -----

    /** Emits the current username, defaulting to empty string if not set. */
    fun usernameFlow(ctx: Context): Flow<String> =
        ctx.dataStore.data.map { it[KEY_USERNAME] ?: "" }

    /** Emits whether notifications are enabled (defaults to true). */
    fun notificationsEnabledFlow(ctx: Context): Flow<Boolean> =
        ctx.dataStore.data.map { it[KEY_NOTIFS] ?: true }

    /** Emits the default severity (defaults to "low"). */
    fun defaultSeverityFlow(ctx: Context): Flow<String> =
        ctx.dataStore.data.map { it[KEY_DEFAULT_SEVERITY] ?: "low" }

    /** Emits the current theme mode (defaults to "system"). */
    fun themeFlow(ctx: Context): Flow<String> =
        ctx.dataStore.data.map { it[KEY_THEME] ?: "system" }

    // ----- Setters (suspend) -----

    /** Persists the local username. */
    suspend fun setUsername(ctx: Context, value: String) { ctx.dataStore.edit { it[KEY_USERNAME] = value } }

    /** Persists whether app notifications are enabled. */
    suspend fun setNotificationsEnabled(ctx: Context, value: Boolean) { ctx.dataStore.edit { it[KEY_NOTIFS] = value } }

    /** Persists the user's default severity choice. */
    suspend fun setDefaultSeverity(ctx: Context, value: String) { ctx.dataStore.edit { it[KEY_DEFAULT_SEVERITY] = value } }

    /** Persists the theme mode ("system" | "light" | "dark"). */
    suspend fun setTheme(ctx: Context, value: String) { ctx.dataStore.edit { it[KEY_THEME] = value } }

    // ----- One-shot getters (suspend) -----

    /** Reads the default severity once (useful for initializing UI state). */
    suspend fun getDefaultSeverityOnce(ctx: Context): String = defaultSeverityFlow(ctx).first()

    /** Reads the theme mode once. */
    suspend fun getThemeOnce(ctx: Context): String = themeFlow(ctx).first()
}
