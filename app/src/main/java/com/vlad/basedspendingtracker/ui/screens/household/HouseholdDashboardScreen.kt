package com.vlad.basedspendingtracker.ui.screens.household

import androidx.compose.foundation.layout.Arrangement
import kotlinx.coroutines.launch
import com.vlad.basedspendingtracker.data.rates.CurrencyCodes
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.data.household.Household
import com.vlad.basedspendingtracker.data.household.HouseholdCategory
import com.vlad.basedspendingtracker.data.household.HouseholdExpense
import com.vlad.basedspendingtracker.data.household.Member
import com.vlad.basedspendingtracker.ui.IconHelper
import com.vlad.basedspendingtracker.ui.categoryDisplayName
import com.vlad.basedspendingtracker.ui.components.CategoryRow
import com.vlad.basedspendingtracker.ui.components.ClosedGroupBanner
import com.vlad.basedspendingtracker.ui.components.EmptyCategoryHint
import com.vlad.basedspendingtracker.ui.components.ExpenseRow
import com.vlad.basedspendingtracker.ui.components.InitialBadge
import com.vlad.basedspendingtracker.ui.components.ListDivider
import com.vlad.basedspendingtracker.ui.components.ListGroup
import com.vlad.basedspendingtracker.ui.components.SectionHeader
import com.vlad.basedspendingtracker.ui.components.SummaryCard
import com.vlad.basedspendingtracker.ui.components.TripSummaryCard
import com.vlad.basedspendingtracker.ui.components.moneyStatusColor
import com.vlad.basedspendingtracker.ui.formatMoney
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.util.formatDateTime
import com.vlad.basedspendingtracker.util.monthYearText
import com.vlad.basedspendingtracker.util.monthsAgo
import com.vlad.basedspendingtracker.util.monthsToShow
import com.vlad.basedspendingtracker.viewmodel.HouseholdViewModel
import com.vlad.basedspendingtracker.viewmodel.SETTLED_EPSILON
import kotlin.math.abs

/**
 * One group's main screen.
 *
 * Households page through months, like the personal dashboard. Trips show one
 * timeline for the whole trip. A closed group shows the same data, read-only.
 *
 * [onSettleUpClick] gets (month, year) for a household month, or (0, 0) for a
 * whole trip.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdDashboardScreen(
    viewModel: HouseholdViewModel,
    household: Household,
    onNavigateBack: () -> Unit,
    onAddExpenseClick: () -> Unit,
    onEditExpense: (HouseholdExpense) -> Unit,
    onSettingsClick: () -> Unit,
    onRecurringClick: () -> Unit,
    onCategoriesClick: () -> Unit,
    onStatisticsClick: (Int, Int) -> Unit,
    onSettleUpClick: (Int, Int) -> Unit
) {
    val categories by viewModel.categories.collectAsState()
    val oldestExpenseDate by viewModel.oldestExpenseDate.collectAsState()
    val members by viewModel.members.collectAsState()
    val groupCurrency by viewModel.groupCurrency.collectAsState()
    // Closed by its creator, or locked because the creator's Plus ended
    val readOnly = household.isReadOnly

    // Catch up recurring payments and this month's budget (households only)
    LaunchedEffect(household.id) { viewModel.refreshMaintenance() }

    // Same month paging as the personal dashboard: page 0 is this month.
    // A trip is a single page.
    val pageCount = if (household.isTrip) 1 else monthsToShow(oldestExpenseDate)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })
    LaunchedEffect(pageCount) { pagerState.scrollToPage(0) }

    val (shownYear, shownMonth) = monthsAgo(pagerState.currentPage)

    // Deleting is instant, with Undo in a snackbar instead of an "Are you sure?" dialog
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val deletedText = stringResource(R.string.expense_deleted)
    val undoText = stringResource(R.string.undo_button)
    val deleteWithUndo: (HouseholdExpense) -> Unit = { expense ->
        viewModel.deleteExpense(expense)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = deletedText,
                actionLabel = undoText,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.restoreExpense(expense)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back_button_description)
                        )
                    }
                },
                title = {
                    // Group name as a small label over the month (or "Trip")
                    Column {
                        Text(
                            text = household.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (household.isTrip) stringResource(R.string.group_type_trip)
                            else monthYearText(shownMonth, shownYear),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                },
                actions = {
                    if (!household.isTrip) {
                        IconButton(onClick = { onSettleUpClick(shownMonth, shownYear) }) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = stringResource(R.string.settle_up_title))
                        }
                        IconButton(onClick = { onStatisticsClick(shownMonth, shownYear) }) {
                            Icon(Icons.Default.BarChart, contentDescription = stringResource(R.string.statistics_description))
                        }
                    }
                    IconButton(onClick = onSettingsClick) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.group_settings_title))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            // Households only add to the current month; closed groups not at all
            if (!readOnly && (household.isTrip || pagerState.currentPage == 0)) {
                FloatingActionButton(onClick = onAddExpenseClick) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_expense_title))
                }
            }
        }
    ) { padding ->
        // Null hides Edit/Delete: a closed group is read-only
        val onDelete: ((HouseholdExpense) -> Unit)? = if (readOnly) null else deleteWithUndo
        val onEdit: ((HouseholdExpense) -> Unit)? = if (readOnly) null else onEditExpense

        if (household.isTrip) {
            val tripExpenses by viewModel.allExpenses().collectAsState()
            val total = tripExpenses.filter { !it.isTransfer }.sumOf { it.amount }
            val myShare = viewModel.computeBalances(members, tripExpenses)
                .firstOrNull { it.member.id == viewModel.currentUserId }?.fairShare ?: 0.0
            GroupExpensesList(
                modifier = Modifier.padding(padding),
                viewModel = viewModel,
                expenses = tripExpenses,
                categories = categories,
                members = members,
                currency = groupCurrency,
                readOnly = readOnly,
                onEditExpense = onEdit,
                onDeleteExpense = onDelete
            ) {
                TripSummaryCard(
                    totalSpent = total,
                    yourShare = myShare,
                    currencySymbol = groupCurrency,
                    onCategoriesClick = onCategoriesClick,
                    onSettleUpClick = { onSettleUpClick(0, 0) }
                )
            }
        } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.padding(padding)
            ) { page ->
                val (year, month) = monthsAgo(page)
                HouseholdMonthView(
                    viewModel = viewModel,
                    month = month,
                    year = year,
                    categories = categories,
                    members = members,
                    readOnly = readOnly,
                    onRecurringClick = onRecurringClick,
                    onCategoriesClick = onCategoriesClick,
                    onEditExpense = onEdit,
                    onDeleteExpense = onDelete,
                    showBalances = household.showBalances,
                    onCheckBalances = { onSettleUpClick(month, year) }
                )
            }
        }
    }
}

@Composable
private fun HouseholdMonthView(
    viewModel: HouseholdViewModel,
    month: Int,
    year: Int,
    categories: List<HouseholdCategory>,
    members: List<Member>,
    readOnly: Boolean,
    onRecurringClick: () -> Unit,
    onCategoriesClick: () -> Unit,
    onEditExpense: ((HouseholdExpense) -> Unit)?,
    onDeleteExpense: ((HouseholdExpense) -> Unit)?,
    showBalances: Boolean,
    onCheckBalances: () -> Unit
) {
    // remember: getBudget builds a new listener chain on every call
    val budgetFlow = remember(month, year) { viewModel.getBudget(month, year) }
    val budget by budgetFlow.collectAsState(initial = null)
    val currency = budget?.currencySymbol ?: "$"

    // Each page listens only to its own month. Pages are created as you swipe,
    // so months nobody looks at are never downloaded.
    val monthExpenses by viewModel.monthExpenses(month, year).collectAsState()

    GroupExpensesList(
        viewModel = viewModel,
        expenses = monthExpenses,
        categories = categories,
        members = members,
        currency = currency,
        readOnly = readOnly,
        onEditExpense = onEditExpense,
        onDeleteExpense = onDeleteExpense,
        showBalances = showBalances,
        onCheckBalances = onCheckBalances
    ) {
        SummaryCard(
            monthlyLimit = budget?.monthlyLimit ?: 0.0,
            currencySymbol = currency,
            totalSpent = monthExpenses.filter { !it.isTransfer }.sumOf { it.amount },
            onCategoriesClick = onCategoriesClick,
            onRecurringClick = onRecurringClick
        )
    }
}

/**
 * The body shared by a household month and a trip: [summary] card, members with
 * balances, then categories with their expenses, then settle-up payments.
 */
@Composable
private fun GroupExpensesList(
    viewModel: HouseholdViewModel,
    expenses: List<HouseholdExpense>,
    categories: List<HouseholdCategory>,
    members: List<Member>,
    currency: String,
    readOnly: Boolean,
    onEditExpense: ((HouseholdExpense) -> Unit)?,
    onDeleteExpense: ((HouseholdExpense) -> Unit)?,
    modifier: Modifier = Modifier,
    // Off: just who spent what, with a "Check balances" button instead
    showBalances: Boolean = true,
    onCheckBalances: (() -> Unit)? = null,
    summary: @Composable () -> Unit
) {
    val memberStats = viewModel.computeBalances(members, expenses)
    val currentUserId = viewModel.currentUserId
    val group by viewModel.household.collectAsState()
    val locked = group?.locked == true && group?.archived != true
    val isCreator = group?.createdBy == currentUserId
    val transfers = expenses.filter { it.isTransfer }.sortedByDescending { it.date }

    var expandedCategoryId by remember { mutableStateOf<String?>(null) }
    var expandedExpenseId by remember { mutableStateOf<String?>(null) }
    var showAddGuest by remember { mutableStateOf(false) }

    // Invite someone with the app, or add someone without it
    val addTo = group
    if (showAddGuest && addTo != null) {
        AddPersonDialog(
            household = addTo,
            onAddGuest = {
                viewModel.addGuest(it)
                showAddGuest = false
            },
            onDismiss = { showAddGuest = false }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Dimens.ScreenHorizontal,
            end = Dimens.ScreenHorizontal,
            top = Dimens.TightGap,
            bottom = Dimens.FabClearance
        )
    ) {
        if (readOnly) {
            item {
                ClosedGroupBanner(
                    locked = locked,
                    onUpgrade = if (locked && isCreator) viewModel::openPaywall else null
                )
                Spacer(modifier = Modifier.height(Dimens.ItemSpacing))
            }
        }

        item { summary() }

        // Who paid how much, and where each person stands. "Add person" adds
        // someone without the app, right where you'd notice they're missing.
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionHeader(stringResource(R.string.members_header), modifier = Modifier.weight(1f))
                if (!readOnly) {
                    TextButton(
                        onClick = { showAddGuest = true },
                        modifier = Modifier.padding(top = Dimens.ListSectionGap - Dimens.TightGap)
                    ) {
                        Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.add_person_short))
                    }
                }
            }
        }
        item {
            ListGroup {
                memberStats.forEachIndexed { index, stat ->
                    if (index > 0) ListDivider()
                    MemberRow(
                        stat = stat,
                        currency = currency,
                        currentUserId = currentUserId,
                        showBalance = showBalances && members.size > 1
                    )
                }
            }
            // Quiet mode: the balances are one tap away, not on screen all the time
            if (!showBalances && onCheckBalances != null && members.size > 1) {
                TextButton(onClick = onCheckBalances) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.check_balances_button))
                }
            }
        }

        item { SectionHeader(stringResource(R.string.categories_header)) }
        item {
            ListGroup {
                categories.forEachIndexed { index, category ->
                    if (index > 0) ListDivider()

                    val categoryExpenses = expenses
                        .filter { it.categoryId == category.id && !it.isTransfer }
                        .sortedByDescending { it.date }
                    val isExpanded = expandedCategoryId == category.id

                    CategoryRow(
                        icon = IconHelper.getIconByName(category.iconName),
                        name = categoryDisplayName(category.name, category.custom),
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
                                GroupExpenseRow(
                                    expense = expense,
                                    currency = currency,
                                    currentUserId = currentUserId,
                                    expanded = expandedExpenseId == expense.id,
                                    onClick = {
                                        expandedExpenseId =
                                            if (expandedExpenseId == expense.id) null else expense.id
                                    },
                                    onEdit = onEditExpense?.let { edit -> { edit(expense) } },
                                    onDelete = onDeleteExpense?.let { delete -> { delete(expense) } }
                                )
                            }
                        }
                    }
                }

                // Settle-up payments: one extra row at the end, only when there are any
                if (transfers.isNotEmpty()) {
                    if (categories.isNotEmpty()) ListDivider()
                    val isExpanded = expandedCategoryId == PAYMENTS_ROW_ID
                    CategoryRow(
                        icon = Icons.Default.SwapHoriz,
                        name = stringResource(R.string.settle_payments_header),
                        expenseCount = transfers.size,
                        total = transfers.sumOf { it.amount },
                        categoryBudget = null,
                        currencySymbol = currency,
                        expanded = isExpanded,
                        onClick = {
                            expandedCategoryId = if (isExpanded) null else PAYMENTS_ROW_ID
                            expandedExpenseId = null
                        }
                    ) {
                        transfers.forEach { transfer ->
                            TransferRow(
                                transfer = transfer,
                                currency = currency,
                                currentUserId = currentUserId,
                                expanded = expandedExpenseId == transfer.id,
                                onClick = {
                                    expandedExpenseId =
                                        if (expandedExpenseId == transfer.id) null else transfer.id
                                },
                                onDelete = onDeleteExpense?.let { delete -> { delete(transfer) } }
                            )
                        }
                    }
                }
            }
        }
    }
}

// Not a real category id (those are Firestore ids), so it can't collide
private const val PAYMENTS_ROW_ID = "__payments__"

/** One member: initial, name, their fair share, total paid and their balance. */
@Composable
internal fun MemberRow(
    stat: HouseholdViewModel.MemberStats,
    currency: String,
    currentUserId: String?,
    showBalance: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.RowHorizontal, vertical = Dimens.RowVertical),
        verticalAlignment = Alignment.CenterVertically
    ) {
        InitialBadge(stat.member.displayName)
        Spacer(modifier = Modifier.width(Dimens.RowIconGap))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = memberLabel(stat.member, currentUserId),
                fontSize = Dimens.BodyLargeSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (showBalance) {
                Text(
                    text = stringResource(R.string.member_share, formatMoney(currency, stat.fairShare)),
                    fontSize = Dimens.CaptionSize,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }

        Spacer(modifier = Modifier.width(Dimens.RowIconGap))

        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
            Text(
                text = formatMoney(currency, stat.totalPaid),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            if (showBalance) {
                val balanceText = when {
                    stat.balance >= SETTLED_EPSILON ->
                        stringResource(R.string.balance_gets_back, formatMoney(currency, stat.balance))
                    stat.balance <= -SETTLED_EPSILON ->
                        stringResource(R.string.balance_owes, formatMoney(currency, abs(stat.balance)))
                    else -> stringResource(R.string.balance_settled)
                }
                Text(
                    text = balanceText,
                    fontSize = Dimens.CaptionSize,
                    fontWeight = FontWeight.SemiBold,
                    color = moneyStatusColor(stat.balance <= -SETTLED_EPSILON)
                )
            }
        }
    }
}

/**
 * Notes lead when present (they say what it was); the payer and date go
 * underneath. Without notes, "Paid by ..." leads.
 */
@Composable
private fun GroupExpenseRow(
    expense: HouseholdExpense,
    currency: String,
    currentUserId: String?,
    expanded: Boolean,
    onClick: () -> Unit,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    val payerName = if (expense.paidBy == currentUserId) {
        stringResource(R.string.member_you, expense.paidByName)
    } else storedName(expense.paidByName)
    val paidBy = stringResource(R.string.paid_by_name, payerName)
    // Paid in another currency: show what was actually paid ("€20.00")
    val original = expense.originalAmount?.let { amount ->
        expense.originalCurrency?.let { code -> formatMoney(CurrencyCodes.symbolFor(code), amount) }
    }
    val date = listOfNotNull(original, formatDateTime(expense.date)).joinToString(" · ")
    val hasNotes = expense.notes.isNotBlank()

    ExpenseRow(
        headline = if (hasNotes) expense.notes else paidBy,
        supporting = if (hasNotes) "$paidBy · $date" else date,
        notes = if (hasNotes && expense.notes.length > 40) expense.notes else "",
        amount = expense.amount,
        currencySymbol = currency,
        expanded = expanded,
        onClick = onClick,
        onEdit = onEdit,
        onDelete = onDelete
    )
}

/** "Avi paid Dana", with the date. Payments can be deleted but not edited. */
@Composable
private fun TransferRow(
    transfer: HouseholdExpense,
    currency: String,
    currentUserId: String?,
    expanded: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val from = if (transfer.paidBy == currentUserId) {
        stringResource(R.string.member_you, transfer.paidByName)
    } else storedName(transfer.paidByName)
    val to = if (transfer.transferTo == currentUserId) {
        stringResource(R.string.member_you, transfer.transferToName)
    } else storedName(transfer.transferToName)

    ExpenseRow(
        headline = stringResource(R.string.transfer_paid_to, from, to),
        supporting = formatDateTime(transfer.date),
        notes = "",
        amount = transfer.amount,
        currencySymbol = currency,
        expanded = expanded,
        onClick = onClick,
        onEdit = null,
        onDelete = onDelete
    )
}
