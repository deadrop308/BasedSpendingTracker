package com.vlad.basedspendingtracker.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.components.IconBadge
import com.vlad.basedspendingtracker.ui.components.ListDivider
import com.vlad.basedspendingtracker.ui.components.ListGroup
import com.vlad.basedspendingtracker.ui.theme.Dimens
import kotlinx.coroutines.launch

/** One slide: one idea, a short sentence, and up to three small tips. */
private data class Slide(
    val icon: ImageVector?,          // null = the CSpend logo (first slide)
    val title: Int,
    val body: Int,
    val tips: List<Pair<ImageVector, Int>> = emptyList()
)

private val slides = listOf(
    Slide(null, R.string.tut_welcome_title, R.string.tut_welcome_body),
    Slide(
        Icons.Default.AddCircle, R.string.tut_add_title, R.string.tut_add_body,
        listOf(
            Icons.Default.Widgets to R.string.tut_add_tip_widget,
            Icons.Default.Repeat to R.string.tut_add_tip_recurring,
            Icons.AutoMirrored.Filled.Undo to R.string.tut_add_tip_undo
        )
    ),
    Slide(
        Icons.Default.Savings, R.string.tut_budget_title, R.string.tut_budget_body,
        listOf(
            Icons.Default.Category to R.string.tut_budget_tip_category,
            Icons.Default.DateRange to R.string.tut_budget_tip_months
        )
    ),
    Slide(
        Icons.Default.CurrencyExchange, R.string.tut_currency_title, R.string.tut_currency_body,
        listOf(
            Icons.Default.Update to R.string.tut_currency_tip_rate,
            Icons.Default.Lock to R.string.tut_currency_tip_saved
        )
    ),
    Slide(
        Icons.Default.Groups, R.string.tut_groups_title, R.string.tut_groups_body,
        listOf(
            Icons.Default.QrCode2 to R.string.tut_groups_tip_invite,
            Icons.Default.PersonAdd to R.string.tut_groups_tip_guests,
            Icons.Default.CloudOff to R.string.tut_groups_tip_offline
        )
    ),
    Slide(
        Icons.Default.SwapHoriz, R.string.tut_settle_title, R.string.tut_settle_body,
        listOf(
            Icons.Default.FlightTakeoff to R.string.tut_settle_tip_trips,
            Icons.Default.Home to R.string.tut_settle_tip_home
        )
    )
)

@Composable
fun OnboardingScreen(
    onComplete: () -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { slides.size })
    val scope = rememberCoroutineScope()
    val isLast = pagerState.currentPage == slides.lastIndex

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            SlidePage(slides[page])
        }

        // Dots, then Skip / Next
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(slides.size) { index ->
                    val selected = pagerState.currentPage == index
                    Box(
                        modifier = Modifier
                            .size(width = if (selected) 24.dp else 8.dp, height = 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isLast) {
                    TextButton(onClick = onComplete) { Text(stringResource(R.string.skip_button)) }
                } else {
                    Spacer(modifier = Modifier.width(80.dp))
                }
                Button(
                    onClick = {
                        if (isLast) onComplete()
                        else scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    },
                    modifier = Modifier
                        .width(160.dp)
                        .height(Dimens.ButtonHeight)
                ) {
                    Text(stringResource(if (isLast) R.string.get_started_button else R.string.next_button))
                }
            }
        }
    }
}

@Composable
private fun SlidePage(slide: Slide) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (slide.icon == null) {
            // The app's own logo on its green, like the home screen icon
            Box(
                modifier = Modifier
                    .size(132.dp)
                    .clip(RoundedCornerShape(36.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF2FBF71), Color(0xFF127A49)))),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier.size(198.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(112.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = slide.icon,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = stringResource(slide.title),
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            lineHeight = 32.sp,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = stringResource(slide.body),
            fontSize = 17.sp,
            textAlign = TextAlign.Center,
            lineHeight = 24.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (slide.tips.isNotEmpty()) {
            Spacer(modifier = Modifier.height(28.dp))
            ListGroup {
                slide.tips.forEachIndexed { index, (icon, text) ->
                    if (index > 0) ListDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Dimens.RowHorizontal, vertical = Dimens.RowVertical),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconBadge(icon)
                        Spacer(modifier = Modifier.width(Dimens.RowIconGap))
                        Text(
                            text = stringResource(text),
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
