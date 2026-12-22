package com.vlad.basedspendingtracker

import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/**
 * Debug builds (Android Studio, emulator): Play Integrity can't vouch for
 * these, so a debug token is used instead. On first run, Logcat prints a line
 * like "Enter this debug secret into the allow list in the Firebase Console":
 * register that token under App Check → Apps → Manage debug tokens.
 * This file is never part of a release build.
 */
internal fun installAppCheck() {
    FirebaseAppCheck.getInstance()
        .installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
}
