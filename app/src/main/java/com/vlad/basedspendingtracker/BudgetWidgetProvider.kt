package com.vlad.basedspendingtracker

import com.vlad.basedspendingtracker.data.household.GroupShareCache
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.vlad.basedspendingtracker.data.database.AppDatabase
import com.vlad.basedspendingtracker.ui.formatMoney
import com.vlad.basedspendingtracker.util.isInMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * 2x1 home-screen widget: this month's remaining personal budget, plus a "+"
 * button that opens the quick-add dialog.
 */
class BudgetWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        // goAsync keeps the process alive until the database read finishes.
        // Without it Android may kill the work as soon as onUpdate returns.
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val views = buildViews(context)
                appWidgetIds.forEach { appWidgetManager.updateAppWidget(it, views) }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun buildViews(context: Context): RemoteViews {
        val database = AppDatabase.getDatabase(context)

        val now = Calendar.getInstance()
        val month = now.get(Calendar.MONTH) + 1
        val year = now.get(Calendar.YEAR)

        val budget = runCatching { database.budgetDao().getBudget(month, year).first() }.getOrNull()
        val expenses = runCatching { database.expenseDao().getAllExpenses().first() }.getOrDefault(emptyList())

        // Plus your share of groups and trips you count in your budget (worked out by
        // the app, which can listen to the groups; the widget can't)
        val spent = expenses.filter { isInMonth(it.date, month, year) }.sumOf { it.amount } +
            GroupShareCache.get(context, year, month)
        val currency = budget?.currencySymbol ?: "$"
        val limit = budget?.monthlyLimit ?: 0.0
        val remaining = limit - spent

        return RemoteViews(context.packageName, R.layout.widget_layout).apply {
            setTextViewText(R.id.widget_budget_label, context.getString(R.string.remaining_label))

            setTextViewText(R.id.widget_budget_amount, formatMoney(currency, remaining))
            setTextColor(
                R.id.widget_budget_amount,
                if (remaining < 0) 0xFFEF5350.toInt() else 0xFF81C784.toInt()
            )

            setTextViewText(
                R.id.widget_remaining,
                context.getString(R.string.widget_budget_line, formatMoney(currency, limit))
            )

            setContentDescription(R.id.widget_add_button, context.getString(R.string.add_expense_title))

            // Tapping anywhere on the numbers opens the app
            val openApp = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setOnClickPendingIntent(R.id.widget_budget_area, openApp)

            // "+" opens the quick-add dialog
            val quickAdd = PendingIntent.getActivity(
                context, 1, Intent(context, AddExpenseDialogActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setOnClickPendingIntent(R.id.widget_add_button, quickAdd)
        }
    }

    companion object {
        /** Asks every placed CSpend widget to redraw with fresh numbers. */
        fun updateAllWidgets(context: Context) {
            val ids = AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, BudgetWidgetProvider::class.java))
            if (ids.isEmpty()) return

            val intent = Intent(context, BudgetWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            context.sendBroadcast(intent)
        }
    }
}
