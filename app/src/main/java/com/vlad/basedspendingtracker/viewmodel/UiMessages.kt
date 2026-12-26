package com.vlad.basedspendingtracker.viewmodel

import android.util.Log
import androidx.annotation.StringRes
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctionsException
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.data.OfflineException
import com.vlad.basedspendingtracker.data.auth.NoGoogleAccountException
import java.io.IOException

/** A message for the user as a string resource, so it's always in their language. */
data class UiMessage(@StringRes val id: Int, val args: List<Any> = emptyList())

private const val TAG = "GroupErrors"

/**
 * Turns a failed group action into something the user can read. The exception
 * itself only goes to the log: its text is English and technical
 * ("PERMISSION_DENIED: Missing or insufficient permissions.").
 *
 * The server's `reason` (functions/src/groups.ts) is checked first; then the
 * error code; then a friendly fallback.
 */
fun messageFor(e: Throwable): UiMessage {
    Log.w(TAG, "Group action failed", e)

    val details = (e as? FirebaseFunctionsException)?.details as? Map<*, *>
    val limit = (details?.get("limit") as? Number)?.toInt()
    when (details?.get("reason")) {
        "invite_not_found" -> return UiMessage(R.string.error_invite_not_found)
        "too_many_groups" -> if (limit != null) return UiMessage(R.string.error_too_many_groups, listOf(limit))
        "group_full" -> if (limit != null) return UiMessage(R.string.error_group_full, listOf(limit))
        "group_closed" -> return UiMessage(R.string.error_group_closed)
        "group_gone" -> return UiMessage(R.string.error_group_gone)
        "guest_gone" -> return UiMessage(R.string.error_guest_gone)
    }

    return when (e) {
        is NoGoogleAccountException -> UiMessage(R.string.error_no_google_account)
        is OfflineException, is FirebaseNetworkException, is IOException -> UiMessage(R.string.error_offline)
        is FirebaseFunctionsException -> when (e.code) {
            FirebaseFunctionsException.Code.UNAVAILABLE,
            FirebaseFunctionsException.Code.DEADLINE_EXCEEDED -> UiMessage(R.string.error_server_unreachable)
            FirebaseFunctionsException.Code.PERMISSION_DENIED,
            FirebaseFunctionsException.Code.UNAUTHENTICATED -> UiMessage(R.string.error_not_allowed)
            FirebaseFunctionsException.Code.NOT_FOUND -> UiMessage(R.string.error_group_gone)
            else -> UiMessage(R.string.error_generic)
        }
        is FirebaseFirestoreException -> when (e.code) {
            FirebaseFirestoreException.Code.UNAVAILABLE -> UiMessage(R.string.error_offline)
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> UiMessage(R.string.error_not_allowed)
            else -> UiMessage(R.string.error_generic)
        }
        else -> UiMessage(R.string.error_generic)
    }
}
