package com.vlad.basedspendingtracker.ui.screens.household

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.data.household.HouseholdCategory
import com.vlad.basedspendingtracker.data.household.Member
import com.vlad.basedspendingtracker.ui.categoryDisplayName
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.ui.theme.NegativeRed
import com.vlad.basedspendingtracker.ui.theme.NegativeRedDark
import com.vlad.basedspendingtracker.ui.theme.PositiveGreen
import com.vlad.basedspendingtracker.ui.theme.PositiveGreenDark

/** Walks the ContextWrapper chain to the hosting Activity (Credential Manager needs it). */
fun Context.findActivity(): Activity? {
    var ctx: Context = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * A name stored on an expense or payment. Blank means that person deleted
 * their CSpend account: their entries stay (balances depend on them) but
 * their name was removed.
 */
@Composable
fun storedName(name: String): String = name.ifBlank { stringResource(R.string.former_member) }

/** Saves a set of IDs (who shares an expense) across rotation and process death. */
val StringSetSaver: Saver<Set<String>, Any> = Saver(
    save = { ArrayList(it) },
    restore = { saved -> (saved as List<*>).filterIsInstance<String>().toSet() }
)

/** Longest group name: must match firestore.rules and createHousehold. */
const val MAX_GROUP_NAME_LENGTH = 60

/** "52/60" under a group name field once it gets close to the limit, otherwise nothing. */
fun groupNameCounter(name: String): (@Composable () -> Unit)? =
    if (name.length >= MAX_GROUP_NAME_LENGTH - 10) {
        { Text("${name.length}/$MAX_GROUP_NAME_LENGTH") }
    } else null

/** Name with "(you)" appended when it's the signed-in user. */
@Composable
fun memberLabel(member: Member, currentUserId: String?): String =
    if (member.id == currentUserId) stringResource(R.string.member_you, member.displayName)
    else storedName(member.displayName)

/** Green when positive/zero, red when negative — matches the dashboard's colors. */
@Composable
fun balanceColor(value: Double): Color {
    val dark = isSystemInDarkTheme()
    return if (value < -0.005) {
        if (dark) NegativeRedDark else NegativeRed
    } else {
        if (dark) PositiveGreenDark else PositiveGreen
    }
}

/** Circle with the member's first initial. Same size as category icons. */
@Composable
fun MemberAvatar(name: String, modifier: Modifier = Modifier) {
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier = modifier
            .size(Dimens.IconSize)
            .background(MaterialTheme.colorScheme.primary, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial,
            color = MaterialTheme.colorScheme.onPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/** Dropdown for choosing which member paid. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PayerDropdown(
    members: List<Member>,
    selected: Member?,
    currentUserId: String?,
    onSelected: (Member) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selected?.let { memberLabel(it, currentUserId) } ?: "",
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.paid_by_label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            members.forEach { member ->
                DropdownMenuItem(
                    text = { Text(memberLabel(member, currentUserId)) },
                    onClick = {
                        onSelected(member)
                        expanded = false
                    }
                )
            }
        }
    }
}

/** Dropdown for choosing a group category. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdCategoryDropdown(
    categories: List<HouseholdCategory>,
    selected: HouseholdCategory?,
    isError: Boolean,
    onSelected: (HouseholdCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selected?.let { categoryDisplayName(it.name, it.custom) } ?: "",
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.category_label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            isError = isError,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            categories.forEach { category ->
                DropdownMenuItem(
                    text = { Text(categoryDisplayName(category.name, category.custom)) },
                    onClick = {
                        onSelected(category)
                        expanded = false
                    }
                )
            }
        }
    }
}

/**
 * Confirms deleting the CSpend account. Says plainly what happens to groups and
 * that a Google Play subscription has to be cancelled separately.
 */
@Composable
fun DeleteAccountDialog(isPlus: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_account_dialog_title)) },
        text = {
            Text(
                stringResource(R.string.delete_account_dialog_text) +
                    if (isPlus) "\n\n" + stringResource(R.string.delete_account_plus_warning) else ""
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text(stringResource(R.string.delete_account_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_button)) }
        }
    )
}

/**
 * "Split between": one chip per member and guest. Everyone starts selected;
 * tapping a chip leaves that person out. Shows what each selected person pays.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplitSelector(
    people: List<Member>,
    selectedIds: Set<String>,
    currentUserId: String?,
    shareText: String?,
    isError: Boolean,
    onChange: (Set<String>) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.split_between_label),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            val everyone = selectedIds.size == people.size
            TextButton(onClick = { onChange(if (everyone) emptySet() else people.map { it.id }.toSet()) }) {
                Text(stringResource(if (everyone) R.string.split_none else R.string.split_everyone))
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Dimens.TightGap),
            modifier = Modifier.fillMaxWidth()
        ) {
            people.forEach { person ->
                val selected = person.id in selectedIds
                FilterChip(
                    selected = selected,
                    onClick = { onChange(if (selected) selectedIds - person.id else selectedIds + person.id) },
                    label = { Text(memberLabel(person, currentUserId)) },
                    leadingIcon = if (selected) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    } else null
                )
            }
        }
        Text(
            text = if (isError) stringResource(R.string.split_error_none) else shareText.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
