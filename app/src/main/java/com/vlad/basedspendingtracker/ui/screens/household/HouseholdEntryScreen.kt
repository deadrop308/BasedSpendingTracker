package com.vlad.basedspendingtracker.ui.screens.household

import com.vlad.basedspendingtracker.ui.components.SettingRow
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudOff
import com.vlad.basedspendingtracker.ui.components.EmptyState
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.data.household.Household
import com.vlad.basedspendingtracker.data.household.InviteLinks
import com.vlad.basedspendingtracker.ui.components.IconBadge
import com.vlad.basedspendingtracker.ui.components.InitialBadge
import com.vlad.basedspendingtracker.ui.components.ListDivider
import com.vlad.basedspendingtracker.ui.components.ListGroup
import com.vlad.basedspendingtracker.ui.components.SectionHeader
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.viewmodel.HouseholdUiState
import com.vlad.basedspendingtracker.viewmodel.HouseholdViewModel

/**
 * The group home: sign-in when signed out, otherwise the list of the user's
 * groups with Create and Join pinned at the bottom. Tapping a group opens it
 * through [onOpenGroup]; a group that was just created or joined opens by itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdEntryScreen(
    viewModel: HouseholdViewModel,
    uiState: HouseholdUiState,
    defaultCurrency: String,
    onNavigateBack: () -> Unit,
    onOpenGroup: (String) -> Unit
) {
    val isBusy by viewModel.isBusy.collectAsState()
    var showCreate by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }

    // A code from an invite link the user opened. Shown once they're signed in.
    val pendingInvite by InviteLinks.pending.collectAsState()
    val entitlement by viewModel.entitlement.collectAsState()
    val planConfig by viewModel.planConfig.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.openGroupEvents.collect { id -> onOpenGroup(id) }
    }

    // Opening an invite to a group you're already in just opens that group
    LaunchedEffect(pendingInvite, uiState) {
        val code = pendingInvite ?: return@LaunchedEffect
        val existing = (uiState as? HouseholdUiState.Ready)?.groups?.find { it.inviteCode == code }
        if (existing != null) {
            InviteLinks.pending.value = null
            viewModel.selectHousehold(existing.id)
            onOpenGroup(existing.id)
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(stringResource(R.string.group_spending_title), fontWeight = FontWeight.Bold)
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back_button_description)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
                // Thin bar instead of a spinner, so the list stays readable while working
                if (isBusy && uiState is HouseholdUiState.Ready) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        bottomBar = {
            if (uiState is HouseholdUiState.Ready) {
                CreateJoinBar(
                    enabled = !isBusy,
                    // The free plan's group is used up: show what Plus offers instead
                    onCreate = {
                        if (viewModel.canCreateGroup(uiState.groups, entitlement, planConfig)) showCreate = true
                        else viewModel.openPaywall()
                    },
                    onJoin = { showJoin = true }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (uiState) {
                HouseholdUiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                HouseholdUiState.SignedOut -> SignInContent(viewModel = viewModel, isBusy = isBusy)
                HouseholdUiState.Unavailable -> Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    EmptyState(
                        icon = Icons.Default.CloudOff,
                        title = stringResource(R.string.groups_unavailable_title),
                        hint = stringResource(R.string.groups_unavailable_hint)
                    )
                    OutlinedButton(onClick = viewModel::retryGroupList) {
                        Text(stringResource(R.string.try_again_button))
                    }
                }
                is HouseholdUiState.Ready -> GroupListContent(
                    viewModel = viewModel,
                    groups = uiState.groups,
                    isBusy = isBusy,
                    onGroupClick = { group ->
                        viewModel.selectHousehold(group.id)
                        onOpenGroup(group.id)
                    }
                )
            }
        }
    }

    if (showCreate) {
        CreateGroupDialog(
            onDismiss = { showCreate = false },
            onCreate = { name, type ->
                showCreate = false
                viewModel.createHousehold(name, defaultCurrency, type)
            }
        )
    }

    val inviteToOffer = pendingInvite?.takeIf { uiState is HouseholdUiState.Ready }
    if (showJoin || inviteToOffer != null) {
        JoinGroupDialog(
            initialCode = inviteToOffer ?: "",
            onDismiss = {
                showJoin = false
                InviteLinks.pending.value = null
            },
            onJoin = { code ->
                showJoin = false
                InviteLinks.pending.value = null
                viewModel.joinHousehold(code)
            }
        )
    }
}

@Composable
private fun SignInContent(viewModel: HouseholdViewModel, isBusy: Boolean) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.ScreenHorizontal),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Groups,
            contentDescription = null,
            modifier = Modifier.size(96.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(Dimens.SectionSpacing))
        Text(
            text = stringResource(R.string.group_spending_title),
            fontSize = Dimens.TitleSize,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))
        Text(
            text = stringResource(R.string.group_entry_subtitle),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
        Spacer(modifier = Modifier.height(Dimens.SectionSpacing))
        Text(
            text = stringResource(R.string.group_sign_in_prompt),
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))
        Button(
            onClick = { context.findActivity()?.let { viewModel.signIn(it) } },
            enabled = !isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .height(Dimens.ButtonHeight)
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text(stringResource(R.string.sign_in_with_google))
            }
        }
    }
}

@Composable
private fun GroupListContent(
    viewModel: HouseholdViewModel,
    groups: List<Household>,
    isBusy: Boolean,
    onGroupClick: (Household) -> Unit
) {
    val context = LocalContext.current
    val user by viewModel.user.collectAsState()
    val entitlement by viewModel.entitlement.collectAsState()
    val planConfig by viewModel.planConfig.collectAsState()
    var showDeleteAccountDialog by remember { mutableStateOf(false) }

    if (showDeleteAccountDialog) {
        DeleteAccountDialog(
            isPlus = entitlement.isActive,
            onConfirm = {
                showDeleteAccountDialog = false
                context.findActivity()?.let { viewModel.deleteAccount(it) }
            },
            onDismiss = { showDeleteAccountDialog = false }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Dimens.ScreenHorizontal,
            end = Dimens.ScreenHorizontal,
            top = Dimens.TightGap,
            bottom = Dimens.ScreenTop
        )
    ) {
        user?.let {
            item {
                Text(
                    text = stringResource(R.string.signed_in_as, it.displayName ?: it.email ?: ""),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }

        val openGroups = groups.filter { !it.archived }
        val closedGroups = groups.filter { it.archived }.sortedByDescending { it.archivedAt }

        if (groups.isEmpty()) {
            item { EmptyGroupsHint() }
        }
        if (openGroups.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.your_groups_header)) }
            item {
                ListGroup {
                    openGroups.forEachIndexed { index, group ->
                        if (index > 0) ListDivider()
                        GroupRow(
                            group = group,
                            createdByMe = group.createdBy == user?.uid,
                            onClick = { onGroupClick(group) }
                        )
                    }
                }
            }
        }
        // Finished trips and other closed groups: kept for reference, out of the way
        if (closedGroups.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.closed_groups_header)) }
            item {
                ListGroup(modifier = Modifier.alpha(0.75f)) {
                    closedGroups.forEachIndexed { index, group ->
                        if (index > 0) ListDivider()
                        GroupRow(
                            group = group,
                            createdByMe = group.createdBy == user?.uid,
                            onClick = { onGroupClick(group) }
                        )
                    }
                }
            }
        }

        // Which plan you're on, and the way to Plus (or to manage it). Hidden while
        // the free limit is switched off, unless they already subscribe.
        if (planConfig.freeLimitEnabled || entitlement.isActive) {
            item {
                Spacer(modifier = Modifier.height(Dimens.SectionSpacing))
                PlanRow(isPlus = entitlement.isActive, onClick = viewModel::openPaywall)
            }
        }

        // The one place for account actions: they're about you, not a group
        item { SectionHeader(stringResource(R.string.account_title)) }
        item {
            ListGroup {
                SettingRow(
                    icon = Icons.AutoMirrored.Filled.Logout,
                    title = stringResource(R.string.sign_out_button),
                    onClick = { if (!isBusy) context.findActivity()?.let { viewModel.signOut(it) } }
                )
                ListDivider()
                SettingRow(
                    icon = Icons.Default.PersonRemove,
                    title = stringResource(R.string.delete_account_button),
                    destructive = true,
                    onClick = { if (!isBusy) showDeleteAccountDialog = true }
                )
            }
        }
    }
}

@Composable
private fun GroupRow(group: Household, createdByMe: Boolean, onClick: () -> Unit) {
    val memberCount = group.memberIds.size
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Dimens.RowHorizontal, vertical = Dimens.RowVertical),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Trips get a plane, households the group's initial, so they're easy to tell apart
        if (group.isTrip) IconBadge(Icons.Default.Flight) else InitialBadge(group.name)
        Spacer(modifier = Modifier.width(Dimens.RowIconGap))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.name,
                fontSize = Dimens.BodyLargeSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val details = listOfNotNull(
                stringResource(if (group.isTrip) R.string.group_type_trip else R.string.group_type_household),
                if (group.locked && !group.archived) stringResource(R.string.group_locked_label) else null,
                pluralStringResource(R.plurals.group_member_count, memberCount, memberCount),
                if (createdByMe) stringResource(R.string.group_created_by_you) else null
            ).joinToString(" · ")
            Text(
                text = details,
                fontSize = Dimens.CaptionSize,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PlanRow(isPlus: Boolean, onClick: () -> Unit) {
    ListGroup {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = Dimens.RowHorizontal, vertical = Dimens.RowVertical),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBadge(Icons.Default.WorkspacePremium)
            Spacer(modifier = Modifier.width(Dimens.RowIconGap))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(if (isPlus) R.string.plus_title else R.string.plan_free_title),
                    fontSize = Dimens.BodyLargeSize,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = stringResource(if (isPlus) R.string.plan_plus_subtitle else R.string.plan_free_subtitle),
                    fontSize = Dimens.CaptionSize,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = stringResource(if (isPlus) R.string.plus_manage_short else R.string.plus_upgrade),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun EmptyGroupsHint() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp, start = Dimens.ScreenHorizontal, end = Dimens.ScreenHorizontal),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Groups,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
        )
        Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))
        Text(
            text = stringResource(R.string.no_groups_title),
            fontSize = Dimens.SectionTitleSize,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(Dimens.TightGap))
        Text(
            text = stringResource(R.string.no_groups_hint),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Create and Join, always at the bottom of the list (thumb reach). */
@Composable
private fun CreateJoinBar(enabled: Boolean, onCreate: () -> Unit, onJoin: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Dimens.ScreenHorizontal, vertical = Dimens.HeaderSpacing),
            horizontalArrangement = Arrangement.spacedBy(Dimens.HeaderSpacing)
        ) {
            OutlinedButton(
                onClick = onJoin,
                enabled = enabled,
                modifier = Modifier
                    .weight(1f)
                    .height(Dimens.ButtonHeight)
            ) {
                Text(stringResource(R.string.join_with_code_button))
            }
            Button(
                onClick = onCreate,
                enabled = enabled,
                modifier = Modifier
                    .weight(1f)
                    .height(Dimens.ButtonHeight)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(Dimens.TightGap))
                Text(stringResource(R.string.create_group_button))
            }
        }
    }
}

@Composable
private fun CreateGroupDialog(onDismiss: () -> Unit, onCreate: (name: String, type: String) -> Unit) {
    var groupName by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf(false) }
    var type by remember { mutableStateOf(Household.TYPE_HOUSEHOLD) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.create_group_title)) },
        text = {
            Column {
                // What kind of group: decides monthly budgets vs. one trip timeline
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = type == Household.TYPE_HOUSEHOLD,
                        onClick = { type = Household.TYPE_HOUSEHOLD },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon = { Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    ) { Text(stringResource(R.string.group_type_household)) }
                    SegmentedButton(
                        selected = type == Household.TYPE_TRIP,
                        onClick = { type = Household.TYPE_TRIP },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon = { Icon(Icons.Default.Flight, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    ) { Text(stringResource(R.string.group_type_trip)) }
                }
                Spacer(modifier = Modifier.height(Dimens.TightGap))
                Text(
                    text = stringResource(
                        if (type == Household.TYPE_TRIP) R.string.group_type_trip_hint
                        else R.string.group_type_household_hint
                    ),
                    fontSize = Dimens.CaptionSize,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))
                OutlinedTextField(
                    value = groupName,
                    onValueChange = {
                        // The server refuses longer names, so they can't be typed at all
                        groupName = it.take(MAX_GROUP_NAME_LENGTH)
                        nameError = false
                    },
                    label = { Text(stringResource(R.string.group_name_label)) },
                    singleLine = true,
                    isError = nameError,
                    supportingText = if (nameError) {
                        { Text(stringResource(R.string.error_group_name)) }
                    } else groupNameCounter(groupName),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (groupName.isBlank()) nameError = true else onCreate(groupName, type)
            }) { Text(stringResource(R.string.create_group_button)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_button)) }
        }
    )
}

@Composable
private fun JoinGroupDialog(initialCode: String = "", onDismiss: () -> Unit, onJoin: (String) -> Unit) {
    var inviteCode by remember(initialCode) { mutableStateOf(initialCode) }
    var codeError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.join_group_title)) },
        text = {
            OutlinedTextField(
                value = inviteCode,
                onValueChange = { input ->
                    // Letters and digits only, uppercase, 6 (older groups) or 8 characters:
                    // matches server-side validation
                    inviteCode = input.filter { it.isLetterOrDigit() }.uppercase().take(8)
                    codeError = false
                },
                label = { Text(stringResource(R.string.invite_code_label)) },
                singleLine = true,
                isError = codeError,
                supportingText = if (codeError) {
                    { Text(stringResource(R.string.error_invite_code)) }
                } else null,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 4.sp
                ),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = {
                if (inviteCode.length != 6 && inviteCode.length != 8) codeError = true else onJoin(inviteCode)
            }) { Text(stringResource(R.string.join_group_button)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_button)) }
        }
    )
}
