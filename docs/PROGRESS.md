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

- 2026-12-25: Changing a household group's currency or monthly budget failed with `NOT_FOUND` when the group had no budget record for the current month (older groups). Budget writes now use a merge write that creates the record if needed, and failures of the existence check are logged (`HouseholdRepository.writeBudgetField`). Needs a build and test on device.
- Version code scheme changed to small steps from 2026-11-11 to stop Play's "significantly higher" warning.
- Release crash at startup traced to R8; R8 turned off (see DECISIONS.md).
- Google Sign-In "No credentials available" on Play installs: fixed by adding the Play signing key fingerprints to Firebase.

## Known issues / watch list

- R8 is off, so the release build is larger than it could be.
- `ensureBudgetExists` can fail silently (now logged under tag `HouseholdRepository`). If the log shows the "previous budget" query failing, look at the query or indexes.
- Play Console warning about native debug symbols (optional `ndk { debugSymbolLevel = "SYMBOL_TABLE" }`).
