package com.example.gemini.data

/**
 * Whether any part of the app is on screen.
 *
 * A finished agent turn matters when the user is elsewhere; while the app is visible the chat
 * already shows it, and a notification would be noise. MainActivity is the only activity, so it
 * owns the flag.
 */
object AppVisibility {
    @Volatile
    var inForeground: Boolean = false
        private set

    fun onResume() {
        inForeground = true
    }

    fun onPause() {
        inForeground = false
    }
}
