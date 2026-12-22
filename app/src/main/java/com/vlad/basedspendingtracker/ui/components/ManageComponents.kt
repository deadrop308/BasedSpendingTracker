package com.vlad.basedspendingtracker.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.theme.Dimens

/*
 * Building blocks for the secondary screens (settings, categories, recurring
 * payments, forms), in the same style as the dashboards: a quiet top bar,
 * rounded list groups, and rows with an icon badge.
 */

/** Top bar for secondary screens: back arrow, bold title, same background as the screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenTopBar(
    title: String,
    onNavigateBack: () -> Unit,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = {
            Column {
                Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onNavigateBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back_button_description)
                )
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
    )
}

/**
 * A row in a list group: icon badge, title, a quiet caption and an optional
 * colored [accent] line (a budget, a due day), then [trailing] content.
 * Tapping the row runs [onClick] when given.
 */
@Composable
fun ManageRow(
    icon: ImageVector,
    title: String,
    caption: String? = null,
    accent: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = Dimens.RowHorizontal, end = Dimens.TightGap, top = Dimens.RowVertical, bottom = Dimens.RowVertical),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBadge(icon)
        Spacer(modifier = Modifier.width(Dimens.RowIconGap))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = Dimens.BodyLargeSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!caption.isNullOrBlank()) {
                Text(
                    text = caption,
                    fontSize = Dimens.CaptionSize,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!accent.isNullOrBlank()) {
                Text(
                    text = accent,
                    fontSize = Dimens.CaptionSize,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        trailing()
    }
}

/**
 * A settings row: title, its current value underneath, and a chevron.
 * [destructive] colors it red (Clear history).
 */
@Composable
fun SettingRow(
    icon: ImageVector,
    title: String,
    value: String? = null,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified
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
            Text(text = title, fontSize = Dimens.BodyLargeSize, fontWeight = FontWeight.Medium, color = color)
            if (!value.isNullOrBlank()) {
                Text(
                    text = value,
                    fontSize = Dimens.CaptionSize,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (!destructive) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** A settings row with an on/off switch; tapping anywhere on the row flips it. */
@Composable
fun SwitchSettingRow(
    icon: ImageVector,
    title: String,
    caption: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = Dimens.RowHorizontal, vertical = Dimens.RowVertical),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBadge(icon)
        Spacer(modifier = Modifier.width(Dimens.RowIconGap))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = Dimens.BodyLargeSize, fontWeight = FontWeight.Medium)
            if (!caption.isNullOrBlank()) {
                Text(
                    text = caption,
                    fontSize = Dimens.CaptionSize,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.width(Dimens.TightGap))
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

/** A list group holding free content (fields, buttons) with comfortable padding. */
@Composable
fun CardSection(content: @Composable ColumnScope.() -> Unit) {
    ListGroup {
        Column(modifier = Modifier.padding(Dimens.SummaryCardPadding), content = content)
    }
}

/** Centered icon, title and hint, for an empty list. */
@Composable
fun EmptyState(icon: ImageVector, title: String, hint: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.ScreenHorizontal, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
        )
        Spacer(modifier = Modifier.height(Dimens.HeaderSpacing))
        Text(text = title, fontSize = Dimens.SectionTitleSize, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(Dimens.TightGap))
        Text(
            text = hint,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
