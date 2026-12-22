package com.vlad.basedspendingtracker

import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

/**
 * Release builds: Google Play Integrity vouches that this is CSpend, installed
 * from Play, on a genuine device. Tokens are fetched and refreshed in the
 * background, so nothing waits on this.
 */
internal fun installAppCheck() {
    FirebaseAppCheck.getInstance()
        .installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
}
