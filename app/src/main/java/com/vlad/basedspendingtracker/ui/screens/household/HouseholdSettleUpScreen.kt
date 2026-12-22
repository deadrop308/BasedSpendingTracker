package com.vlad.basedspendingtracker.ui.screens.household

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.data.household.Household
import com.vlad.basedspendingtracker.ui.components.ClosedGroupBanner
import com.vlad.basedspendingtracker.ui.components.ListDivider
import com.vlad.basedspendingtracker.ui.components.ListGroup
import com.vlad.basedspendingtracker.ui.components.SectionHeader
import com.vlad.basedspendingtracker.ui.formatMoney
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.util.daysInMonth
import com.vlad.basedspendingtracker.util.monthStart
import com.vlad.basedspendingtracker.util.monthYearText
import com.vlad.basedspendingtracker.viewmodel.HouseholdViewModel
import com.vlad.basedspendingtracker.viewmodel.SettleTransfer
import com.vlad.basedspendingtracker.viewmodel.settleUp
import java.util.Calendar

/**
 * Who should pay whom so everyone ends up even, in as few payments as possible.
 *
 * [month] and [year] pick a household month; pass 0 for both to settle a whole
 * trip. "Mark as paid" records the payment, which moves both balances, so the
 * suggestion disappears once it's done.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdSettleUpScreen(
    viewModel: HouseholdViewModel,
    household: Household,
    month: Int,
    year: Int,
    onNavigateBack: () -> Unit
) {
    val wholeGroup = month == 0 || household.isTrip
    val members by viewModel.members.collectAsState()
    val expensesFlow = remember(month, year, wholeGroup) {
        if (wholeGroup) viewModel.allExpenses() else viewModel.monthExpenses(month, year)
    }
    val expenses by expensesFlow.collectAsState()

    val budgetFlow = remember(month, year) { viewModel.getBudget(month, year) }
    val budget by budgetFlow.collectAsState(initial = null)
    val groupCurrency by viewModel.groupCurrency.collectAsState()
    val currency = if (wholeGroup) groupCurrency else budget?.currencySymbol ?: groupCurrency

    val stats = viewModel.computeBalances(members, expenses)
    val suggestions = settleUp(stats)
    val currentUserId = viewModel.currentUserId
    val readOnly = household.isReadOnly

    var toConfirm by remember { mutableStateOf<SettleTransfer?>(null) }

    // Plain text for WhatsApp and friends: the total, and who pays whom
    val context = LocalContext.current
    val period = if (wholeGroup) household.name else "${household.name} · ${monthYearText(month, year)}"
    val total = expenses.filter { !it.isTransfer }.sumOf { it.amount }
    val summaryLines = suggestions.map {
        stringResource(
            R.string.share_summary_payment,
            storedName(it.from.displayName),
            storedName(it.to.displayName),
            formatMoney(currency, it.amount)
        )
    }
    val summary = listOf(
        period,
        stringResource(R.string.share_summary_total, formatMoney(currency, total)),
        "",
        if (summaryLines.isEmpty()) stringResource(R.string.settle_all_settled)
        else stringResource(R.string.settle_suggested_header) + ":\n" + summaryLines.joinToString("\n"),
        "",
        stringResource(R.string.share_summary_footer)
    ).joinToString("\n")
    val shareTitle = stringResource(R.string.share_summary_button)

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = stringResource(R.string.settle_up_title),
                subtitle = if (wholeGroup) household.name else monthYearText(month, year),
                onNavigateBack = onNavigateBack,
                actions = {
                    if (members.size > 1) {
                        IconButton(onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, summary)
                            }
                            context.startActivity(Intent.createChooser(intent, shareTitle))
                        }) {
                            Icon(Icons.Default.Share, contentDescription = shareTitle)
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = Dimens.ScreenHorizontal,
                end = Dimens.ScreenHorizontal,
                top = Dimens.TightGap,
                bottom = Dimens.SectionSpacing
            )
        ) {
            if (readOnly) {
                item {
                    val locked = household.locked && !household.archived
                    ClosedGroupBanner(
                        locked = locked,
                        onUpgrade = if (locked && household.createdBy == currentUserId) viewModel::openPaywall else null
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.settle_suggested_header)) }

            if (members.size < 2) {
                item { CenteredNote(stringResource(R.string.settle_needs_members)) }
            } else if (suggestions.isEmpty()) {
                item { AllSettled() }
            } else {
                item {
                    Text(
                        text = stringResource(R.string.settle_explainer),
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = Dimens.TightGap)
                    )
                }
                item {
                    ListGroup {
                        suggestions.forEachIndexed { index, transfer ->
                            if (index > 0) ListDivider(startIndent = Dimens.RowHorizontal)
                            val markPaid: () -> Unit = { toConfirm = transfer }
                            SuggestionRow(
                                transfer = transfer,
                                currency = currency,
                                currentUserId = currentUserId,
                                onMarkPaid = if (readOnly) null else markPaid
                            )
                        }
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.settle_balances_header)) }
            item {
                ListGroup {
                    stats.forEachIndexed { index, stat ->
                        if (index > 0) ListDivider()
                        MemberRow(
                            stat = stat,
                            currency = currency,
                            currentUserId = currentUserId,
                            showBalance = members.size > 1
                        )
                    }
                }
            }
        }
    }

    toConfirm?.let { transfer ->
        AlertDialog(
            onDismissRequest = { toConfirm = null },
            title = { Text(stringResource(R.string.settle_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.settle_confirm_text,
                        memberLabel(transfer.from, currentUserId),
                        memberLabel(transfer.to, currentUserId),
                        formatMoney(currency, transfer.amount)
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.recordTransfer(
                        transfer.from,
                        transfer.to,
                        transfer.amount,
                        date = paymentDate(wholeGroup, month, year)
                    )
                    toConfirm = null
                }) { Text(stringResource(R.string.settle_mark_paid)) }
            },
            dismissButton = {
                TextButton(onClick = { toConfirm = null }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }
}

/**
 * When to date a recorded payment. Now, unless it settles an earlier household
 * month: then the last day of that month, so it counts toward the month it pays off.
 */
private fun paymentDate(wholeGroup: Boolean, month: Int, year: Int): Long {
    val now = Calendar.getInstance()
    val isCurrentMonth = now.get(Calendar.YEAR) == year && now.get(Calendar.MONTH) + 1 == month
    if (wholeGroup || isCurrentMonth) return now.timeInMillis
    return monthStart(year, month).apply {
        set(Calendar.DAY_OF_MONTH, daysInMonth(year, month))
    }.timeInMillis
}

/** "Avi → Dana   ₪80", with a Mark as paid button when the group is open. */
@Composable
private fun SuggestionRow(
    transfer: SettleTransfer,
    currency: String,
    currentUserId: String?,
    onMarkPaid: (() -> Unit)?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.RowHorizontal, vertical = Dimens.RowVertical)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Names share the space left of the amount; long names shorten, not the amount
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = memberLabel(transfer.from, currentUserId),
                    fontSize = Dimens.BodyLargeSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = stringResource(R.string.settle_pays),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = Dimens.TightGap)
                        .size(18.dp)
                )
                Text(
                    text = memberLabel(transfer.to, currentUserId),
                    fontSize = Dimens.BodyLargeSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            Text(
                text = formatMoney(currency, transfer.amount),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = Dimens.RowIconGap)
            )
        }
        if (onMarkPaid != null) {
            Spacer(modifier = Modifier.height(Dimens.TightGap))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                FilledTonalButton(onClick = onMarkPaid) {
                    Text(stringResource(R.string.settle_mark_paid))
                }
            }
        }
    }
}

@Composable
private fun AllSettled() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Dimens.SectionSpacing),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(Dimens.TightGap))
        Text(
            text = stringResource(R.string.settle_all_settled),
            fontSize = Dimens.BodyLargeSize,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CenteredNote(text: String) {
    Text(
        text = text,
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Dimens.SectionSpacing)
    )
}
