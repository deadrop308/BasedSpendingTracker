# CSpend — Household Feature, Phase 1 Setup

Phase 1 = plumbing only. No UI yet. After this the app should build, and you'll
have a working auth + Firestore + Cloud Functions foundation for Phase 2 (screens).

---

## 1. Drop the files into your project

Every file in this zip is at its correct path relative to the project root.
Extract over `BasedSpendingTracker/` and let it overwrite.

| File | Action |
|---|---|
| `gradle/libs.versions.toml` | **Replaces** yours (adds Firebase + Credential Manager entries) |
| `build.gradle.kts` (root) | **Replaces** yours (adds google-services plugin) |
| `app/build.gradle.kts` | **Replaces** yours (adds Firebase deps) |
| `app/src/main/java/.../data/auth/AuthManager.kt` | New |
| `app/src/main/java/.../data/household/HouseholdModels.kt` | New |
| `app/src/main/java/.../data/household/HouseholdRepository.kt` | New |
| `app/src/main/java/.../viewmodel/HouseholdViewModel.kt` | New |
| `firestore.rules` | New — project root, deployed via CLI |
| `functions/src/index.ts` | New — see step 4 |

Nothing existing in your Kotlin code changes in this phase. `MainActivity`,
`DashboardScreen`, etc. are untouched until Phase 2.

---

## 2. Firebase console (if not already done)

You need `app/google-services.json` before the build will pass — it wasn't in the zip.

1. console.firebase.google.com → Add project
2. Add Android app, package name **exactly** `com.vlad.basedspendingtracker`
3. Add SHA-1 fingerprints. In Android Studio terminal:
   ```
   ./gradlew signingReport
   ```
   Add the **debug** SHA-1 now. Add your **release keystore** SHA-1 before shipping,
   or Google Sign-In will work in debug builds and silently fail in production.
4. Download `google-services.json` → place in `app/` (inside the module, not the root)
5. Build → Authentication → Sign-in method → enable **Google**, set a support email
6. Build → Firestore Database → Create → **production mode** → region `europe-west1`

   Region is permanent. `europe-west1` is also hardcoded as the Functions region in
   `HouseholdRepository.FUNCTIONS_REGION` and `functions/src/index.ts` — keep them
   matched if you pick something else.

---

## 3. Sync Gradle

Sync. If any version in `libs.versions.toml` is rejected as not found, bump it to
whatever's current — these are the latest I'm confident exist, not necessarily the
newest available. The Firebase BOM in particular moves fast.

Expected result: clean build, no behavior change yet.

---

## 4. Deploy security rules and Cloud Functions

You said you already use Blaze, so you likely have the Firebase CLI. From the project root:

```bash
firebase login
firebase init
```

In the init wizard:
- Select **Firestore** and **Functions**
- Pick the project you just created
- Firestore rules file: accept default `firestore.rules` — it'll ask to overwrite;
  say **no** (keep the one from this zip)
- Functions language: **TypeScript**
- ESLint: your call (no is faster)
- Install dependencies: **yes**

Then replace the generated `functions/src/index.ts` with the one from this zip, and:

```bash
cd functions && npm run build && cd ..
firebase deploy --only firestore:rules,functions
```

First functions deploy takes a few minutes (it enables APIs). Watch for a green
✔ on both `joinHousehold` and `leaveHousehold`.

---

## 5. Sanity check before Phase 2

Nothing in the UI calls any of this yet, so there's nothing to tap. But you can
confirm the foundation compiles and deploys:

- [ ] Gradle sync clean
- [ ] App builds and launches exactly as before
- [ ] `firebase deploy` reports success for rules + both functions
- [ ] Firebase console → Functions tab shows `joinHousehold` and `leaveHousehold`

Once that's green, say so and I'll deliver Phase 2: the screens, the dashboard
button, MainActivity wiring, and strings for all four languages.

---

## Design notes worth knowing

**Who "paid" for a recurring expense?** The person who created the recurring
payment. Each generated expense carries their UID/name. If you'd rather have a
"paid by" picker on the recurring form, that's a small Phase 2 addition.

**One household per user.** Enforced by the join function. Simplifies the UI a lot.
If you later want multiple households, the data model already supports it — only
`observeMyHousehold` (limit 1) and the function's precondition check would change.

**Recurring generation runs client-side.** Whichever device opens the app first
generates that month's expenses. Deterministic doc IDs + `lastGenerated` make this
safe across two phones. If nobody opens the app for a whole month, the next open
catches up every missed month.

**Offline.** Firestore caches locally by default. Adding an expense with no signal
works instantly and syncs later. Creating/joining a household needs a connection
(join calls a Cloud Function).
