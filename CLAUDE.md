# CSpend: notes for Claude

CSpend is an Android spending tracker by Vlad (GitHub: deadrop308). Personal budgeting works offline and is always free. Shared groups (households and trips) sync through Firebase.

Read these before larger work:
- `docs/MISSION.md`: what the app is for, who it's for, design principles
- `docs/PROGRESS.md`: what's done, current release status, known issues
- `docs/ROADMAP.md`: what's next, launch checklist, ideas on hold
- `docs/DECISIONS.md`: why things are the way they are (read before "fixing" something that looks odd)

Update `docs/PROGRESS.md` (and `ROADMAP.md` / `DECISIONS.md` when relevant) as part of any change that finishes a feature, fixes a notable bug, or changes a decision.

## Project facts

- Package / applicationId: `com.vlad.basedspendingtracker` (app name is CSpend; the old name was Based Spending Tracker, never rename the package)
- Kotlin, Jetpack Compose, Room (database version 10), MVVM
- minSdk 26, targetSdk 36
- Firebase project `basedspendingtracker`: Auth (Google Sign-In via Credential Manager), Firestore, Cloud Functions v2 in `europe-west1` (TypeScript, `functions/src`), Hosting at `basedspendingtracker.web.app` (`hosting/public`), App Check (Play Integrity in release, debug provider in debug)
- Play Billing 9.x with server-side verification (`functions/src/billing.ts`)
- Exchange rates: ExchangeRate-API open endpoint (`https://open.er-api.com/v6/latest/USD`), cached 12h, attribution link required in the UI

## Layout

```
app/src/main/java/com/vlad/basedspendingtracker/
  data/            Room entities, DAOs, repository, CSV export, LastCheckManager
  data/household/  Firestore models, HouseholdRepository, GroupShares (group share in personal budget)
  data/rates/      ExchangeRates, CurrencyCodes, RecentCurrencies
  data/billing/    BillingManager
  ui/screens/      personal screens; ui/screens/household/ group screens
  ui/components/   shared Compose pieces (currency picker, QR, ManageComponents...)
  viewmodel/       MainViewModel (personal), HouseholdViewModel (groups)
  AddExpenseDialogActivity.kt  widget quick-add dialog
  BudgetWidgetProvider.kt      home screen widget
functions/src/     createHousehold, joinHousehold, newInviteCode, leaveHousehold, setHouseholdClosed,
                   claimGuest, deleteAccount, verifyPurchase, onPlayNotification,
                   sweepExpiredSubscriptions
firestore.rules    security rules (deploy with `firebase deploy --only firestore:rules`)
hosting/public/    privacy, delete-account, join page, .well-known/assetlinks.json
play_store/        store icon and feature graphic
```

Firestore: `households/{id}` with subcollections `members`, `categories`, `expenses`, `recurring`, `budgets/{yyyy_MM}`.

## Rules for changes

- **Keep it simple, friendly and efficient.** No charts or graphs. New features must not slow down screens, add listeners per item, or add server reads on hot paths.
- **Firestore cost matters.** Prefer cache-first reads, one listener per screen/month, non-blocking writes (`runWrite` in `HouseholdViewModel`). Use merge writes (`SetOptions.merge()`) instead of `update()` when a document might not exist yet.
- **Security rules must match writes.** If a write adds a field to `households/{id}`, add it to the `hasOnly([...])` list in `firestore.rules` and remind Vlad to redeploy rules.
- **Strings:** every user-facing string lives in `strings.xml` in all five folders: `values` (English), `values-es` (neutral Latin American Spanish, tú), `values-ru` (formal вы, «» quotes, gender-neutral phrasing), `values-he` and `values-iw` (Hebrew; the two files must stay identical, Android needs `iw`). Every folder must have the same keys, no duplicates. Write natural, human wording, never literal machine translation.
- **No long em dashes (—)** in user-facing text or docs written for Vlad.
- **Money formatting** goes through `ui/Format.kt` (`formatMoney`), dates through `util/Dates.kt`.
- **R8 is off on purpose** (see DECISIONS.md). Don't turn it on without a plan to test a signed release build.
- **Version code** is computed in `app/build.gradle.kts` from the build time. Don't hardcode it.

## Never commit

`*.jks`, `*.keystore`, `local.properties`, `google-services.json`, `app/release/`, `.env`. These are in `.gitignore`; keep it that way. Never print keystore passwords. SHA-1/SHA-256 fingerprints are fine to share.

## Build and deploy

- App: open in Android Studio, Sync Gradle, Build. Release: Build → Generate Signed App Bundle (upload key), upload the `.aab` to Play Console.
- Functions: `cd functions && npm install && npm run build && firebase deploy --only functions`
- Rules / hosting: `firebase deploy --only firestore:rules` / `firebase deploy --only hosting`
