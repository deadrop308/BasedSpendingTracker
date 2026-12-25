# CSpend: mission

## What it is

A simple spending tracker for Android. You set a monthly budget, log what you spend, and see what's left. When you share costs with other people, a partner at home or friends on a trip, you track them together in a group and see who owes whom.

## Who it's for

- People who want to know "how much do I have left this month" without learning a finance app.
- Couples and flatmates sharing a household budget.
- Friends on a trip or a one-off activity who need to split costs, then close the group when it's over.

## Principles

1. **Simple, friendly, efficient.** Every screen should be obvious on first use. No charts or graphs. Fewer taps beats more options.
2. **Personal tracking is always free and works offline.** No account needed for it.
3. **Groups are fair to everyone.** Anyone can join a group for free. Balances are clear; settling up is one tap.
4. **Fast and cheap to run.** Features must not slow the app down or drive up Firebase costs. Cache first, write in the background.
5. **Feels native in every language.** English, Spanish, Russian and Hebrew should read like they were written by a person, not translated by a machine.

## Business model

- Personal mode: free forever.
- Groups: every signed-in user can create one group for free. A subscription (monthly or yearly, 30-day free trial) unlocks more groups. Joining is always free.
- The one-free-group limit is currently switched off (`config/plans.freeLimitEnabled`) until CSpend has around 1000+ users.

## Why CSpend over Splitwise (for the store listing)

Splitwise's free tier caps new expenses at about 4 a day, shows ads, and keeps currency conversion for Pro. CSpend has:
- Unlimited expenses, no ads
- Free currency conversion at today's rate
- Offline personal budget tracking alongside groups

Suggested listing line: "No daily limits, no ads, currency conversion included."

## Goals

- Ship to production on Google Play and keep it stable.
- A Play Store link Vlad can put on his resume.
- Grow to thousands of users while Firebase stays within free or near-free usage.
