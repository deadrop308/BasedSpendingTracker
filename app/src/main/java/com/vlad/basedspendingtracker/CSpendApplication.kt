package com.vlad.basedspendingtracker

import android.app.Application

/**
 * Runs once when the app process starts, before any screen, widget or
 * service. Firebase itself is already initialized by then (Firebase does that
 * automatically); this only adds App Check.
 */
class CSpendApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Proves to Firebase that requests come from the real CSpend app, so
        // scripts using the project's (public) keys can be refused.
        // installAppCheck() is defined per build type: Play Integrity in
        // release (src/release), a debug token in debug builds (src/debug).
        installAppCheck()
    }
}
