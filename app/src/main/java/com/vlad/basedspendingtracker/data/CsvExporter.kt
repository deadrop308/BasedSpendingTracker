package com.vlad.basedspendingtracker.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.data.entity.Budget
import com.vlad.basedspendingtracker.data.entity.Category
import com.vlad.basedspendingtracker.data.entity.Expense
import com.vlad.basedspendingtracker.ui.categoryDisplayName
import com.vlad.basedspendingtracker.util.monthYearText
import com.vlad.basedspendingtracker.viewmodel.MainViewModel
import java.io.File
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CsvExporter(private val context: Context) {

    fun exportToCsv(
        budget: Budget?,
        expenses: List<Expense>,
        categories: List<Category>,
        categoryStats: List<MainViewModel.CategoryStats>,
        month: Int,
        year: Int
    ): Uri? {
        return try {
            val fileName = "SpendingReport_${year}_${String.format(Locale.US, "%02d", month)}.csv"
            val csvContent = generateCsvContent(budget, expenses, categories, categoryStats, month, year)
            saveFile(fileName, csvContent)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun generateCsvContent(
        budget: Budget?,
        expenses: List<Expense>,
        categories: List<Category>,
        categoryStats: List<MainViewModel.CategoryStats>,
        month: Int,
        year: Int
    ): String {
        val totalSpent = expenses.sumOf { it.amount }
        val monthlyLimit = budget?.monthlyLimit ?: 0.0
        val remaining = monthlyLimit - totalSpent

        fun categoryName(id: Int): String {
            val category = categories.find { it.id == id } ?: return context.getString(R.string.unknown_category)
            return categoryDisplayName(context, category.name, category.isCustom)
        }

        val csv = StringBuilder()

        // Headers follow the app language; numbers and dates stay machine-readable
        // Summary Section
        csv.appendLine(row(context.getString(R.string.csv_report_title, monthYearText(month, year))))
        csv.appendLine()
        csv.appendLine(row(context.getString(R.string.csv_summary)))
        csv.appendLine(row(context.getString(R.string.monthly_budget_label), number(monthlyLimit)))
        csv.appendLine(row(context.getString(R.string.csv_total_spent), number(totalSpent)))
        csv.appendLine(row(context.getString(R.string.remaining_label), number(remaining)))
        csv.appendLine(row(context.getString(R.string.csv_expense_count), expenses.size.toString()))
        csv.appendLine()
        csv.appendLine()

        // Category Breakdown Section
        csv.appendLine(row(context.getString(R.string.spending_by_category_title)))
        csv.appendLine(row(
            context.getString(R.string.category_label),
            context.getString(R.string.amount_label),
            context.getString(R.string.csv_percentage),
            context.getString(R.string.csv_expense_count)
        ))
        categoryStats.forEach { stat ->
            csv.appendLine(
                row(
                    categoryName(stat.category.id),
                    number(stat.totalSpent),
                    String.format(Locale.US, "%.1f%%", stat.percentage),
                    stat.expenseCount.toString()
                )
            )
        }
        csv.appendLine()
        csv.appendLine()

        // All Expenses Section
        csv.appendLine(row(context.getString(R.string.csv_all_expenses)))
        csv.appendLine(row(
            context.getString(R.string.csv_date),
            context.getString(R.string.amount_label),
            context.getString(R.string.category_label),
            context.getString(R.string.csv_notes)
        ))
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        expenses.sortedByDescending { it.date }.forEach { expense ->
            csv.appendLine(
                row(
                    dateFormat.format(Date(expense.date)),
                    number(expense.amount),
                    categoryName(expense.categoryId),
                    expense.notes
                )
            )
        }

        return csv.toString()
    }

    /**
     * Numbers always use a dot. With the app in Russian or Spanish the locale's
     * decimal separator is a comma, which would split each number into two columns.
     */
    private fun number(value: Double): String = String.format(Locale.US, "%.2f", value)

    /** One CSV row, with standard quoting (RFC 4180). */
    private fun row(vararg fields: String): String = fields.joinToString(",") { escape(it) }

    private fun escape(raw: String): String {
        val field = neutralizeFormula(raw)
        val needsQuotes = field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + field.replace("\"", "\"\"") + "\"" else field
    }

    /**
     * A note like "=HYPERLINK(...)" would run as a formula when the file is opened
     * in Excel or Sheets. A leading apostrophe makes it plain text. Negative
     * numbers ("-25.00") are left alone so they stay numbers.
     */
    private fun neutralizeFormula(field: String): String {
        val first = field.firstOrNull() ?: return field
        val risky = first in "=+@\t\r" || (first == '-' && field.toDoubleOrNull() == null)
        return if (risky) "'$field" else field
    }

    private fun saveFile(fileName: String, content: String): Uri? {
        // The UTF-8 byte order mark tells Excel the file is UTF-8, so Hebrew and
        // Russian text and currency symbols aren't garbled.
        val withBom = "\uFEFF" + content

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Android 10+: the public Downloads folder, no permission needed
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return null
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                OutputStreamWriter(stream, Charsets.UTF_8).use { it.write(withBom) }
            }
            uri
        } else {
            // Android 8–9: writing to public Downloads needs a runtime permission and
            // file:// links can't be opened by other apps, so use the app's own folder
            // (no permission needed) and share it through FileProvider.
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return null
            val file = File(dir, fileName)
            file.writeText(withBom, Charsets.UTF_8)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }
}
