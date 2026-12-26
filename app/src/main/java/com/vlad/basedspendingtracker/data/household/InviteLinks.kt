package com.vlad.basedspendingtracker.data.household

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

/**
 * Invite links: https://basedspendingtracker.web.app/join/ABC123
 *
 * The page is served by Firebase Hosting (see /hosting in the project). On a
 * phone with CSpend installed, Android opens the app directly (App Links);
 * otherwise the page shows the code, an "Open in CSpend" button and a Play
 * Store link. The button uses the cspend://join/ABC123 scheme, which also
 * works when App Link verification hasn't happened yet.
 */
object InviteLinks {
    // Firebase Hosting's default site for the project ID
    const val HOST = "basedspendingtracker.web.app"
    private const val SCHEME = "cspend"

    // 8 characters for groups created from 2026-12-26 on, 6 for older ones
    private val CODE = Regex("^([A-Za-z0-9]{6}|[A-Za-z0-9]{8})$")

    fun linkFor(inviteCode: String): String = "https://$HOST/join/$inviteCode"

    /** The invite code in an opened link, or null if it isn't an invite link. */
    fun parse(uri: Uri?): String? {
        if (uri == null) return null
        val code = when {
            // https://host/join/CODE
            (uri.scheme == "https" || uri.scheme == "http") && uri.host == HOST ->
                uri.pathSegments.takeIf { it.size >= 2 && it[0] == "join" }?.get(1)
            // cspend://join/CODE
            uri.scheme == SCHEME && uri.host == "join" -> uri.pathSegments.firstOrNull()
            else -> null
        } ?: return null
        return code.takeIf { CODE.matches(it) }?.uppercase(Locale.US)
    }

    /**
     * A code from a link the user just opened, waiting for the group screen to
     * offer joining. Cleared once they join or dismiss it.
     */
    val pending = MutableStateFlow<String?>(null)
}
