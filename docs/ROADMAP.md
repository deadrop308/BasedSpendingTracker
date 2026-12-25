# CSpend: roadmap

## Now: get to production

- [ ] Build and test the budget `NOT_FOUND` fix on device (change currency on an old household group)
- [ ] Upload the latest build to internal testing, then promote to closed testing
- [ ] Set up a Google Group as the closed testing tester list, aim for 15 to 20 testers (12 must stay opted in for 14 days)
- [ ] Apply for production access after the 14 days
- [ ] Update the store description with the strengths from MISSION.md
- [ ] Decide trader status details (address and phone are shown publicly from March 2027) and add a terms of service page

## Nice before or soon after launch

- [ ] Landing page on basedspendingtracker.web.app with screenshots and a "Get it on Google Play" / "Join the beta" button (for the resume)
- [ ] Store listing translations: Spanish, Russian, Hebrew
- [ ] Show group shares in the personal Statistics screen
- [ ] Add native debug symbols to the bundle (`ndk { debugSymbolLevel = "SYMBOL_TABLE" }`)
- [ ] Turn R8 back on, tested with a signed release build (needs the crash log plus `mapping.txt` if it fails)

## Later

- [ ] Switch the one-free-group limit back on at around 1000+ users (`config/plans.freeLimitEnabled`)
- [ ] Billing products live in Play Console (monthly + yearly, 30-day trial)
- [ ] Revisit iOS when there's demand (needs a Mac, the $99/year Apple account, Sign in with Apple; Compose Multiplatform is an option)

## Not planned

- Charts or graphs
- Self-hosting the backend (Firebase is cheaper at this scale; Supabase is the easiest move if it ever matters)
