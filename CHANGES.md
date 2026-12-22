# CSpend: review fixes

All 15 approved items, plus two small extras found while fixing them (marked **Extra**).
The database schema did not change (still version 9), so nothing migrates, and
Firestore rules and Cloud Functions are untouched, so there's nothing to redeploy.

## How to apply

Extract this zip **over** your existing `BasedSpendingTracker` folder and let it
overwrite. It deliberately leaves out `local.properties` (your SDK path),
`app/release/`, `functions/node_modules/` and the build folders, so all of those
stay as they are. No files were deleted, so overwriting is safe.

Then: **Sync Gradle → Build → Rebuild Project → Run.**

After the first build, a new `app/schemas/` folder appears. Commit it: it's
Room's record of your database layout, needed to write migrations later.

---

## Bugs

**1. Setting a category budget deleted all of its expenses.**
`CategoryDao.insertCategory` used `REPLACE`, which SQLite performs as delete +
insert, and the delete cascaded to the category's expenses and recurring
payments. Now a plain `UPDATE` query. (`data/dao/CategoryDao.kt`,
`data/repository/SpendingRepository.kt`)

**2. Widget "+" crashed on open.** The dialog is an `AppCompatActivity` but had
a non-AppCompat theme. New `Theme.BasedSpendingTracker.Translucent`.
(`res/values/themes.xml`, `AndroidManifest.xml`)

**3. Editing a refund turned it into an expense.** The form now loads the
positive amount with the refund switch on. Add and Edit now share one form
(`ui/screens/FormParts.kt`), so a fix applies to both.

**4. Personal statistics and CSV used today's budget for every month.** Now
the selected month's own budget. Totals are also summed from the expenses
themselves, so refunds count the same as on the dashboard.

**5. Wrong month labels on the 29th to 31st,** and the wrong "previous month"
when copying a budget into a new month. New `util/Dates.kt` pins the day to the
1st before any month math.
**Extra:** Russian headers said "марта 2026" ("of March"); they now say
"март 2026".

**6. Widget showed stale totals.** `MainViewModel` now refreshes the widget
after each write *finishes*, including budget, currency, category, recurring
and clear-history changes, which previously never refreshed it. The quick-add
dialog now saves, catches up recurring payments, refreshes, then closes, in
that order (no more 200 ms delay). The widget also uses `goAsync()` so Android
can't stop its update half-way.

**7. Decimal commas and CSV.** Amount fields accept "," as the decimal point
(Russian/Spanish keyboards), so "10,50" no longer saves as 1050. CSV numbers
always use a dot, fields are properly quoted, and the file starts with a UTF-8
marker so Excel shows Hebrew and Russian correctly.
**Extra:** CSV export couldn't work on Android 8–9 (it needed a storage
permission it never asked for, then shared a `file://` link Android blocks).
It now uses the app's own folder and a `FileProvider`, and the two storage
permissions are gone from the manifest.

**8. Recurring day field** could save a stale day after being cleared or set
to 45. The text field is now the only source of truth.

## Data safety

**9.** `fallbackToDestructiveMigration(true)` is replaced. Old development
schemas (1–8) are still wiped, but from version 9 on, any schema change needs a
real migration instead of silently deleting users' data. Schema export is on.

## UI/UX

**10.** Every personal screen now uses the dashboard's 16dp sides (`Dimens`).
Forms scroll and stay above the keyboard.
**11.** Negative amounts show as "-$10.00" everywhere (`ui/Format.kt`).
**12.** Default categories show translated names in Hebrew, Russian and Spanish,
including on existing installs (`ui/CategoryNames.kt`). The widget is translated
and correctly labeled ("Remaining" over the big number, "Budget: X" under it),
and tapping anywhere on its numbers opens the app. "System Default" in the
language picker is translated.
**13.** No more onboarding flash on launch. Onboarding now shows only if no
budget has ever existed, so the 1st of a new month can't trigger it either.

## Group mode

**14.** If a lookup fails while offline, monthly maintenance now skips and
retries later, instead of writing a 0 budget or regenerating an edited
recurring expense over real data.

## Build

**15.** Kotlin 2.3.20, KSP 2.3.7, `kotlinOptions` → `compilerOptions`,
constraints warning silenced, unused Vico and WorkManager dependencies removed,
keystores and `app/release/` added to `.gitignore`.

---

## Test checklist

1. **Category budget:** Categories → Set Budget on a category that has expenses → expenses are still there.
2. **Widget +:** opens the dialog, saves, widget total updates on the first try.
3. **Refund edit:** add a refund, tap Edit → amount positive, switch on → save → still a refund.
4. **Past month stats:** change this month's budget, open last month's statistics → shows last month's budget.
5. **Comma:** switch to Russian, type "10,5" in an amount → saves 10.50.
6. **Negative format:** overspend → "-$X.XX" on dashboard and widget.
7. **Hebrew:** default categories in Hebrew; widget text in Hebrew (on Android 13+).
8. **CSV:** export, open in Excel/Sheets → columns line up, non-English text readable.
9. **Forms:** open Add Expense with the keyboard up → you can scroll to Save.

## Before your next Play Store release

Bump `versionCode` in `app/build.gradle.kts` (currently 1).
