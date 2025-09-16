package com.example.fixstreet

import android.app.Application

/**
 * Application class for the FixStreet app.
 *
 * Purpose:
 * - Runs once per process before any Activity/Service is created.
 * - Good place to initialize global singletons, theme managers, logging, etc.
 *
 * Note:
 * - Make sure this class is referenced in AndroidManifest.xml via android:name=".FixStreetApp".
 */
class FixStreetApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // Apply the last saved theme (e.g., Light/Dark/System) as early as possible
        // so activities start with correct UI mode and avoid visible theme flicker.
        // Requires a ThemeManager object with a static applySaved(context) method.
        ThemeManager.applySaved(this)
    }
}
