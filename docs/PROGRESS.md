# CSpend: progress

Last updated: 2026-12-25

## Current status

- Feature work is essentially done.
- Release track: internal testing on Google Play. Next step is closed testing (12+ testers for 14 days), then production access.
- App content declarations, data safety and Play App Signing are done. Play signing SHA-1/SHA-256 are in Firebase and `assetlinks.json`.

## Done

### Personal budget (offline, Room)
- Monthly budget with per-month history, category budgets, refunds/income toggle
- Recurring payments on a custom day of the month, with catch-up checks (`LastCheckManager`)
- Statistics screen, CSV export (localized headers, UTF-8 BOM for Excel)
- Personal currency with conversion from foreign currencies at today's rate
- Home screen widget with quick-add dialog

### Groups (Firebase)
- Multiple groups per user: households (monthly budgets) and trips (one timeline, can be closed)
- Create / join by invite code, link or QR code; add people without the app as guests (can claim their place later)
- Live sync, per-member balances, settle up
- Group categories, recurring payments, statistics
- "Show balances" toggle for households (off by default, with a "Check balances" button)
- Currency picker with a warning when expenses already exist
- Group share in the personal budget, per group: Off / My share (default) / Full amount I paid
- Widget quick-add to a group: "Set as default" group, choose who the expense is split between
- Account actions (sign out, delete account) only on the group list screen

### App-wide
- Languages: English, Spanish, Russian, Hebrew (full human-quality pass done)
- 6-slide onboarding tutorial
- Currency picker: your recent currencies (removable), popular, all, searchable by country
- Play icon (CS ligature), feature graphic
- App Check, server-verified Play Billing, free group limit toggle
- Privacy policy, account deletion page, join page on Firebase Hosting

## Recent fixes

- 2026-12-26: Creating a month's group budget in a transaction could throw if the connection dropped mid-way, failing the whole currency or budget change. It now reports "couldn't tell" and the merge write still saves the change.
- 2026-12-26 (audit H1): Onboarding saved the phone's currency symbol, which is a plain "$" for the Mexican, Argentine, Colombian, Chilean, Canadian, Australian and other dollars, so conversions treated it as US dollars. Onboarding now saves an unambiguous symbol ("MX$", "CA$"...). Existing budgets that say "$" on such a phone get a one-time "Confirm your currency" question (`DollarCurrencyCheck`). Groups already created in "$" keep it; their creator can change it in group settings.
- 2026-12-26 (audit H2): After 2+ days away, the personal recurring catch-up could leave out today (it compared timestamps a few milliseconds apart) and still mark today as checked, so that day's payment was never added. `LastCheckManager` now works on whole days (`LocalDate`) and marks the last day it actually processed. Unit tests in `LastCheckManagerTest`.
- 2026-12-26 (audit H3): Editing a group expense (even just the notes) dropped people who had left the group from its split, moving their share onto everyone else. The form now keeps them in the split and says so under the split selector.
- 2026-12-26 (audit H4): A household recurring payment kept being created every month "paid by" someone who had left the group or deleted their account, so the others built up debt to them. Such payments are now paused (`generateDueRecurringExpenses` skips them and doesn't pile up missed months), and the recurring list says who left and to add the payment again with a new payer. The members read now also stops safely when it comes from an empty offline cache.
- 2026-12-26 (audit H5): Delete account confirmed the user by signing in again, so picking a different Google account by mistake switched the phone to that account. It now re-authenticates the current user instead (`AuthManager.confirmCurrentAccount`), which never switches; a different account just shows "nothing was deleted". Needs a test on device (right account deletes, wrong account stays signed in as before).
- 2026-12-26 (audit H6): Invite codes could be guessed by a script (6 characters, no limit) and a leaked code could never be changed. New codes have 8 characters and are cryptographically random; old 6-character codes still work. `joinHousehold` allows 10 wrong codes per account per hour (`joinAttempts/{uid}`), and the app shows a clear message when it's hit. The creator can make a new invite code in group settings (`newInviteCode`). Needs `firebase deploy --only functions,hosting`. Testers on an older app version can't type or open 8-character codes until they update.
- 2026-12-26 (audit H7): Deleting a group category put all its expenses in one batch (fails over 500), and offline it deleted only the expenses cached on the phone, leaving the rest without a category. It now reads from the server (offline it shows "needs an internet connection" and deletes nothing) and deletes in chunks of 400 with the category last. "Clear all history" in a group had the same offline gap and got the same fix.
- 2026-12-26 (audit M6, M7): `leaveGroup` now decides "last one out" and the new owner inside one transaction, so the last two members leaving at the same moment can't leave an empty group behind. The daily subscription sweep checks each purchase token on its own, so one expired token no longer stops a user's groups from being locked. Needs `firebase deploy --only functions`.
- 2026-12-26 (audit M8): Group names longer than 60 characters failed with a technical error (rename showed the name, then it reverted). The create and rename fields now stop at 60 and show a counter near the limit.
- 2026-12-26 (audit M3): With the app kept alive in the background past midnight, recurring payments and a new month's budget waited for a restart, and screens kept last month's budget. The check now runs every time the app comes to the front (one at a time, so no duplicates), and "this month" follows the calendar (`CurrentMonth` in `util/Dates.kt`). Group maintenance re-runs on resume too.
- 2026-12-26 (audit M4): Offline with nothing cached, the group list spun forever; and when the list listener failed, it looked like "no groups", bounced open group screens and zeroed the group share in the budget and widget. A failure now keeps the last good list, and after 8 seconds without an answer the screen says it can't load the groups, with "Try again".
- 2026-12-26 (audit M5): After Android killed the app in the background, a restored group sub-screen (add expense, settings...) bounced back to the group list and lost the form, because the open group was only kept in memory. It's now kept in the ViewModel's saved state. This also clears the lint error RememberReturnType in `MainActivity`.
- 2026-12-26 (audit M2): Group actions showed raw English exception text (for example `PERMISSION_DENIED: ...`) in every language, and offline the spinner ran until the call timed out. Errors now map to translated messages (`viewmodel/UiMessages.kt`): the server sends a `reason` (`invite_not_found`, `group_full`, `group_closed`...), the app falls back to the error code, then to "Something went wrong". Server actions check the network first and say "You're offline" at once (`NetworkStatus`). The exception text only goes to the log. Also clears the lint error LocalContextGetResourceValueCall. Needs `firebase deploy --only functions` for the new reasons (older app versions still show the English text, as before).
- 2026-12-26 (audit M1): The widget's quick-add read groups, people and categories from the phone's copy, which can be days old, so an expense could go to a group the user had left (or one that was closed or paused) and silently vanish when the server refused it. Online, it now re-checks with the server in the background (a group that's gone switches to Personal with a message; people who left and deleted categories drop out), and a group expense waits up to 5 seconds for the server, showing the reason and staying open if refused. Offline it still saves at once and uploads later.
- 2026-12-26 (audit M9): Every form lost what was typed on rotation, a dark mode switch or a language change. The personal and group expense forms, both recurring forms, both category forms and the widget's quick-add now keep their fields (`rememberSaveable`, with IDs saved for picked categories, payers and who shares). The foreign currency picker keeps its currency and rate too, so an edited foreign-currency expense can't be saved with the wrong amount after a rotation.
- 2026-12-26 (audit L1, L2, L3, L10): Group data edge cases. A recurring payment or category another member just deleted no longer stops the recurring run or shows a raw error (it stays deleted). A new month's budget is created in a transaction, so it can't overwrite a limit another member set at the same moment. "That's me" makes a second pass after removing the guest, catching expenses added during the claim. A Google account without a name is stored as the part of its email before "@" (not the whole address, not the English word "Member"). Needs `firebase deploy --only functions`.
- 2026-12-26 (audit L4, L8, L9): Personal data. A failed database write (for example Undo for an expense whose category was deleted meanwhile) shows "Couldn't save that change" instead of crashing; the widget's quick-add says so and stays open. Installing an older build over a newer one no longer silently wipes personal data (the destructive downgrade fallback is gone). CSV export puts an apostrophe before notes that start like a spreadsheet formula. The CSV byte order mark is now written as `﻿`, which clears that lint error.
- 2026-12-26 (audit L5, L6, L7): Billing and widget. Tapping Subscribe when this Google account already has Plus now restores it (Play's "already owned" used to do nothing). A subscription can't follow a deleted account to a new one (the purchase is tied to the old account, and keeping a link would mean keeping data after deletion), so the delete warnings in the app and on the web page now say so. The widget's group-share total is stored in whole cents instead of a Float, so large totals keep their cents.
- 2026-12-26 (audit L13): Money in currencies without cents showed two decimals ("¥1,000.00"). `formatMoney` now uses each currency's own number of decimals (worked out once per symbol). Unit tests in `FormatMoneyTest`.
- 2026-12-26 (audit L11, L12): Months following each phone's time zone is now a recorded decision (DECISIONS.md). Lint cleanup: sign-in on a phone with no Google account shows a clear message instead of a technical error; the widget's `android:tint` false positive is marked as intended (RemoteViews can't use `app:tint`); the unused template `colors.xml` is gone. Lint now passes with no errors.
- 2026-12-25: Changing a household group's currency or monthly budget failed with `NOT_FOUND` when the group had no budget record for the current month (older groups). Budget writes now use a merge write that creates the record if needed, and failures of the existence check are logged (`HouseholdRepository.writeBudgetField`). Needs a build and test on device.
- Version code scheme changed to small steps from 2026-11-11 to stop Play's "significantly higher" warning.
- Release crash at startup traced to R8; R8 turned off (see DECISIONS.md).
- Google Sign-In "No credentials available" on Play installs: fixed by adding the Play signing key fingerprints to Firebase.

## Known issues / watch list

- R8 is off, so the release build is larger than it could be.
- `ensureBudgetExists` can fail silently (now logged under tag `HouseholdRepository`). If the log shows the "previous budget" query failing, look at the query or indexes.
- Play Console warning about native debug symbols (optional `ndk { debugSymbolLevel = "SYMBOL_TABLE" }`).
