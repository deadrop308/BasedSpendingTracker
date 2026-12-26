package com.vlad.basedspendingtracker

import com.vlad.basedspendingtracker.data.household.Member
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.clickable
import android.content.Context
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Alignment
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vlad.basedspendingtracker.data.database.AppDatabase
import com.vlad.basedspendingtracker.util.CurrentMonth
import com.vlad.basedspendingtracker.data.entity.Category
import com.vlad.basedspendingtracker.data.household.Household
import com.vlad.basedspendingtracker.data.household.HouseholdCategory
import com.vlad.basedspendingtracker.data.household.HouseholdRepository
import com.vlad.basedspendingtracker.data.household.QuickAddDetails
import com.google.firebase.auth.FirebaseAuth
import com.vlad.basedspendingtracker.data.repository.SpendingRepository
import com.vlad.basedspendingtracker.ui.theme.BasedSpendingTrackerTheme
import com.vlad.basedspendingtracker.ui.theme.PositiveGreen
import com.vlad.basedspendingtracker.ui.theme.PositiveGreenDark
import com.vlad.basedspendingtracker.viewmodel.MainViewModel
import com.vlad.basedspendingtracker.viewmodel.MainViewModelFactory
import com.vlad.basedspendingtracker.ui.categoryDisplayName
import com.vlad.basedspendingtracker.ui.filterAmountInput
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException
import android.widget.Toast
import androidx.compose.ui.platform.LocalResources
import com.vlad.basedspendingtracker.data.NetworkStatus
import com.vlad.basedspendingtracker.viewmodel.messageFor

// How long a group expense from the widget waits for the server before closing anyway
private const val SERVER_WAIT_MS = 5_000L

class AddExpenseDialogActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The process may have been alive since last month (the budget's currency follows it)
        CurrentMonth.refresh()

        // Make activity transparent
        window.setBackgroundDrawableResource(android.R.color.transparent)

        val database = AppDatabase.getDatabase(this)
        val repository = SpendingRepository(
            categoryDao = database.categoryDao(),
            expenseDao = database.expenseDao(),
            budgetDao = database.budgetDao(),
            recurringExpenseDao = database.recurringExpenseDao()
        )

        setContent {
            BasedSpendingTrackerTheme {
                val viewModel: MainViewModel = viewModel(
                    factory = MainViewModelFactory(repository) {
                        BudgetWidgetProvider.updateAllWidgets(applicationContext)
                    }
                )

                QuickAddExpenseDialog(
                    viewModel = viewModel,
                    onDismiss = { finish() },
                    onFinished = { finish() }
                )
            }
        }
    }
}

/**
 * The widget's quick add. Personal is the default and works exactly as before.
 * Signed-in users also get an "Add to" dropdown with their open groups: the
 * list comes from the phone's copy of the data, loads in the background (the
 * dialog never waits for it), and adding to a group works offline too:
 * Firestore keeps the expense on the phone and uploads it later.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddExpenseDialog(
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    // Tied to the dialog's composition, which lives until the activity finishes,
    // so the save below is never cancelled half-way
    val scope = rememberCoroutineScope()
    var isSaving by remember { mutableStateOf(false) }

    val categories by viewModel.allCategories.collectAsState(initial = emptyList())
    val budget by viewModel.currentMonthBudget.collectAsState(initial = null)
    val personalCurrency = budget?.currencySymbol ?: "$"
    val darkTheme = isSystemInDarkTheme()

    // Groups: only for signed-in users, loaded quietly in the background
    val userId = remember { FirebaseAuth.getInstance().currentUser?.uid }
    val groupRepository = remember(userId) { userId?.let { HouseholdRepository() } }
    var groups by remember { mutableStateOf<List<Household>>(emptyList()) }
    var target by remember { mutableStateOf<Household?>(null) } // null = Personal
    var groupDetails by remember { mutableStateOf<QuickAddDetails?>(null) }

    // "Set as default": the group or trip the widget opens on. Null = Personal.
    var defaultId by remember { mutableStateOf(QuickAddDefault.get(context)) }

    val network = remember { NetworkStatus(context) }
    val resources = LocalResources.current

    LaunchedEffect(groupRepository) {
        if (groupRepository != null && userId != null) {
            groups = runCatching { groupRepository.quickAddGroups(userId) }.getOrNull().orEmpty()
            // Open on the default if it's still one of your open groups; if it was
            // closed or left, Personal it is (the setting stays until changed)
            if (target == null) target = groups.firstOrNull { it.id == defaultId }

            // The phone's copy can be days old (left on another phone, closed, paused):
            // check with the server in the background when online, so an expense never
            // goes to a group that would refuse it
            if (network.isOnline()) {
                val fresh = runCatching { groupRepository.quickAddGroups(userId, fresh = true) }.getOrNull()
                if (fresh != null) {
                    groups = fresh
                    val current = target
                    if (current != null) {
                        target = fresh.firstOrNull { it.id == current.id }
                        if (target == null) {
                            Toast.makeText(
                                context,
                                resources.getString(R.string.widget_group_unavailable, current.name),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
        }
    }
    // Who shares a group expense: everyone, until you untick someone
    var splitIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedGroupCategory by remember { mutableStateOf<HouseholdCategory?>(null) }
    var splitOpen by remember { mutableStateOf(false) }

    LaunchedEffect(target) {
        groupDetails = null
        splitOpen = false
        val group = target ?: return@LaunchedEffect
        groupDetails = runCatching { groupRepository?.quickAddDetails(group) }.getOrNull()
        splitIds = groupDetails?.members.orEmpty().map { it.id }.toSet()

        // Then the server's current people and categories (someone left, a category
        // was deleted), keeping the user's ticks for people who are still there
        if (network.isOnline()) {
            val fresh = runCatching { groupRepository?.quickAddDetails(group, fresh = true) }.getOrNull()
            if (fresh != null) {
                val shownIds = groupDetails?.members.orEmpty().map { it.id }.toSet()
                val freshIds = fresh.members.map { it.id }.toSet()
                splitIds = if (splitIds == shownIds) freshIds else splitIds intersect freshIds
                if (selectedGroupCategory?.id !in fresh.categories.map { it.id }) selectedGroupCategory = null
                groupDetails = fresh
            }
        }
    }

    var amount by rememberSaveable { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<Category?>(null) }
    var notes by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    var targetExpanded by remember { mutableStateOf(false) }
    var showError by remember { mutableStateOf(false) }
    var isRefund by rememberSaveable { mutableStateOf(false) }

    val currencySymbol = target?.let { groupDetails?.currencySymbol ?: it.currencySymbol } ?: personalCurrency
    val personalLabel = stringResource(R.string.quick_add_personal)
    val hasCategory = if (target == null) selectedCategory != null else selectedGroupCategory != null

    // Don't let a tap outside close the dialog half-way through saving
    Dialog(onDismissRequest = { if (!isSaving) onDismiss() }) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.quick_add_expense_title),
                    style = MaterialTheme.typography.headlineSmall
                )

                // Where it goes: Personal (default) or one of your groups
                if (groups.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = targetExpanded,
                        onExpandedChange = { targetExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = target?.name ?: personalLabel,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.quick_add_target_label)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = targetExpanded) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = targetExpanded,
                            onDismissRequest = { targetExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(personalLabel) },
                                onClick = {
                                    target = null
                                    targetExpanded = false
                                    showError = false
                                }
                            )
                            groups.forEach { group ->
                                DropdownMenuItem(
                                    text = { Text(group.name) },
                                    onClick = {
                                        if (target?.id != group.id) selectedGroupCategory = null
                                        target = group
                                        targetExpanded = false
                                        showError = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Make this choice what the widget opens on. Shown for a group, or for
                // Personal when a group is the default (to switch back)
                if (groups.isNotEmpty() && (target != null || defaultId != null)) {
                    val isDefault = target?.id == defaultId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                defaultId = if (isDefault) null else target?.id
                                QuickAddDefault.set(context, defaultId)
                            }
                    ) {
                        Checkbox(
                            checked = isDefault,
                            onCheckedChange = { checked ->
                                defaultId = if (checked) target?.id else null
                                QuickAddDefault.set(context, defaultId)
                            }
                        )
                        Text(
                            text = stringResource(R.string.quick_add_set_default),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                // Amount field
                OutlinedTextField(
                    value = amount,
                    onValueChange = {
                        amount = filterAmountInput(it, amount)
                        showError = false
                    },
                    label = { Text(stringResource(R.string.amount_label)) },
                    prefix = { Text(currencySymbol) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = showError && amount.toDoubleOrNull() == null,
                    modifier = Modifier.fillMaxWidth()
                )

                // Refund toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.refund_income_label),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(
                        checked = isRefund,
                        onCheckedChange = { isRefund = it }
                    )
                }

                Text(
                    text = if (isRefund) stringResource(R.string.refund_note_positive) else stringResource(R.string.refund_note_negative),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isRefund) {
                        if (darkTheme) PositiveGreenDark else PositiveGreen
                    } else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )

                // Category dropdown: personal categories, or the chosen group's
                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = { expanded = it }
                ) {
                    val shownCategory = if (target == null) {
                        selectedCategory?.let { categoryDisplayName(it.name, it.isCustom) }
                    } else {
                        selectedGroupCategory?.let { categoryDisplayName(it.name, it.custom) }
                    }
                    OutlinedTextField(
                        value = shownCategory ?: "",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.category_label)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        isError = showError && !hasCategory,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )

                    ExposedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        if (target == null) {
                            categories.forEach { category ->
                                DropdownMenuItem(
                                    text = { Text(categoryDisplayName(category.name, category.isCustom)) },
                                    onClick = {
                                        selectedCategory = category
                                        expanded = false
                                        showError = false
                                    }
                                )
                            }
                        } else {
                            groupDetails?.categories.orEmpty().forEach { category ->
                                DropdownMenuItem(
                                    text = { Text(categoryDisplayName(category.name, category.custom)) },
                                    onClick = {
                                        selectedGroupCategory = category
                                        expanded = false
                                        showError = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Notes field
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.notes_optional_label)) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                if (target != null) {
                    val members = groupDetails?.members.orEmpty()
                    if (members.size > 1) {
                        QuickSplitPicker(
                            members = members,
                            currentUserId = userId,
                            selectedIds = splitIds,
                            open = splitOpen,
                            isError = showError && splitIds.isEmpty(),
                            onToggleOpen = { splitOpen = !splitOpen },
                            onChange = {
                                splitIds = it
                                showError = false
                            }
                        )
                    }
                    Text(
                        text = stringResource(R.string.quick_add_group_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Error message
                if (showError) {
                    Text(
                        text = stringResource(
                            if (target != null && amount.toDoubleOrNull() != null && hasCategory && splitIds.isEmpty())
                                R.string.split_error_none
                            else R.string.error_amount_category_short
                        ),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                // Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.cancel_button))
                    }

                    Button(
                        onClick = {
                            val amountValue = amount.toDoubleOrNull()
                            val noSharers = target != null && (groupDetails?.members?.size ?: 0) > 1 && splitIds.isEmpty()
                            if (amountValue == null || amountValue <= 0 || !hasCategory || noSharers) {
                                showError = true
                                return@Button
                            }
                            val signed = if (isRefund) -amountValue else amountValue
                            isSaving = true
                            val group = target
                            scope.launch {
                                if (group == null) {
                                    // Each step finishes before the next starts:
                                    // save, catch up recurring payments, refresh the widget, close.
                                    val saved = viewModel.addExpenseNow(
                                        amount = signed,
                                        categoryId = selectedCategory!!.id,
                                        date = System.currentTimeMillis(),
                                        notes = notes
                                    )
                                    if (!saved) {
                                        // Say so and stay open, rather than closing as if it worked
                                        Toast.makeText(context, resources.getString(R.string.error_save_failed), Toast.LENGTH_LONG).show()
                                        isSaving = false
                                        return@launch
                                    }
                                    viewModel.checkAndResetBudgetIfNewMonth(context)
                                } else {
                                    // Saved on the phone at once; uploads when online.
                                    // Paid by you, split between the people ticked (everyone by default).
                                    // Online, wait a few seconds for the server: if it refuses
                                    // (closed or paused group, no longer a member), say so and
                                    // stay open instead of the expense quietly vanishing later.
                                    // Offline (or slow), close right away: it uploads later.
                                    val online = network.isOnline()
                                    val save: suspend () -> Unit = {
                                        groupRepository?.addExpense(
                                            householdId = group.id,
                                            amount = signed,
                                            categoryId = selectedGroupCategory!!.id,
                                            date = System.currentTimeMillis(),
                                            notes = notes,
                                            splitWith = groupDetails?.members.orEmpty()
                                                .map { it.id }
                                                .filter { it in splitIds }
                                                .takeIf { it.isNotEmpty() }
                                                ?: listOfNotNull(userId),
                                            waitForServer = online
                                        )
                                    }
                                    // A timeout only stops the waiting: the expense stays saved
                                    // on the phone and still uploads
                                    val result = runCatching {
                                        if (online) withTimeoutOrNull(SERVER_WAIT_MS) { save() } else save()
                                    }
                                    val error = result.exceptionOrNull()
                                    if (error != null && error !is CancellationException) {
                                        val message = messageFor(error)
                                        Toast.makeText(
                                            context,
                                            resources.getString(message.id, *message.args.toTypedArray()),
                                            Toast.LENGTH_LONG
                                        ).show()
                                        isSaving = false
                                        return@launch
                                    }
                                }
                                onFinished()
                            }
                        },
                        enabled = !isSaving && (target == null || groupDetails != null),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.save_button))
                    }
                }
            }
        }
    }
}

/**
 * Which group or trip the widget's quick add opens on ("Set as default").
 * Stored on this phone only; null means Personal.
 */
object QuickAddDefault {
    private const val PREFS = "quick_add"
    private const val KEY = "default_group_id"

    fun get(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)

    fun set(context: Context, groupId: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (groupId == null) remove(KEY) else putString(KEY, groupId)
        }.apply()
    }
}

/**
 * "Split between" for the widget. Folded, it's one line ("Split between:
 * Everyone"); tapped, it opens two checkboxes per row with short names
 * ("Dana K."), plus Everyone and Clear. Keeps the widget slim for the usual
 * case of splitting with everyone.
 */
@Composable
private fun QuickSplitPicker(
    members: List<Member>,
    currentUserId: String?,
    selectedIds: Set<String>,
    open: Boolean,
    isError: Boolean,
    onToggleOpen: () -> Unit,
    onChange: (Set<String>) -> Unit
) {
    val youLabel = stringResource(R.string.you_label)
    val formerLabel = stringResource(R.string.former_member)
    val names = remember(members, currentUserId, youLabel, formerLabel) {
        shortMemberNames(members, currentUserId, youLabel, formerLabel)
    }
    val everyone = selectedIds.size == members.size
    val chosen = members.filter { it.id in selectedIds }.map { names.getValue(it.id) }
    val summary = when {
        everyone -> stringResource(R.string.split_everyone)
        chosen.isEmpty() -> "–"
        chosen.size <= 2 -> chosen.joinToString(", ")
        else -> chosen.take(2).joinToString(", ") + " " + stringResource(R.string.split_more, chosen.size - 2)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleOpen)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.split_summary, summary),
                style = MaterialTheme.typography.bodyMedium,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = stringResource(if (open) R.string.collapse_description else R.string.expand_description)
            )
        }
        if (open) {
            Row {
                TextButton(onClick = { onChange(members.map { it.id }.toSet()) }) {
                    Text(stringResource(R.string.split_everyone))
                }
                TextButton(onClick = { onChange(emptySet()) }) {
                    Text(stringResource(R.string.split_none))
                }
            }
            // Two people per row
            members.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    pair.forEach { member ->
                        val checked = member.id in selectedIds
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    onChange(if (checked) selectedIds - member.id else selectedIds + member.id)
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    onChange(if (checked) selectedIds - member.id else selectedIds + member.id)
                                }
                            )
                            Text(
                                text = names.getValue(member.id),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    // An odd last person still takes only half the row
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Short names for tight spaces: "Vladislav Furman" -> "Vladislav F.", a single
 * name stays as it is, and the signed-in user is [youLabel]. Two people who'd
 * get the same short name keep their full names instead. Anything still too
 * long is cut with "…" where it's shown.
 */
fun shortMemberNames(
    members: List<Member>,
    currentUserId: String?,
    youLabel: String,
    formerLabel: String
): Map<String, String> {
    fun short(full: String): String {
        val parts = full.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> formerLabel
            parts.size == 1 -> parts[0]
            else -> "${parts.first()} ${parts.last().first()}."
        }
    }
    val shortById = members.associate { it.id to short(it.displayName) }
    val clashes = members.filter { it.id != currentUserId }
        .groupBy { shortById.getValue(it.id) }
        .filterValues { it.size > 1 }.keys
    return members.associate { member ->
        member.id to when {
            member.id == currentUserId -> youLabel
            shortById.getValue(member.id) in clashes -> member.displayName.trim().ifEmpty { formerLabel }
            else -> shortById.getValue(member.id)
        }
    }
}
