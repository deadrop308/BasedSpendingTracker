package com.vlad.basedspendingtracker.ui.screens.household

import com.vlad.basedspendingtracker.ui.categoryDisplayName
import com.vlad.basedspendingtracker.ui.formatMoney
import com.vlad.basedspendingtracker.util.monthYearText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.ui.screens.CategoryStatCard
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.viewmodel.HouseholdViewModel
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdStatisticsScreen(
    viewModel: HouseholdViewModel,
    month: Int,
    year: Int,
    onNavigateBack: () -> Unit
) {
    // remember() so the flows aren't rebuilt on every recomposition
    val budgetFlow = remember(month, year) { viewModel.getBudget(month, year) }
    val categoryFlow = remember(month, year) { viewModel.getCategoryStatistics(month, year) }
    val memberFlow = remember(month, year) { viewModel.getMemberStatistics(month, year) }

    val budget by budgetFlow.collectAsState(initial = null)
    val categoryStats by categoryFlow.collectAsState(initial = emptyList())
    val memberStats by memberFlow.collectAsState(initial = emptyList())
    val monthExpenses by viewModel.monthExpenses(month, year).collectAsState()

    val currency = budget?.currencySymbol ?: "$"
    val monthlyLimit = budget?.monthlyLimit ?: 0.0
    // Sum the expenses themselves, so payments by someone who later left still count
    val totalSpent = monthExpenses.filter { !it.isTransfer }.sumOf { it.amount }
    val remaining = monthlyLimit - totalSpent
    val maxPaid = memberStats.maxOfOrNull { abs(it.totalPaid) }?.takeIf { it > 0 } ?: 1.0
    val currentUserId = viewModel.currentUserId

    Scaffold(
        topBar = {
            ScreenTopBar(title = stringResource(R.string.statistics_title, monthYearText(month, year)), onNavigateBack = onNavigateBack)
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = Dimens.ScreenHorizontal)
        ) {
            item {
                Spacer(modifier = Modifier.height(Dimens.ScreenTop))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(modifier = Modifier.padding(Dimens.SummaryCardPadding)) {
                        Text(
                            text = stringResource(R.string.month_summary_title),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(Dimens.ItemSpacing))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            SummaryValue(R.string.budget_label, formatMoney(currency, monthlyLimit))
                            SummaryValue(R.string.spent_label, formatMoney(currency, totalSpent))
                            Column {
                                Text(
                                    stringResource(R.string.remaining_label),
                                    fontSize = Dimens.CaptionSize,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                                )
                                Text(
                                    formatMoney(currency, remaining),
                                    fontSize = Dimens.BodyLargeSize,
                                    fontWeight = FontWeight.SemiBold,
                                    color = balanceColor(remaining)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(Dimens.SectionSpacing))
                Text(
                    text = stringResource(R.string.spending_by_member_title),
                    fontSize = Dimens.SectionTitleSize,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))
            }

            items(memberStats, key = { "m_${it.member.id}" }) { stat ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(Dimens.ListCardPadding)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Dimens.ListCardPadding)
                            ) {
                                MemberAvatar(name = stat.member.displayName)
                                Column {
                                    Text(
                                        text = memberLabel(stat.member, currentUserId),
                                        fontSize = Dimens.BodyLargeSize,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = pluralStringResource(R.plurals.expense_count, stat.expenseCount, stat.expenseCount),
                                        fontSize = Dimens.CaptionSize,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = formatMoney(currency, stat.totalPaid),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (memberStats.size > 1) {
                                    val balanceText = when {
                                        stat.balance > 0.005 -> stringResource(R.string.balance_gets_back, formatMoney(currency, stat.balance))
                                        stat.balance < -0.005 -> stringResource(R.string.balance_owes, formatMoney(currency, abs(stat.balance)))
                                        else -> stringResource(R.string.balance_settled)
                                    }
                                    Text(
                                        text = balanceText,
                                        fontSize = Dimens.CaptionSize,
                                        fontWeight = FontWeight.SemiBold,
                                        color = balanceColor(stat.balance)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(Dimens.ItemSpacing))
                        LinearProgressIndicator(
                            progress = { (abs(stat.totalPaid) / maxPaid).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (memberStats.size > 1) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.member_share, formatMoney(currency, stat.fairShare)),
                                fontSize = Dimens.CaptionSize,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(Dimens.ItemSpacing))
            }

            item {
                Spacer(modifier = Modifier.height(Dimens.SectionSpacing - Dimens.ItemSpacing))
                Text(
                    text = stringResource(R.string.spending_by_category_title),
                    fontSize = Dimens.SectionTitleSize,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))
            }

            // Same card as the personal statistics screen
            items(categoryStats, key = { "c_${it.category.id}" }) { stat ->
                CategoryStatCard(
                    categoryName = categoryDisplayName(stat.category.name, stat.category.custom),
                    amount = stat.totalSpent,
                    percentage = stat.percentage,
                    expenseCount = stat.expenseCount,
                    currencySymbol = currency,
                    maxAmount = categoryStats.maxOfOrNull { it.totalSpent } ?: 1.0
                )
                Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))
            }

            if (categoryStats.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.no_expenses_this_month),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(Dimens.SectionSpacing)) }
        }
    }
}

@Composable
private fun SummaryValue(labelRes: Int, value: String) {
    Column {
        Text(
            stringResource(labelRes),
            fontSize = Dimens.CaptionSize,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
        )
        Text(value, fontSize = Dimens.BodyLargeSize, fontWeight = FontWeight.SemiBold)
    }
}
