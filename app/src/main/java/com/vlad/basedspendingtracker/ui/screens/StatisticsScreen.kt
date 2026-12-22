package com.vlad.basedspendingtracker.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.ui.theme.NegativeRed
import com.vlad.basedspendingtracker.ui.theme.NegativeRedDark
import com.vlad.basedspendingtracker.ui.theme.PositiveGreen
import com.vlad.basedspendingtracker.ui.theme.PositiveGreenDark
import com.vlad.basedspendingtracker.viewmodel.MainViewModel
import java.util.*
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.vlad.basedspendingtracker.data.CsvExporter
import android.content.Intent
import com.vlad.basedspendingtracker.ui.categoryDisplayName
import com.vlad.basedspendingtracker.ui.formatMoney
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.util.isInMonth
import com.vlad.basedspendingtracker.util.monthYearText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(
    viewModel: MainViewModel,
    month: Int,
    year: Int,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val darkTheme = isSystemInDarkTheme()

    // This month's own budget (budgets are stored per month), not today's.
    // Flows are remembered so a new query doesn't start on every recomposition.
    val budgetFlow = remember(month, year) { viewModel.getBudget(month, year) }
    val statsFlow = remember(month, year) { viewModel.getCategoryStatistics(month, year) }
    val budget by budgetFlow.collectAsState(initial = null)
    val categoryStats by statsFlow.collectAsState(initial = emptyList())
    val allExpenses by viewModel.allExpenses.collectAsState(initial = emptyList())
    val allCategories by viewModel.allCategories.collectAsState(initial = emptyList())
    val currencySymbol = budget?.currencySymbol ?: "$"

    val monthExpenses = allExpenses.filter { isInMonth(it.date, month, year) }
    // Sum the month's expenses directly, so refunds count the same as on the dashboard
    val totalSpent = monthExpenses.sumOf { it.amount }
    val monthlyLimit = budget?.monthlyLimit ?: 0.0
    val monthTitle = monthYearText(month, year)

    val openingExportText = stringResource(R.string.toast_opening_export)
    val openWithText = stringResource(R.string.toast_open_with)
    val noCsvAppText = stringResource(R.string.toast_no_csv_app)
    val exportFailedText = stringResource(R.string.toast_export_failed)

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = stringResource(R.string.statistics_title, monthTitle),
                onNavigateBack = onNavigateBack,
                actions = {
                    IconButton(
                        onClick = {
                            scope.launch {
                                val exporter = CsvExporter(context)
                                val fileUri = exporter.exportToCsv(
                                    budget = budget,
                                    expenses = monthExpenses,
                                    categories = allCategories,
                                    categoryStats = categoryStats,
                                    month = month,
                                    year = year
                                )

                                if (fileUri != null) {
                                    Toast.makeText(context, openingExportText, Toast.LENGTH_SHORT).show()

                                    // Open the file
                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(fileUri, "text/csv")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }

                                    try {
                                        context.startActivity(Intent.createChooser(intent, openWithText))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, noCsvAppText, Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    Toast.makeText(context, exportFailedText, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Default.Download, contentDescription = stringResource(R.string.export_to_excel_description))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = Dimens.ScreenHorizontal)
        ) {
            // Summary Card
            item {
                Spacer(modifier = Modifier.height(Dimens.ScreenTop))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.month_summary_title),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(stringResource(R.string.budget_label), fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f))
                                Text(formatMoney(currencySymbol, monthlyLimit), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Column {
                                Text(stringResource(R.string.spent_label), fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f))
                                Text(formatMoney(currencySymbol, totalSpent), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Column {
                                Text(stringResource(R.string.remaining_label), fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f))
                                val remaining = monthlyLimit - totalSpent
                                Text(
                                    formatMoney(currencySymbol, remaining),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (remaining < 0) {
                                        if (darkTheme) NegativeRedDark else NegativeRed
                                    } else {
                                        if (darkTheme) PositiveGreenDark else PositiveGreen
                                    }
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }

            // Category Breakdown Header
            item {
                Text(
                    text = stringResource(R.string.spending_by_category_title),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Bar Chart (Simplified horizontal bars)
            items(categoryStats) { stat ->
                CategoryStatCard(
                    categoryName = categoryDisplayName(stat.category.name, stat.category.isCustom),
                    amount = stat.totalSpent,
                    percentage = stat.percentage,
                    expenseCount = stat.expenseCount,
                    currencySymbol = currencySymbol,
                    maxAmount = categoryStats.maxOfOrNull { it.totalSpent } ?: 1.0
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Empty state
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
        }
    }
}

@Composable
fun CategoryStatCard(
    categoryName: String,
    amount: Double,
    percentage: Double,
    expenseCount: Int,
    currencySymbol: String,
    maxAmount: Double
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = categoryName,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = pluralStringResource(R.plurals.expense_count, expenseCount, expenseCount),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formatMoney(currencySymbol, amount),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${String.format(Locale.getDefault(), "%.1f", percentage)}%",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Horizontal bar chart
            LinearProgressIndicator(
                progress = { (amount / maxAmount).toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}