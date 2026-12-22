package com.vlad.basedspendingtracker.ui.screens

import com.vlad.basedspendingtracker.data.rates.CurrencyCodes
import com.vlad.basedspendingtracker.ui.components.CurrencyPickerDialog
import com.vlad.basedspendingtracker.ui.components.CurrencyChangeConfirmDialog
import java.util.Calendar
import com.vlad.basedspendingtracker.ui.components.SettingRow
import com.vlad.basedspendingtracker.ui.components.SectionHeader
import com.vlad.basedspendingtracker.ui.components.ListGroup
import com.vlad.basedspendingtracker.ui.components.ListDivider
import com.vlad.basedspendingtracker.ui.components.CardSection
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import com.vlad.basedspendingtracker.ui.filterAmountInput
import com.vlad.basedspendingtracker.ui.formatAmountForInput
import com.vlad.basedspendingtracker.ui.theme.Dimens
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.viewmodel.MainViewModel
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit,
    onShowTutorial: () -> Unit = {},
    onBudgetUpdated: () -> Unit = {}
) {
    val budget by viewModel.currentMonthBudget.collectAsState(initial = null)
    val currencySymbol = budget?.currencySymbol ?: "$"
    // Changing the currency later only swaps the symbol, so ask first once
    // this month has expenses (the currency is kept per month)
    val allExpenses by viewModel.allExpenses.collectAsState(initial = emptyList())
    val hasExpensesThisMonth = remember(allExpenses) {
        val now = Calendar.getInstance()
        val cal = Calendar.getInstance()
        allExpenses.any {
            cal.timeInMillis = it.date
            cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) && cal.get(Calendar.MONTH) == now.get(Calendar.MONTH)
        }
    }
    var pendingSymbol by remember { mutableStateOf<String?>(null) }

    var newBudgetText by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    var showSuccess by remember { mutableStateOf(false) }
    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var isBudgetFieldFocused by remember { mutableStateOf(false) }

    // Set initial value when budget loads
    LaunchedEffect(budget) {
        if (budget != null && newBudgetText.isEmpty()) {
            newBudgetText = formatAmountForInput(budget!!.monthlyLimit)
        }
    }

    Scaffold(
        contentWindowInsets = formWindowInsets(),
        topBar = {
            ScreenTopBar(title = stringResource(R.string.settings_title), onNavigateBack = onNavigateBack)
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.ScreenHorizontal, vertical = Dimens.ScreenTop)
        ) {
            SectionHeader(stringResource(R.string.monthly_budget_title))
            CardSection {
                Text(
                    text = stringResource(R.string.monthly_budget_subtitle),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

                OutlinedTextField(
                    value = newBudgetText,
                    onValueChange = { input ->
                        newBudgetText = filterAmountInput(input, newBudgetText)
                        showError = false
                        showSuccess = false
                    },
                    label = { Text(stringResource(R.string.new_monthly_budget_label)) },
                    prefix = { Text(currencySymbol) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = showError,
                    supportingText = if (showError) {
                        { Text(stringResource(R.string.error_valid_amount)) }
                    } else if (showSuccess) {
                        { Text(stringResource(R.string.budget_updated_success), color = MaterialTheme.colorScheme.primary) }
                    } else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused && !isBudgetFieldFocused) {
                                isBudgetFieldFocused = true
                                newBudgetText = "" // Clear the field on first focus
                            }
                        }
                )

                Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

                Button(
                    onClick = {
                        val newBudget = newBudgetText.toDoubleOrNull()
                        if (newBudget != null && newBudget > 0) {
                            viewModel.updateBudgetLimit(newBudget)
                            showSuccess = true
                            showError = false
                            onBudgetUpdated()
                        } else {
                            showError = true
                            showSuccess = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Dimens.ButtonHeight)
                ) {
                    Text(stringResource(R.string.update_budget_button))
                }

                Spacer(modifier = Modifier.height(Dimens.TightGap))

                Text(
                    text = stringResource(R.string.budget_note),
                    fontSize = Dimens.CaptionSize,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val currentLocales = AppCompatDelegate.getApplicationLocales()
            val systemDefaultLabel = stringResource(R.string.language_system_default)
            val currentLanguageName = if (currentLocales.isEmpty) {
                systemDefaultLabel
            } else {
                currentLocales[0]?.displayLanguage ?: systemDefaultLabel
            }

            SectionHeader(stringResource(R.string.settings_preferences_header))
            ListGroup {
                SettingRow(
                    icon = Icons.Default.Payments,
                    title = stringResource(R.string.currency_title),
                    value = stringResource(R.string.currency_value_month, currencySymbol),
                    onClick = { showCurrencyDialog = true }
                )
                ListDivider()
                SettingRow(
                    icon = Icons.Default.Language,
                    title = stringResource(R.string.language_title),
                    value = currentLanguageName,
                    onClick = { showLanguageDialog = true }
                )
                ListDivider()
                SettingRow(
                    icon = Icons.AutoMirrored.Filled.HelpOutline,
                    title = stringResource(R.string.show_tutorial_button),
                    value = stringResource(R.string.help_subtitle),
                    onClick = onShowTutorial
                )
            }

            var showClearDialog by remember { mutableStateOf(false) }

            SectionHeader(stringResource(R.string.data_management_title))
            ListGroup {
                SettingRow(
                    icon = Icons.Default.DeleteForever,
                    title = stringResource(R.string.clear_all_history_button),
                    value = stringResource(R.string.data_management_subtitle),
                    destructive = true,
                    onClick = { showClearDialog = true }
                )
            }

            Spacer(modifier = Modifier.height(Dimens.SectionSpacing))

            // Clear history confirmation dialog
            if (showClearDialog) {
                AlertDialog(
                    onDismissRequest = { showClearDialog = false },
                    title = { Text(stringResource(R.string.clear_history_dialog_title)) },
                    text = {
                        Text(stringResource(R.string.clear_history_dialog_text))
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                viewModel.clearAllHistory()
                                showClearDialog = false
                            },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text(stringResource(R.string.delete_everything_button))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showClearDialog = false }) {
                            Text(stringResource(R.string.cancel_button))
                        }
                    }
                )
            }
        }

        // Currency selection dialog
        if (showCurrencyDialog) {
            val currentCode = CurrencyCodes.codeFor(currencySymbol)
            CurrencyPickerDialog(
                selectedCode = currentCode,
                pinnedCode = currentCode,
                onPick = { code ->
                    showCurrencyDialog = false
                    // A symbol that can't be mistaken for another currency ("CN¥", or the code itself)
                    val symbol = CurrencyCodes.storageSymbolFor(code)
                    if (symbol != currencySymbol) {
                        if (hasExpensesThisMonth) pendingSymbol = symbol
                        else viewModel.updateCurrency(symbol)
                    }
                },
                onDismiss = { showCurrencyDialog = false }
            )
        }

        pendingSymbol?.let { symbol ->
            CurrencyChangeConfirmDialog(
                fromSymbol = currencySymbol,
                toSymbol = symbol,
                onConfirm = {
                    viewModel.updateCurrency(symbol)
                    pendingSymbol = null
                },
                onDismiss = { pendingSymbol = null }
            )
        }

        // Language selection dialog
        if (showLanguageDialog) {
            val languages = listOf(
                stringResource(R.string.language_system_default) to "",
                "English" to "en",
                "עברית" to "he",
                "Русский" to "ru",
                "Español" to "es"
            )

            AlertDialog(
                onDismissRequest = { showLanguageDialog = false },
                title = { Text(stringResource(R.string.select_language_title)) },
                text = {
                    Column {
                        languages.forEach { (displayName, code) ->
                            TextButton(
                                onClick = {
                                    val localeList = if (code.isEmpty()) {
                                        LocaleListCompat.getEmptyLocaleList()
                                    } else {
                                        LocaleListCompat.forLanguageTags(code)
                                    }
                                    AppCompatDelegate.setApplicationLocales(localeList)
                                    showLanguageDialog = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Start
                                ) {
                                    Text(displayName)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showLanguageDialog = false }) {
                        Text(stringResource(R.string.cancel_button))
                    }
                }
            )
        }
    }
}
