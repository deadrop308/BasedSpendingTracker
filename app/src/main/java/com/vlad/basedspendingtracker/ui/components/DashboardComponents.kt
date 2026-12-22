package com.vlad.basedspendingtracker.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.formatMoney
import com.vlad.basedspendingtracker.ui.theme.Dimens
import com.vlad.basedspendingtracker.ui.theme.NegativeRed
import com.vlad.basedspendingtracker.ui.theme.NegativeRedDark
import com.vlad.basedspendingtracker.ui.theme.PositiveGreen
import com.vlad.basedspendingtracker.ui.theme.PositiveGreenDark

/*
 * Building blocks shared by the personal and group dashboards, so both screens
 * look identical. Design rules used throughout:
 *
 *  - Actions live in the top app bar; cards only show information.
 *  - Related rows sit together in one rounded container, split by thin
 *    dividers, instead of a separate card per row.
 *  - Spacing sits on a 4dp/8dp grid (Dimens).
 *  - Layout uses start/end, never left/right, so Hebrew mirrors correctly.
 */

/** Green for money left / owed to you, red for over budget / owing. */
@Composable
fun moneyStatusColor(isNegative: Boolean): Color {
    val dark = isSystemInDarkTheme()
    return if (isNegative) {
        if (dark) NegativeRedDark else NegativeRed
    } else {
        if (dark) PositiveGreenDark else PositiveGreen
    }
}

/**
 * The hero card: remaining amount, a bar showing how much of the budget is used,
 * spent / budget figures, and the two quick-access buttons.
 */
@Composable
fun SummaryCard(
    monthlyLimit: Double,
    currencySymbol: String,
    totalSpent: Double,
    onCategoriesClick: () -> Unit,
    onRecurringClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val remaining = monthlyLimit - totalSpent
    val isOverBudget = remaining < 0
    val usedFraction = if (monthlyLimit > 0) (totalSpent / monthlyLimit).toFloat().coerceIn(0f, 1f) else 0f
    val onCard = MaterialTheme.colorScheme.onPrimaryContainer

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Dimens.CardCorner),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(modifier = Modifier.padding(Dimens.SummaryCardPadding)) {
            Text(
                text = stringResource(R.string.remaining_label),
                fontSize = 14.sp,
                color = onCard.copy(alpha = 0.75f)
            )
            Text(
                text = formatMoney(currencySymbol, remaining),
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = moneyStatusColor(isOverBudget)
            )

            Spacer(modifier = Modifier.height(Dimens.TightGap))

            // How much of the budget is used, at a glance
            LinearProgressIndicator(
                progress = { usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                color = if (isOverBudget) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                trackColor = onCard.copy(alpha = 0.15f)
            )

            Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LabeledAmount(
                    label = stringResource(R.string.spent_label),
                    amount = formatMoney(currencySymbol, totalSpent),
                    color = onCard,
                    alignEnd = false
                )
                LabeledAmount(
                    label = stringResource(R.string.monthly_budget_label),
                    amount = formatMoney(currencySymbol, monthlyLimit),
                    color = onCard,
                    alignEnd = true
                )
            }

            Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dimens.ItemSpacing)
            ) {
                QuickActionButton(
                    text = stringResource(R.string.categories_button),
                    icon = Icons.Default.Category,
                    onClick = onCategoriesClick,
                    modifier = Modifier.weight(1f)
                )
                QuickActionButton(
                    text = stringResource(R.string.recurring_button),
                    icon = Icons.Default.Repeat,
                    onClick = onRecurringClick,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Trip version of [SummaryCard]: no monthly budget, just what the group spent
 * in total and the signed-in user's own share of it, plus Categories and
 * Settle up.
 */
@Composable
fun TripSummaryCard(
    totalSpent: Double,
    yourShare: Double,
    currencySymbol: String,
    onCategoriesClick: () -> Unit,
    onSettleUpClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val onCard = MaterialTheme.colorScheme.onPrimaryContainer
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Dimens.CardCorner),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(modifier = Modifier.padding(Dimens.SummaryCardPadding)) {
            Text(
                text = stringResource(R.string.trip_total_label),
                fontSize = 14.sp,
                color = onCard.copy(alpha = 0.75f)
            )
            Text(
                text = formatMoney(currencySymbol, totalSpent),
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = onCard
            )

            Spacer(modifier = Modifier.height(Dimens.TightGap))

            LabeledAmount(
                label = stringResource(R.string.trip_your_share_label),
                amount = formatMoney(currencySymbol, yourShare),
                color = onCard,
                alignEnd = false
            )

            Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dimens.ItemSpacing)
            ) {
                QuickActionButton(
                    text = stringResource(R.string.categories_button),
                    icon = Icons.Default.Category,
                    onClick = onCategoriesClick,
                    modifier = Modifier.weight(1f)
                )
                QuickActionButton(
                    text = stringResource(R.string.settle_up_title),
                    icon = Icons.Default.SwapHoriz,
                    onClick = onSettleUpClick,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Shown at the top of a read-only group's screens: closed by its creator, or
 * [locked] because the creator's CSpend Plus ended. [onUpgrade] (creator of a
 * locked group only) adds a button to the Plus screen.
 */
@Composable
fun ClosedGroupBanner(
    modifier: Modifier = Modifier,
    locked: Boolean = false,
    onUpgrade: (() -> Unit)? = null
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Dimens.CardCorner),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Column(modifier = Modifier.padding(horizontal = Dimens.RowHorizontal, vertical = Dimens.RowVertical)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(Dimens.RowIconGap))
                Text(
                    text = stringResource(
                        when {
                            !locked -> R.string.group_closed_banner
                            onUpgrade != null -> R.string.group_locked_banner_owner
                            else -> R.string.group_locked_banner
                        }
                    ),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            if (locked && onUpgrade != null) {
                Spacer(modifier = Modifier.height(Dimens.TightGap))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onUpgrade) {
                        Text(stringResource(R.string.plus_get))
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledAmount(label: String, amount: String, color: Color, alignEnd: Boolean) {
    Column(horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        Text(text = label, fontSize = 14.sp, color = color.copy(alpha = 0.7f))
        Text(text = amount, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
private fun QuickActionButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(Dimens.TightGap))
        Text(text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "Members", "Categories": the title above a list group. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontSize = Dimens.SectionTitleSize,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(
            top = Dimens.ListSectionGap,
            bottom = Dimens.SectionTitleGap,
            start = 4.dp
        )
    )
}

/** One rounded container holding a group of rows. Put [ListDivider]s between rows. */
@Composable
fun ListGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Dimens.CardCorner),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(content = content)
    }
}

/** Thin divider between rows, inset so it lines up with the row text, not the icon. */
@Composable
fun ListDivider(startIndent: Dp = Dimens.RowTextIndent) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startIndent),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    )
}

/** Circle with a tinted background behind an icon, used at the start of rows. */
@Composable
fun IconBadge(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(Dimens.RowIconBox)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
    }
}

/** Circle with a person's first initial, same size and tint as [IconBadge]. */
@Composable
fun InitialBadge(name: String) {
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier = Modifier
            .size(Dimens.RowIconBox)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial,
            color = MaterialTheme.colorScheme.primary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * A category row: icon, name, expense count, total and an expand chevron on the
 * same line. If the category has its own budget, a thin bar shows how much of it
 * is used. [expandedContent] (the category's expenses) appears below when open.
 */
@Composable
fun CategoryRow(
    icon: ImageVector,
    name: String,
    expenseCount: Int,
    total: Double,
    categoryBudget: Double?,
    currencySymbol: String,
    expanded: Boolean,
    onClick: () -> Unit,
    expandedContent: @Composable ColumnScope.() -> Unit
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = Dimens.RowHorizontal, vertical = Dimens.RowVertical),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBadge(icon)
            Spacer(modifier = Modifier.width(Dimens.RowIconGap))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    fontSize = Dimens.BodyLargeSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (categoryBudget != null && categoryBudget > 0) {
                    val over = total > categoryBudget
                    Text(
                        text = stringResource(
                            R.string.amount_of_budget,
                            formatMoney(currencySymbol, total),
                            formatMoney(currencySymbol, categoryBudget)
                        ),
                        fontSize = Dimens.CaptionSize,
                        color = if (over) moneyStatusColor(true)
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { (total / categoryBudget).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                        color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)
                    )
                } else if (expenseCount > 0) {
                    Text(
                        text = pluralStringResource(R.plurals.expense_count, expenseCount, expenseCount),
                        fontSize = Dimens.CaptionSize,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }

            Spacer(modifier = Modifier.width(Dimens.RowIconGap))

            Text(
                text = formatMoney(currencySymbol, total),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = if (total == 0.0) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                else MaterialTheme.colorScheme.primary
            )
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = stringResource(
                    if (expanded) R.string.collapse_description else R.string.expand_description
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(20.dp)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Column(content = expandedContent)
        }
    }
}

/** Shown inside an open category that has no expenses this month. */
@Composable
fun EmptyCategoryHint() {
    Text(
        text = stringResource(R.string.no_expenses_yet),
        fontSize = 14.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.padding(
            start = Dimens.RowTextIndent,
            end = Dimens.RowHorizontal,
            bottom = Dimens.RowVertical
        )
    )
}

/**
 * One expense inside an open category: a flat row (no nested card), aligned with
 * the category name above it. Tapping it reveals the full notes plus Edit and
 * Delete as small text buttons.
 *
 * @param headline first line, e.g. the date, or "Paid by Vlad" in a group
 * @param supporting second line, e.g. the date or a notes preview
 * @param onEdit null hides Edit (a closed group, or a settle-up payment)
 * @param onDelete null hides Delete (a closed group)
 */
@Composable
fun ExpenseRow(
    headline: String,
    supporting: String?,
    notes: String,
    amount: Double,
    currencySymbol: String,
    expanded: Boolean,
    onClick: () -> Unit,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(
                start = Dimens.RowTextIndent,
                end = Dimens.RowHorizontal,
                top = Dimens.TightGap,
                bottom = Dimens.TightGap
            )
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = headline,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!supporting.isNullOrBlank()) {
                    Text(
                        text = supporting,
                        fontSize = Dimens.CaptionSize,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(Dimens.RowIconGap))
            Text(
                text = formatMoney(currencySymbol, amount),
                fontSize = Dimens.BodyLargeSize,
                fontWeight = FontWeight.SemiBold,
                // Refunds (negative) in green, so they stand out from spending
                color = if (amount < 0) moneyStatusColor(false) else MaterialTheme.colorScheme.onSurface
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Column {
                if (notes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(Dimens.TightGap))
                    Text(
                        text = notes,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (onEdit != null) {
                        TextButton(onClick = onEdit) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.edit_button))
                        }
                    }
                    if (onDelete != null) {
                        TextButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.delete_button))
                        }
                    }
                }
            }
        }
    }
}
