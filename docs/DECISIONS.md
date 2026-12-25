# CSpend: decisions

Short records of why things are the way they are. Add new ones at the top.

### 2026-12-25: Budget writes use merge, not update
`update()` throws `NOT_FOUND` when this month's `budgets/{yyyy_MM}` document doesn't exist yet (older groups, or a failed existence check). `set(..., SetOptions.merge())` creates it when missing and only touches the given field otherwise.

### Group share in the personal budget is calculated live
A group's expenses count toward the personal budget as either "My share" (default) or "Full amount I paid", chosen per group. Settlements are never counted. Logging settlements as personal expenses was considered and rejected: it double counts or under counts (example: €60 dinner and €90 hotel split three ways is a €50 share, whoever paid). "Full amount I paid" exists for people who prefer to log paybacks manually.

### Version code from build time
`261_111_200 + tens of minutes since 2026-11-11 10:00 UTC`, computed in `app/build.gradle.kts`. Earlier date-based codes went up to 261111103. Small steps avoid Play's "version code significantly higher" warning, and every build gets a new code automatically.

### R8 is off
The minified release crashed at startup (Firebase not initialized in `CSpendApplication.onCreate`). A `res/raw/keep.xml` for the Firebase config strings didn't fix it. R8 was turned off and the app works. To revisit: a crash log from a signed minified build plus its `mapping.txt`. The `com.pairip` frames in Play builds are Play's automatic protection, not the cause.

### ExchangeRate-API open endpoint for rates
Free, no key, daily updates. One USD-based table, cached 12 hours, cross rates computed locally. Requires the "Rates By Exchange Rate API" attribution link. Ambiguous symbols are stored with a prefix (for example CNY is "CN¥"). BGN removed (Bulgaria uses the euro).

### Balances hidden by default in households
Couples rarely want "who owes whom" in their face. Households have a "Show balances" switch (off by default) and a "Check balances" button. Trips always show balances.

### Firebase, not self-hosting
Firestore's offline-first live sync is what makes groups feel instant. Rebuilding it on a VPS is weeks of work and costs money from day one. Firebase stays within free or near-free usage at the expected scale.

### One free group per user, limit paused
Every signed-in user can create one group free; more need a subscription. Joining is always free. The limit is off (`config/plans.freeLimitEnabled`) until around 1000+ users.

### iOS deferred
Similar apps price the same on both stores, but an iOS version needs a Mac, the yearly Apple fee and Sign in with Apple. Not worth it before Android has traction.

### Hebrew strings in both values-he and values-iw
Some Android versions only resolve the legacy `iw` code. Both files must stay identical.
