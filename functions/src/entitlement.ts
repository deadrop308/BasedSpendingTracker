import { db, FREE_OPEN_GROUPS, planConfig } from "./shared";

/**
 * users/{uid}: written only by these functions, readable by that user.
 *   premium        true while a CSpend Plus subscription is active
 *   premiumUntil   epoch millis when the current paid (or trial) period ends
 */
export async function isPremium(uid: string): Promise<boolean> {
  const snap = await db.collection("users").doc(uid).get();
  const data = snap.data();
  return data?.premium === true && Number(data?.premiumUntil ?? 0) > Date.now();
}

interface OwnedGroup {
  id: string;
  createdAt: number;
  locked: boolean;
}

/** Open (not closed) groups this user created, oldest first. */
export async function openGroupsCreatedBy(uid: string): Promise<OwnedGroup[]> {
  // Single-field filter, so no composite index is needed; closed groups are
  // filtered here instead.
  const snap = await db.collection("households").where("createdBy", "==", uid).get();
  return snap.docs
    .filter((d) => d.data().archived !== true)
    .map((d) => ({
      id: d.id,
      createdAt: Number(d.data().createdAt ?? 0),
      locked: d.data().locked === true,
    }))
    .sort((a, b) => a.createdAt - b.createdAt);
}

/**
 * Makes each group's `locked` flag match its creator's plan.
 *
 * With CSpend Plus, nothing is locked. Without it, the creator's oldest open
 * group(s) stay usable (FREE_OPEN_GROUPS of them) and the rest become read-only
 * until they subscribe again or close a group. The oldest is kept because that's
 * usually the household people rely on every day.
 *
 * Safe to call any time: it only writes groups whose flag actually changes.
 */
export async function applyEntitlement(uid: string): Promise<void> {
  const [premium, groups, config] = await Promise.all([isPremium(uid), openGroupsCreatedBy(uid), planConfig()]);
  const batch = db.batch();
  let changes = 0;
  groups.forEach((group, index) => {
    // With the limit switched off, nothing is ever paused. With it on, groups
    // created before it was switched on are grandfathered and never pause.
    const shouldLock = config.freeLimitEnabled && !premium && index >= FREE_OPEN_GROUPS &&
      group.createdAt >= config.freeLimitSince;
    if (group.locked !== shouldLock) {
      batch.update(db.collection("households").doc(group.id), { locked: shouldLock });
      changes++;
    }
  });
  if (changes > 0) await batch.commit();
}
