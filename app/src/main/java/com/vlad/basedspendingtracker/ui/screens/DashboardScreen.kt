package com.vlad.basedspendingtracker.ui.screens

import com.vlad.basedspendingtracker.data.household.MonthShares
import com.vlad.basedspendingtracker.data.household.GroupShareTracker
import com.vlad.basedspendingtracker.data.household.GroupShareCache
import com.vlad.basedspendingtracker.BudgetWidgetProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.data.entity.Category
import com.vlad.basedspendingtracker.data.entity.Expense
import com.vlad.basedspendingtracker.ui.IconHelper
import com.vlad.basedspendingtracker.ui.categoryDisplayName
import com.vlad.basedspendingtracker.ui.components.CategoryRow
import com.vlad.basedspendingtracker.ui.components.EmptyCategoryHint
import com.vlad.basedspendingtracker.ui.components.ExpenseRow
import com.vlad.basedspendingtracker.ui.components.ListDivider
import com.vlad.basedspendingtracker.ui.components.ListGroup
import com.vlad.basedspendingtracker.ui.components.SectionHeader
import com.vlad.basedspendingtracker.ui.components.SummaryCard
import com.vlad.basedspendingtracker.ui.components.originalAmountText
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.util.formatDateTime
import com.vlad.basedspendingtracker.util.isInMonth
import com.vlad.basedspendingtracker.util.monthYearText
import com.vlad.basedspendingtracker.util.monthsAgo
import com.vlad.basedspendingtracker.util.monthsToShow
import com.vlad.basedspendingtracker.viewmodel.MainViewModel

/** Notes longer than this are cut off in the row, so the full text appears when it's opened. */
private const val NOTES_PREVIEW_LENGTH = 40

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: MainViewModel,
    onAddExpenseClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onRecurringClick: () -> Unit,
    onCategoriesClick: () -> Unit,
    onExpenseEdit: (Expense) -> Unit,
    onExpenseDelete: (Expense) -> Unit,
    onStatisticsClick: (Int, Int) -> Unit,
    onHouseholdClick: () -> Unit = {},
    // Shows "Expense deleted · Undo" after a delete
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    val categories by viewModel.allCategories.collectAsState(initial = emptyList())
    val allExpenses by viewModel.allExpenses.collectAsState(initial = emptyList())

    // Page 0 is this month; swiping goes back one month per page
    val pageCount = monthsToShow(allExpenses.minOfOrNull { it.date })
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })
    LaunchedEffect(pageCount) { pagerState.scrollToPage(0) }

    val (shownYear, shownMonth) = monthsAgo(pagerState.currentPage)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            // The month being viewed, plus all screen-level actions. Keeping them here
            // (instead of inside the summary card) is the standard Material layout and
            // leaves the card free to show numbers only.
            TopAppBar(
                title = {
                    Text(
                        text = monthYearText(shownMonth, shownYear),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    // Groups first and labeled: it's a main feature, not just another icon
                    FilledTonalButton(
                        onClick = onHouseholdClick,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .height(36.dp)
                            .padding(end = 4.dp)
                    ) {
                        Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.groups_button), maxLines = 1)
                    }
                    IconButton(onClick = { onStatisticsClick(shownMonth, shownYear) }) {
                        Icon(Icons.Default.BarChart, contentDescription = stringResource(R.string.statistics_description))
                    }
                    IconButton(onClick = onSettingsClick) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings_description))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            // Expenses are only added to the current month
            if (pagerState.currentPage == 0) {
                FloatingActionButton(onClick = onAddExpenseClick) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_expense_title))
                }
            }
        }
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.padding(padding)
        ) { page ->
            val (year, month) = monthsAgo(page)
            MonthView(
                month = month,
                year = year,
                categories = categories,
                expenses = allExpenses,
                viewModel = viewModel,
                onCategoriesClick = onCategoriesClick,
                onRecurringClick = onRecurringClick,
                onExpenseEdit = onExpenseEdit,
                onExpenseDelete = onExpenseDelete
            )
        }
    }
}

@Composable
private fun MonthView(
    month: Int,
    year: Int,
    categories: List<Category>,
    expenses: List<Expense>,
    viewModel: MainViewModel,
    onCategoriesClick: () -> Unit,
    onRecurringClick: () -> Unit,
    onExpenseEdit: (Expense) -> Unit,
    onExpenseDelete: (Expense) -> Unit
) {
    // remember: otherwise a new database query starts on every recomposition
    val budgetFlow = remember(month, year) { viewModel.getBudget(month, year) }
    val budget by budgetFlow.collectAsState(initial = null)
    val currency = budget?.currencySymbol ?: "$"

    val monthExpenses = expenses.filter { isInMonth(it.date, month, year) }

    // Your share of groups and trips where you switched "Count my share in my
    // personal budget" on. Empty, and no Firestore reads, while none is on.
    val context = LocalContext.current
    val shareTracker = remember { GroupShareTracker() }
    val sharesFlow = remember(month, year, currency) { shareTracker.observeMonth(context, year, month, currency) }
    val shares by sharesFlow.collectAsState(initial = MonthShares())
    // The home screen widget can't listen to groups, so it reads this month's total from here
    LaunchedEffect(shares.total, month, year) {
        val (thisYear, thisMonth) = monthsAgo(0)
        if (year == thisYear && month == thisMonth &&
            GroupShareCache.put(context, year, month, shares.total)
        ) {
            BudgetWidgetProvider.updateAllWidgets(context)
        }
    }

    var expandedCategoryId by remember { mutableStateOf<Int?>(null) }
    var expandedExpenseId by remember { mutableStateOf<Int?>(null) }
    var sharesExpanded by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Dimens.ScreenHorizontal,
            end = Dimens.ScreenHorizontal,
            top = Dimens.TightGap,
            bottom = Dimens.FabClearance
        )
    ) {
        item {
            SummaryCard(
                monthlyLimit = budget?.monthlyLimit ?: 0.0,
                currencySymbol = currency,
                totalSpent = monthExpenses.sumOf { it.amount } + shares.total,
                onCategoriesClick = onCategoriesClick,
                onRecurringClick = onRecurringClick
            )
        }

        item { SectionHeader(stringResource(R.string.categories_header)) }

        // All categories in one rounded group, separated by thin dividers
        item {
            ListGroup {
                categories.forEachIndexed { index, category ->
                    if (index > 0) ListDivider()

                    val categoryExpenses = monthExpenses
                        .filter { it.categoryId == category.id }
                        .sortedByDescending { it.date }
                    val isExpanded = expandedCategoryId == category.id

                    CategoryRow(
                        icon = IconHelper.getIconByName(category.iconName),
                        name = categoryDisplayName(category.name, category.isCustom),
                        expenseCount = categoryExpenses.size,
                        total = categoryExpenses.sumOf { it.amount },
                        categoryBudget = category.monthlyBudget,
                        currencySymbol = currency,
                        expanded = isExpanded,
                        onClick = {
                            expandedCategoryId = if (isExpanded) null else category.id
                            expandedExpenseId = null
                        }
                    ) {
                        if (categoryExpenses.isEmpty()) {
                            EmptyCategoryHint()
                        } else {
                            categoryExpenses.forEach { expense ->
                                PersonalExpenseRow(
                                    expense = expense,
                                    currency = currency,
                                    expanded = expandedExpenseId == expense.id,
                                    onClick = {
                                        expandedExpenseId =
                                            if (expandedExpenseId == expense.id) null else expense.id
                                    },
                                    onEdit = { onExpenseEdit(expense) },
                                    onDelete = { onExpenseDelete(expense) }
                                )
                            }
                        }
                    }
                }

                // Your share of groups and trips, like one more category
                if (shares.lines.isNotEmpty()) {
                    ListDivider()
                    CategoryRow(
                        icon = Icons.Default.Groups,
                        name = stringResource(R.string.group_shares_category),
                        expenseCount = shares.lines.size,
                        total = shares.total,
                        categoryBudget = null,
                        currencySymbol = currency,
                        expanded = sharesExpanded,
                        onClick = {
                            sharesExpanded = !sharesExpanded
                            expandedCategoryId = null
                        }
                    ) {
                        if (shares.hasUnconverted) {
                            Text(
                                text = stringResource(R.string.group_shares_no_rate),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = Dimens.RowTextIndent, end = Dimens.RowHorizontal, bottom = Dimens.TightGap)
                            )
                        }
                        shares.lines.forEach { line ->
                            // Read-only here: edit it in the group, and this follows
                            ExpenseRow(
                                headline = line.notes.ifBlank { line.groupName },
                                supporting = listOfNotNull(
                                    line.groupName.takeIf { line.notes.isNotBlank() },
                                    stringResource(if (line.full) R.string.group_shares_you_paid else R.string.group_shares_your_share),
                                    formatDateTime(line.date)
                                ).joinToString(" · "),
                                notes = "",
                                amount = line.amount,
                                currencySymbol = line.currencySymbol,
                                expanded = false,
                                onClick = {},
                                onEdit = null,
                                onDelete = null
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The notes are the most useful line, so they lead when present, with the date
 * under them. Without notes, the date leads.
 */
@Composable
private fun PersonalExpenseRow(
    expense: Expense,
    currency: String,
    expanded: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    // Paid in another currency: show what was actually paid ("€20.00") before the date
    val date = listOfNotNull(
        originalAmountText(expense.originalAmount, expense.originalCurrency),
        formatDateTime(expense.date)
    ).joinToString(" · ")
    val hasNotes = expense.notes.isNotBlank()

    ExpenseRow(
        headline = if (hasNotes) expense.notes else date,
        supporting = if (hasNotes) date else null,
        // Only repeat the notes when opened if they didn't fit on one line
        notes = if (expense.notes.length > NOTES_PREVIEW_LENGTH) expense.notes else "",
        amount = expense.amount,
        currencySymbol = currency,
        expanded = expanded,
        onClick = onClick,
        onEdit = onEdit,
        onDelete = onDelete
    )
}
