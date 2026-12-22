package com.vlad.basedspendingtracker.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.vlad.basedspendingtracker.R

/*
 * The default categories (household and trip) are stored in the database under their English
 * names. Rather than translating the stored data (which would break for users
 * who switch language later), they're translated when displayed.
 * Custom categories always show exactly what the user typed.
 */

@StringRes
private fun defaultCategoryRes(storedName: String): Int? = when (storedName) {
    "House" -> R.string.cat_house
    "Healthcare" -> R.string.cat_healthcare
    "Groceries" -> R.string.cat_groceries
    "Hobbies" -> R.string.cat_hobbies
    "Bars & Restaurants" -> R.string.cat_bars_restaurants
    "Entertainment" -> R.string.cat_entertainment
    // Trip defaults
    "Food & Drinks" -> R.string.cat_food_drinks
    "Transport" -> R.string.cat_transport
    "Lodging" -> R.string.cat_lodging
    "Activities" -> R.string.cat_activities
    "Other" -> R.string.cat_other
    else -> null
}

/** Display name for a category. [isCustom] = created by the user. */
@Composable
fun categoryDisplayName(storedName: String, isCustom: Boolean): String {
    val res = if (isCustom) null else defaultCategoryRes(storedName)
    return if (res != null) stringResource(res) else storedName
}

/** Non-Compose version, for places like the CSV export. */
fun categoryDisplayName(context: Context, storedName: String, isCustom: Boolean): String {
    val res = if (isCustom) null else defaultCategoryRes(storedName)
    return if (res != null) context.getString(res) else storedName
}
