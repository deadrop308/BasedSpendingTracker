package com.vlad.basedspendingtracker.ui.screens.household

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.data.billing.BillingManager
import com.vlad.basedspendingtracker.data.household.Entitlement
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.viewmodel.HouseholdViewModel
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

/**
 * CSpend Plus: what it unlocks and the plans to choose from, or, for
 * subscribers, their plan and a link to manage it in Google Play.
 *
 * Prices and trial lengths come from Google Play, already in the user's
 * currency, so nothing here is hard-coded.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlusScreen(
    viewModel: HouseholdViewModel,
    onNavigateBack: () -> Unit
) {
    val entitlement by viewModel.entitlement.collectAsState()
    val plansState by viewModel.plans.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()

    LaunchedEffect(Unit) { viewModel.loadPlans() }

    Scaffold(
        topBar = {
            ScreenTopBar(title = stringResource(R.string.plus_title), onNavigateBack = onNavigateBack)
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (entitlement.isActive) {
                ActivePlusContent(entitlement)
            } else {
                OfferContent(
                    viewModel = viewModel,
                    plansState = plansState,
                    isBusy = isBusy
                )
            }
        }
    }
}

@Composable
private fun OfferContent(
    viewModel: HouseholdViewModel,
    plansState: BillingManager.PlansState,
    isBusy: Boolean
) {
    val context = LocalContext.current
    val plans = (plansState as? BillingManager.PlansState.Ready)?.plans.orEmpty()
    // Yearly preselected: best value, and what most people keep
    var selectedId by remember(plans) {
        mutableStateOf(plans.firstOrNull { it.isYearly }?.basePlanId ?: plans.firstOrNull()?.basePlanId)
    }
    val selected = plans.firstOrNull { it.basePlanId == selectedId }
    val monthly = plans.firstOrNull { !it.isYearly }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.ScreenHorizontal)
            .navigationBarsPadding()
    ) {
        Spacer(modifier = Modifier.height(Dimens.ScreenTop))
        Icon(
            imageVector = Icons.Default.WorkspacePremium,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .size(56.dp)
                .align(Alignment.CenterHorizontally)
        )
        Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))
        Text(
            text = stringResource(R.string.plus_headline),
            fontSize = Dimens.TitleSize,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(Dimens.SectionSpacing))

        Benefit(Icons.Default.AllInclusive, stringResource(R.string.plus_benefit_unlimited))
        Benefit(Icons.Default.GroupAdd, stringResource(R.string.plus_benefit_members_free))
        Benefit(Icons.Default.Home, stringResource(R.string.plus_benefit_first_free))

        Spacer(modifier = Modifier.height(Dimens.SectionSpacing))

        when (plansState) {
            BillingManager.PlansState.Loading -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Dimens.SectionSpacing),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }

            BillingManager.PlansState.Unavailable -> Text(
                text = stringResource(R.string.plus_unavailable),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            )

            is BillingManager.PlansState.Ready -> {
                plans.forEach { plan ->
                    PlanCard(
                        plan = plan,
                        selected = plan.basePlanId == selectedId,
                        savingsPercent = if (plan.isYearly) yearlySavings(plan, monthly) else null,
                        onClick = { selectedId = plan.basePlanId }
                    )
                    Spacer(modifier = Modifier.height(Dimens.ItemSpacing))
                }
                Spacer(modifier = Modifier.height(Dimens.TightGap))
                Button(
                    onClick = {
                        val activity = context.findActivity()
                        if (activity != null && selected != null) viewModel.startPurchase(activity, selected)
                    },
                    enabled = selected != null && !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Dimens.ButtonHeight)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(
                            stringResource(
                                if (selected?.freeTrialDays != null) R.string.plus_start_trial
                                else R.string.plus_subscribe
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.height(Dimens.TightGap))
                Text(
                    text = stringResource(
                        if (selected?.freeTrialDays != null) R.string.plus_fine_print_trial
                        else R.string.plus_fine_print
                    ),
                    fontSize = Dimens.CaptionSize,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(modifier = Modifier.height(Dimens.TightGap))
        TextButton(
            onClick = { viewModel.restorePurchases(announce = true) },
            enabled = !isBusy,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text(stringResource(R.string.plus_restore))
        }
        Spacer(modifier = Modifier.height(Dimens.ScreenTop))
    }
}

/** How much cheaper a year is than 12 months, in whole percent (null if not cheaper). */
private fun yearlySavings(yearly: BillingManager.PlanOption, monthly: BillingManager.PlanOption?): Int? {
    if (monthly == null || monthly.priceMicros <= 0) return null
    val twelveMonths = monthly.priceMicros * 12.0
    val percent = ((1 - yearly.priceMicros / twelveMonths) * 100).roundToInt()
    return percent.takeIf { it >= 5 }
}

@Composable
private fun Benefit(icon: ImageVector, text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(Dimens.RowIconGap))
        Text(text = text, fontSize = Dimens.BodyLargeSize)
    }
}

@Composable
private fun PlanCard(
    plan: BillingManager.PlanOption,
    selected: Boolean,
    savingsPercent: Int?,
    onClick: () -> Unit
) {
    val border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(Dimens.CardCorner),
        border = border,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Dimens.RowHorizontal, vertical = Dimens.RowVertical),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Spacer(modifier = Modifier.width(Dimens.TightGap))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(if (plan.isYearly) R.string.plus_plan_yearly else R.string.plus_plan_monthly),
                        fontSize = Dimens.BodyLargeSize,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (savingsPercent != null) {
                        Spacer(modifier = Modifier.width(Dimens.TightGap))
                        Text(
                            text = stringResource(R.string.plus_save_percent, savingsPercent),
                            fontSize = Dimens.CaptionSize,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                plan.freeTrialDays?.let { days ->
                    Text(
                        text = pluralStringResource(R.plurals.plus_trial_days, days, days),
                        fontSize = Dimens.CaptionSize,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = stringResource(
                    if (plan.isYearly) R.string.plus_price_per_year else R.string.plus_price_per_month,
                    plan.formattedPrice
                ),
                fontSize = Dimens.BodyLargeSize,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/** Subscribers: their plan, when it renews or ends, and Google Play's manage page. */
@Composable
private fun ActivePlusContent(entitlement: Entitlement) {
    val context = LocalContext.current
    val date = DateFormat.getDateInstance(DateFormat.LONG).format(Date(entitlement.premiumUntil))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Dimens.ScreenHorizontal),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp)
        )
        Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))
        Text(
            text = stringResource(R.string.plus_active_title),
            fontSize = Dimens.TitleSize,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(Dimens.TightGap))
        Text(
            text = stringResource(
                if (entitlement.autoRenewing) R.string.plus_renews_on else R.string.plus_ends_on,
                date
            ),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(Dimens.SectionSpacing))
        OutlinedButton(
            onClick = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BillingManager.MANAGE_URL)))
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.plus_manage))
        }
    }
}
