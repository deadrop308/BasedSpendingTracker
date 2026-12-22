package com.vlad.basedspendingtracker.ui.theme

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The main dashboard's spacing and type sizes, as named constants.
 *
 * Every group screen uses these instead of raw numbers, so they all match the
 * dashboard exactly. To change the app's density later, change it here once.
 */
object Dimens {
    // Layout
    val ScreenHorizontal = 16.dp   // side padding of every screen
    val ScreenTop = 16.dp          // gap above the first element
    val SummaryCardPadding = 16.dp // inside the big summary card
    val ListCardPadding = 12.dp    // inside category / expense / member rows
    val ItemSpacing = 8.dp         // between cards in a list
    val HeaderSpacing = 12.dp      // below a section header
    val SectionSpacing = 24.dp     // between sections
    val FabClearance = 80.dp       // bottom space so the FAB never covers content
    val ButtonHeight = 56.dp       // primary action buttons
    val IconSize = 32.dp           // category / member icons

    // Dashboard lists (personal and group): rows grouped in one rounded container
    val CardCorner = 16.dp         // corner radius of the summary card and list groups
    val TightGap = 8.dp            // small gaps inside cards and rows
    val ListSectionGap = 20.dp     // space above a section title
    val SectionTitleGap = 8.dp     // space between a section title and its list
    val RowHorizontal = 16.dp      // side padding inside a list row
    val RowVertical = 12.dp        // top/bottom padding inside a list row
    val RowIconBox = 40.dp         // tinted circle behind a row's icon or avatar
    val RowIconGap = 12.dp         // between that circle and the text
    // Where row text starts, so dividers and nested rows line up with it
    val RowTextIndent = RowHorizontal + RowIconBox + RowIconGap

    // Type
    val TitleSize = 24.sp          // month header
    val SectionTitleSize = 20.sp   // "Categories", "Members"
    val BodyLargeSize = 16.sp      // row titles
    val CaptionSize = 12.sp        // secondary row text
}
