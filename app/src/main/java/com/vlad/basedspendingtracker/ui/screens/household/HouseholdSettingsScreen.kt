package com.vlad.basedspendingtracker.ui.screens.household

import androidx.compose.foundation.clickable
import androidx.compose.material3.RadioButton
import com.vlad.basedspendingtracker.data.household.ShareMode
import androidx.compose.material.icons.filled.AccountBalanceWallet
import com.vlad.basedspendingtracker.data.household.GroupShareSettings
import com.vlad.basedspendingtracker.data.rates.CurrencyCodes
import com.vlad.basedspendingtracker.ui.components.CurrencyPickerDialog
import com.vlad.basedspendingtracker.ui.components.SwitchSettingRow
import androidx.compose.material.icons.filled.SwapHoriz
import com.vlad.basedspendingtracker.ui.components.CurrencyChangeConfirmDialog
import java.util.Calendar
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import com.vlad.basedspendingtracker.ui.components.SettingRow
import com.vlad.basedspendingtracker.ui.components.ListGroup
import com.vlad.basedspendingtracker.ui.components.ListDivider
import com.vlad.basedspendingtracker.ui.components.CardSection
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Payments
import com.vlad.basedspendingtracker.ui.formatAmountForInput
import com.vlad.basedspendingtracker.ui.screens.formWindowInsets
import com.vlad.basedspendingtracker.ui.filterAmountInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import com.vlad.basedspendingtracker.data.household.Member
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.data.household.Household
import com.vlad.basedspendingtracker.ui.components.ClosedGroupBanner
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.viewmodel.HouseholdViewModel

// Section rhythm matches the personal Settings screen after its padding trim
private val SectionGap = 22.dp
private val TitleToSubtitle = 6.dp
private val SubtitleToContent = 12.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdSettingsScreen(
    viewModel: HouseholdViewModel,
    household: Household,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val members by viewModel.members.collectAsState()
    val budget by viewModel.currentMonthBudget.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    // A trip's own currency, or a household's current month
    val currency by viewModel.groupCurrency.collectAsState()
    // Changing the currency later only swaps the symbol, so ask first once there
    // are expenses: this month's for a household, any for a trip. These are the
    // same listeners the dashboard already uses, so no extra reads.
    val currencyExpensesFlow = remember(household.id, household.isTrip) {
        if (household.isTrip) viewModel.allExpenses()
        else Calendar.getInstance().let { viewModel.monthExpenses(it.get(Calendar.MONTH) + 1, it.get(Calendar.YEAR)) }
    }
    val currencyExpenses by currencyExpensesFlow.collectAsState()
    var pendingSymbol by remember { mutableStateOf<String?>(null) }
    val isCreator = household.createdBy == viewModel.currentUserId
    val closed = household.archived
    // Closed, or locked because the creator's CSpend Plus ended
    val readOnly = household.isReadOnly
    val locked = household.locked && !closed

    var nameText by remember(household.id) { mutableStateOf(household.name) }
    var budgetText by remember { mutableStateOf("") }
    var isBudgetFieldFocused by remember { mutableStateOf(false) }
    var budgetError by remember { mutableStateOf(false) }
    var budgetSaved by remember { mutableStateOf(false) }

    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showLeaveDialog by remember { mutableStateOf(false) }
    var showCloseDialog by remember { mutableStateOf(false) }
    var showNewCodeDialog by remember { mutableStateOf(false) }
    var showAddGuest by remember { mutableStateOf(false) }
    var guestToClaim by remember { mutableStateOf<Member?>(null) }
    val entitlement by viewModel.entitlement.collectAsState()

    LaunchedEffect(budget) {
        if (budget != null && budgetText.isEmpty() && !isBudgetFieldFocused) {
            budgetText = formatAmountForInput(budget!!.monthlyLimit)
        }
    }


    Scaffold(
        contentWindowInsets = formWindowInsets(),
        topBar = {
            ScreenTopBar(title = stringResource(R.string.group_settings_title), onNavigateBack = onNavigateBack)
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.ScreenHorizontal, vertical = Dimens.ScreenTop)
        ) {
            if (readOnly) {
                ClosedGroupBanner(
                    locked = locked,
                    onUpgrade = if (locked && isCreator) viewModel::openPaywall else null
                )
                Spacer(modifier = Modifier.height(SectionGap))
            }

            // Inviting, renaming, budget, currency and clearing only make sense
            // while the group is open (the server refuses changes to a read-only one)
            if (!readOnly) {
                // ---- Group name ----
                SectionTitle(R.string.group_name_title, R.string.group_name_subtitle)
                CardSection {
                    OutlinedTextField(
                        value = nameText,
                        // The server refuses longer names, so they can't be typed at all
                        onValueChange = { nameText = it.take(MAX_GROUP_NAME_LENGTH) },
                        label = { Text(stringResource(R.string.group_name_label)) },
                        supportingText = groupNameCounter(nameText),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(Dimens.ItemSpacing))
                    OutlinedButton(
                        onClick = { viewModel.renameHousehold(nameText) },
                        enabled = nameText.isNotBlank() && nameText.trim() != household.name && !isBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.rename_button))
                    }
                }

                SectionDivider()
            }

            // ---- Members ----
            Text(
                text = stringResource(R.string.members_count_header, members.size),
                fontSize = Dimens.SectionTitleSize,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(SubtitleToContent))
            ListGroup {
            members.forEachIndexed { index, member ->
                if (index > 0) ListDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Dimens.RowHorizontal, end = Dimens.TightGap, top = Dimens.RowVertical, bottom = Dimens.RowVertical),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.RowIconGap)
                ) {
                    MemberAvatar(name = member.displayName)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = memberLabel(member, viewModel.currentUserId),
                            fontSize = Dimens.BodyLargeSize
                        )
                        if (member.guest) {
                            Text(
                                text = stringResource(R.string.guest_label),
                                fontSize = Dimens.CaptionSize,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    // A guest can be removed (if unused), or taken over by whoever they really are
                    if (member.guest && !readOnly) {
                        Box {
                            var menuOpen by remember { mutableStateOf(false) }
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more_options))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.guest_claim)) },
                                    onClick = {
                                        menuOpen = false
                                        guestToClaim = member
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.guest_remove)) },
                                    onClick = {
                                        menuOpen = false
                                        viewModel.removeGuest(member)
                                    }
                                )
                            }
                        }
                    }
                }
            }
            }
            if (!readOnly) {
                Spacer(modifier = Modifier.height(Dimens.TightGap))
                OutlinedButton(
                    onClick = { showAddGuest = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(Dimens.TightGap))
                    Text(stringResource(R.string.add_person_button))
                }
            }

            SectionDivider()

            if (!readOnly) {
                // ---- Budget (households only: trips have no monthly budget) ----
                if (!household.isTrip) {
                    SectionTitle(R.string.monthly_budget_title, R.string.group_budget_subtitle)
                    CardSection {
                        OutlinedTextField(
                            value = budgetText,
                            onValueChange = {
                                budgetText = filterAmountInput(it, budgetText)
                                budgetError = false
                                budgetSaved = false
                            },
                            label = { Text(stringResource(R.string.new_monthly_budget_label)) },
                            prefix = { Text(currency) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            isError = budgetError,
                            singleLine = true,
                            supportingText = if (budgetError) {
                                { Text(stringResource(R.string.error_valid_amount)) }
                            } else if (budgetSaved) {
                                { Text(stringResource(R.string.budget_updated_success), color = MaterialTheme.colorScheme.primary) }
                            } else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { state ->
                                    if (state.isFocused && !isBudgetFieldFocused) {
                                        isBudgetFieldFocused = true
                                        budgetText = ""
                                    }
                                }
                        )
                        Spacer(modifier = Modifier.height(Dimens.ItemSpacing))
                        Button(
                            onClick = {
                                val value = budgetText.toDoubleOrNull()
                                if (value != null && value > 0) {
                                    viewModel.updateBudgetLimit(value)
                                    budgetSaved = true
                                } else {
                                    budgetError = true
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(Dimens.ButtonHeight)
                        ) {
                            Text(stringResource(R.string.update_budget_button))
                        }
                    }

                    SectionDivider()
                }

                // ---- Currency and data ----
                SectionTitle(R.string.settings_preferences_header, null)
                ListGroup {
                    SettingRow(
                        icon = Icons.Default.Payments,
                        title = stringResource(R.string.currency_title),
                        value = stringResource(
                            if (household.isTrip) R.string.currency_value_trip else R.string.currency_value_month,
                            currency
                        ),
                        onClick = { showCurrencyDialog = true }
                    )
                    ListDivider()
                    // Households only: trips always show balances, settling up is their point
                    if (!household.isTrip) {
                        SwitchSettingRow(
                            icon = Icons.Default.SwapHoriz,
                            title = stringResource(R.string.show_balances_title),
                            caption = stringResource(R.string.show_balances_caption),
                            checked = household.showBalances,
                            onCheckedChange = { viewModel.setShowBalances(it) }
                        )
                        ListDivider()
                    }
                    SettingRow(
                        icon = Icons.Default.DeleteForever,
                        title = stringResource(R.string.clear_all_history_button),
                        value = stringResource(R.string.data_management_subtitle),
                        destructive = true,
                        onClick = { showClearDialog = true }
                    )
                }

                SectionDivider()
            }

            // ---- Close / reopen (creator only) ----
            if (isCreator) {
                // ---- New invite code: for a code that was shared too widely ----
                if (!closed) {
                    SectionTitle(R.string.new_invite_code_title, R.string.new_invite_code_subtitle)
                    ListGroup {
                        SettingRow(
                            icon = Icons.Default.Refresh,
                            title = stringResource(R.string.new_invite_code_button),
                            value = household.inviteCode,
                            onClick = { if (!isBusy) showNewCodeDialog = true }
                        )
                    }
                    SectionDivider()
                }

                SectionTitle(
                    if (closed) R.string.reopen_group_title else R.string.close_group_title,
                    if (closed) R.string.reopen_group_subtitle else R.string.close_group_subtitle
                )
                ListGroup {
                    SettingRow(
                        icon = if (closed) Icons.Default.LockOpen else Icons.Default.Lock,
                        title = stringResource(if (closed) R.string.reopen_group_button else R.string.close_group_button),
                        onClick = {
                            if (!isBusy) {
                                if (closed) viewModel.setArchived(false) else showCloseDialog = true
                            }
                        }
                    )
                }
                SectionDivider()
            }

            // ---- My budget: a personal choice, kept on this phone ----
            val shareModes by remember { GroupShareSettings.modes(context) }.collectAsState()
            val shareMode = shareModes[household.id] ?: ShareMode.OFF
            var showShareModes by remember { mutableStateOf(false) }
            ListGroup {
                SettingRow(
                    icon = Icons.Default.AccountBalanceWallet,
                    title = stringResource(R.string.group_shares_setting_title),
                    value = stringResource(shareModeLabel(shareMode)),
                    onClick = { showShareModes = true }
                )
            }
            if (showShareModes) {
                ShareModeDialog(
                    selected = shareMode,
                    onSelect = {
                        GroupShareSettings.set(context, household.id, it)
                        showShareModes = false
                    },
                    onDismiss = { showShareModes = false }
                )
            }
            Spacer(modifier = Modifier.height(Dimens.ItemSpacing))

            // ---- Leave (sign out and delete account live on the groups list) ----
            ListGroup {
                SettingRow(
                    icon = Icons.AutoMirrored.Filled.ExitToApp,
                    title = stringResource(R.string.leave_group_button),
                    destructive = true,
                    onClick = { if (!isBusy) showLeaveDialog = true }
                )
            }

            Spacer(modifier = Modifier.height(Dimens.SectionSpacing))
        }
    }

    // ---- Dialogs ----

    if (showCurrencyDialog) {
        val currentCode = CurrencyCodes.codeFor(currency)
        CurrencyPickerDialog(
            selectedCode = currentCode,
            pinnedCode = currentCode,
            onPick = { code ->
                showCurrencyDialog = false
                // A symbol that can't be mistaken for another currency ("CN¥", or the code itself)
                val symbol = CurrencyCodes.storageSymbolFor(code)
                if (symbol != currency) {
                    if (currencyExpenses.isNotEmpty()) pendingSymbol = symbol
                    else viewModel.updateCurrency(symbol)
                }
            },
            onDismiss = { showCurrencyDialog = false }
        )
    }

    pendingSymbol?.let { symbol ->
        CurrencyChangeConfirmDialog(
            fromSymbol = currency,
            toSymbol = symbol,
            onConfirm = {
                viewModel.updateCurrency(symbol)
                pendingSymbol = null
            },
            onDismiss = { pendingSymbol = null }
        )
    }


    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.clear_history_dialog_title)) },
            text = { Text(stringResource(R.string.clear_group_history_dialog_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearAllHistory()
                        showClearDialog = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.delete_everything_button)) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }

    if (showAddGuest) {
        AddPersonDialog(
            household = household,
            onAddGuest = {
                viewModel.addGuest(it)
                showAddGuest = false
            },
            onDismiss = { showAddGuest = false }
        )
    }

    guestToClaim?.let { guest ->
        AlertDialog(
            onDismissRequest = { guestToClaim = null },
            title = { Text(stringResource(R.string.guest_claim_title, storedName(guest.displayName))) },
            text = { Text(stringResource(R.string.guest_claim_text, storedName(guest.displayName))) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.claimGuest(guest)
                    guestToClaim = null
                }) { Text(stringResource(R.string.guest_claim)) }
            },
            dismissButton = {
                TextButton(onClick = { guestToClaim = null }) { Text(stringResource(R.string.cancel_button)) }
            }
        )
    }

    if (showCloseDialog) {
        AlertDialog(
            onDismissRequest = { showCloseDialog = false },
            title = { Text(stringResource(R.string.close_group_dialog_title)) },
            text = { Text(stringResource(R.string.close_group_dialog_text)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setArchived(true)
                    showCloseDialog = false
                }) { Text(stringResource(R.string.close_group_button)) }
            },
            dismissButton = {
                TextButton(onClick = { showCloseDialog = false }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }

    if (showNewCodeDialog) {
        AlertDialog(
            onDismissRequest = { showNewCodeDialog = false },
            title = { Text(stringResource(R.string.new_invite_code_dialog_title)) },
            text = { Text(stringResource(R.string.new_invite_code_dialog_text)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.newInviteCode()
                    showNewCodeDialog = false
                }) { Text(stringResource(R.string.new_invite_code_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showNewCodeDialog = false }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text(stringResource(R.string.leave_group_dialog_title)) },
            text = { Text(stringResource(R.string.leave_group_dialog_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.leaveHousehold()
                        showLeaveDialog = false
                        // The group route switches to the create/join screen on its own
                        // once the membership change syncs.
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.leave_button)) }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveDialog = false }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }
}

@Composable
private fun SectionTitle(titleRes: Int, subtitleRes: Int?) {
    Text(
        text = stringResource(titleRes),
        fontSize = Dimens.SectionTitleSize,
        fontWeight = FontWeight.Bold
    )
    if (subtitleRes != null) {
        Spacer(modifier = Modifier.height(TitleToSubtitle))
        Text(
            text = stringResource(subtitleRes),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Spacer(modifier = Modifier.height(SubtitleToContent))
}

@Composable
private fun SectionDivider() {
    // Space instead of a line: the rounded groups already separate the sections
    Spacer(modifier = Modifier.height(Dimens.SectionSpacing))
}

private fun shareModeLabel(mode: ShareMode): Int = when (mode) {
    ShareMode.OFF -> R.string.share_mode_off
    ShareMode.SHARE -> R.string.share_mode_share
    ShareMode.FULL -> R.string.share_mode_full
}

/** Off / My share / Full amount I paid, each with what it means. */
@Composable
private fun ShareModeDialog(selected: ShareMode, onSelect: (ShareMode) -> Unit, onDismiss: () -> Unit) {
    val options = listOf(
        ShareMode.OFF to R.string.share_mode_off_hint,
        ShareMode.SHARE to R.string.share_mode_share_hint,
        ShareMode.FULL to R.string.share_mode_full_hint
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.group_shares_setting_title)) },
        text = {
            Column {
                options.forEach { (mode, hint) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(mode) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        RadioButton(selected = mode == selected, onClick = { onSelect(mode) })
                        Column(modifier = Modifier.padding(top = 12.dp)) {
                            Text(
                                text = stringResource(shareModeLabel(mode)),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = stringResource(hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_button)) }
        }
    )
}
