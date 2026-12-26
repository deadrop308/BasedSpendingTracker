import { onCall, HttpsError } from "firebase-functions/v2/https";
import { FieldValue } from "firebase-admin/firestore";
import { getAuth } from "firebase-admin/auth";
import { randomInt } from "node:crypto";
import {
  db, callableOptions, MAX_GROUPS_PER_USER, MAX_MEMBERS_PER_GROUP, FREE_OPEN_GROUPS,
  requireUid, freeLimitError, planConfig,
} from "./shared";
import { applyEntitlement, isPremium, openGroupsCreatedBy } from "./entitlement";

const TYPES = ["household", "trip"];

// No 0/O/1/I so codes are easy to read aloud. Must match the app's validation.
const INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
// New codes have 8 characters (32^8, about a trillion). Groups created before
// still have 6, and those keep working.
const INVITE_LENGTH = 8;
const INVITE_CODE_FORMAT = /^([A-Z0-9]{6}|[A-Z0-9]{8})$/;

// Guessing guard: an account can try this many wrong codes per hour
const MAX_FAILED_JOINS = 10;
const FAILED_JOIN_WINDOW_MS = 60 * 60 * 1000;

// Stored in English and translated on display by the app (ui/CategoryNames.kt)
const HOUSEHOLD_CATEGORIES: [string, string][] = [
  ["House", "home"],
  ["Healthcare", "medical_services"],
  ["Groceries", "shopping_cart"],
  ["Hobbies", "sports_esports"],
  ["Bars & Restaurants", "restaurant"],
  ["Entertainment", "movie"],
];
const TRIP_CATEGORIES: [string, string][] = [
  ["Food & Drinks", "restaurant"],
  ["Transport", "directions_car"],
  ["Lodging", "hotel"],
  ["Activities", "local_activity"],
  ["Groceries", "shopping_cart"],
  ["Other", "category"],
];

/**
 * The name other members see. A Google account without a name falls back to
 * the part of the email before "@": never the whole address, and never a fixed
 * English word. Must match HouseholdRepository.displayName in the app.
 */
async function displayNameOf(uid: string): Promise<string> {
  const user = await getAuth().getUser(uid);
  return user.displayName || (user.email ?? "").split("@")[0] || "";
}

async function uniqueInviteCode(): Promise<string> {
  for (let attempt = 0; attempt < 5; attempt++) {
    let code = "";
    for (let i = 0; i < INVITE_LENGTH; i++) {
      // Cryptographically random: Math.random() can be predicted
      code += INVITE_ALPHABET[randomInt(INVITE_ALPHABET.length)];
    }
    const clash = await db.collection("households").where("inviteCode", "==", code).limit(1).get();
    if (clash.empty) return code;
  }
  throw new HttpsError("internal", "Couldn't create an invite code. Please try again.");
}

/**
 * joinAttempts/{uid}: { windowStart, failures }. Server only (no rule allows
 * the app to read or write it). Wrong codes are counted per account, so a
 * script can't try codes until one hits.
 */
function joinAttemptsRef(uid: string) {
  return db.collection("joinAttempts").doc(uid);
}

async function refuseIfTooManyFailedJoins(uid: string): Promise<void> {
  const data = (await joinAttemptsRef(uid).get()).data();
  if (!data) return;
  const inWindow = Date.now() - Number(data.windowStart ?? 0) < FAILED_JOIN_WINDOW_MS;
  if (inWindow && Number(data.failures ?? 0) >= MAX_FAILED_JOINS) {
    throw new HttpsError(
      "resource-exhausted",
      "Too many wrong invite codes. Please try again in an hour.",
      { reason: "too_many_attempts" }
    );
  }
}

async function recordFailedJoin(uid: string): Promise<void> {
  const ref = joinAttemptsRef(uid);
  await db.runTransaction(async (tx) => {
    const data = (await tx.get(ref)).data();
    const now = Date.now();
    if (!data || now - Number(data.windowStart ?? 0) >= FAILED_JOIN_WINDOW_MS) {
      tx.set(ref, { windowStart: now, failures: 1 });
    } else {
      tx.update(ref, { failures: FieldValue.increment(1) });
    }
  });
}

/**
 * Creates a group with the caller as its only member, plus default categories
 * and (for households) this month's budget.
 *
 * Runs on the server because the free plan allows FREE_OPEN_GROUPS open groups
 * per creator, and security rules can't count documents.
 *
 * data: { name, currencySymbol, type: "household" | "trip", year, month }
 * year/month come from the phone so the first budget uses the user's local month.
 */
export const createHousehold = onCall(callableOptions, async (request) => {
  const uid = requireUid(request);

  const name = String(request.data?.name ?? "").trim();
  const currencySymbol = String(request.data?.currencySymbol ?? "$").trim() || "$";
  const type = String(request.data?.type ?? "household");
  const year = Number(request.data?.year);
  const month = Number(request.data?.month);

  if (name.length === 0 || name.length > 60) {
    throw new HttpsError("invalid-argument", "Group name must be 1 to 60 characters.");
  }
  if (currencySymbol.length > 8) {
    throw new HttpsError("invalid-argument", "Invalid currency.");
  }
  if (!TYPES.includes(type)) {
    throw new HttpsError("invalid-argument", "Invalid group type.");
  }
  if (!Number.isInteger(year) || !Number.isInteger(month) || month < 1 || month > 12) {
    throw new HttpsError("invalid-argument", "Invalid month.");
  }

  const [premium, owned, memberships, config] = await Promise.all([
    isPremium(uid),
    openGroupsCreatedBy(uid),
    db.collection("households").where("memberIds", "array-contains", uid).count().get(),
    planConfig(),
  ]);
  if (config.freeLimitEnabled && !premium && owned.length >= FREE_OPEN_GROUPS) throw freeLimitError();
  if (memberships.data().count >= MAX_GROUPS_PER_USER) {
    throw new HttpsError(
      "resource-exhausted",
      `You can be in up to ${MAX_GROUPS_PER_USER} groups. Leave one to create another.`,
      { reason: "too_many_groups", limit: MAX_GROUPS_PER_USER }
    );
  }

  const [inviteCode, displayName] = await Promise.all([uniqueInviteCode(), displayNameOf(uid)]);
  const now = Date.now();
  const ref = db.collection("households").doc();
  const batch = db.batch();

  batch.set(ref, {
    name,
    inviteCode,
    memberIds: [uid],
    createdBy: uid,
    createdAt: now,
    type,
    currencySymbol,
    archived: false,
    archivedAt: 0,
    locked: false,
  });
  batch.set(ref.collection("members").doc(uid), { displayName, joinedAt: now });

  const categories = type === "trip" ? TRIP_CATEGORIES : HOUSEHOLD_CATEGORIES;
  for (const [categoryName, iconName] of categories) {
    batch.set(ref.collection("categories").doc(), {
      name: categoryName,
      iconName,
      monthlyBudget: null,
      custom: false,
    });
  }

  // Trips have no monthly budget; their currency is on the group itself
  if (type === "household") {
    const budgetId = `${String(year).padStart(4, "0")}_${String(month).padStart(2, "0")}`;
    batch.set(ref.collection("budgets").doc(budgetId), {
      month,
      year,
      monthlyLimit: 0,
      currencySymbol,
    });
  }

  await batch.commit();
  // Re-checks the creator's other groups too, so flipping config/plans in the
  // console takes effect for them on their next create (e.g. unpauses groups
  // once the limit is switched off)
  await applyEntitlement(uid);
  return { householdId: ref.id };
});

/**
 * Closes a group (read-only for everyone) or reopens it. Creator only.
 * Reopening counts against the free limit like creating does. Closing frees a
 * slot, so a free user's other group that was locked becomes usable again.
 *
 * data: { householdId, closed: boolean }
 */
export const setHouseholdClosed = onCall(callableOptions, async (request) => {
  const uid = requireUid(request);
  const householdId = String(request.data?.householdId ?? "");
  const closed = request.data?.closed === true;
  if (!householdId) throw new HttpsError("invalid-argument", "Missing householdId.");

  const ref = db.collection("households").doc(householdId);
  const snap = await ref.get();
  if (!snap.exists) throw new HttpsError("not-found", "That group no longer exists.", { reason: "group_gone" });
  if (snap.data()?.createdBy !== uid) {
    throw new HttpsError("permission-denied", "Only the group's creator can close or reopen it.");
  }

  if (!closed && snap.data()?.archived === true) {
    const [premium, owned, config] = await Promise.all([isPremium(uid), openGroupsCreatedBy(uid), planConfig()]);
    if (config.freeLimitEnabled && !premium && owned.length >= FREE_OPEN_GROUPS) throw freeLimitError();
  }

  await ref.update({
    archived: closed,
    archivedAt: closed ? Date.now() : 0,
    // A closed group is read-only anyway; applyEntitlement sets this for open ones
    locked: false,
  });
  await applyEntitlement(uid);
  return { closed };
});

/**
 * Joins the caller to the group matching the invite code.
 * This is the only path that can add a UID to memberIds. Joining is always free.
 */
export const joinHousehold = onCall(callableOptions, async (request) => {
  const uid = requireUid(request);

  const code = String(request.data?.inviteCode ?? "").trim().toUpperCase();
  if (!INVITE_CODE_FORMAT.test(code)) {
    throw new HttpsError("invalid-argument", "Invite code must be 6 or 8 characters.");
  }

  await refuseIfTooManyFailedJoins(uid);

  const target = await db.collection("households").where("inviteCode", "==", code).limit(1).get();
  if (target.empty) {
    await recordFailedJoin(uid);
    throw new HttpsError("not-found", "No group found with that invite code.", { reason: "invite_not_found" });
  }
  const householdRef = target.docs[0].ref;

  // Already a member: idempotent success (e.g. the user tapped Join twice)
  const memberIdsNow: string[] = target.docs[0].data().memberIds ?? [];
  if (memberIdsNow.includes(uid)) {
    return { householdId: householdRef.id };
  }

  const myGroups = await db.collection("households").where("memberIds", "array-contains", uid).count().get();
  if (myGroups.data().count >= MAX_GROUPS_PER_USER) {
    throw new HttpsError(
      "resource-exhausted",
      `You can be in up to ${MAX_GROUPS_PER_USER} groups. Leave one to join another.`,
      { reason: "too_many_groups", limit: MAX_GROUPS_PER_USER }
    );
  }

  const displayName = await displayNameOf(uid);

  await db.runTransaction(async (tx) => {
    // Re-read inside the transaction so two people joining at once can't
    // push the group past the member limit
    const fresh = await tx.get(householdRef);
    if (!fresh.exists) {
      throw new HttpsError("not-found", "That group no longer exists.", { reason: "group_gone" });
    }
    const memberIds: string[] = fresh.data()?.memberIds ?? [];
    if (memberIds.includes(uid)) return;
    if (fresh.data()?.archived === true) {
      throw new HttpsError("failed-precondition", "This group has been closed.", { reason: "group_closed" });
    }
    if (memberIds.length >= MAX_MEMBERS_PER_GROUP) {
      throw new HttpsError("resource-exhausted", `This group is full (${MAX_MEMBERS_PER_GROUP} members).`,
        { reason: "group_full", limit: MAX_MEMBERS_PER_GROUP });
    }
    tx.update(householdRef, { memberIds: FieldValue.arrayUnion(uid) });
    tx.set(householdRef.collection("members").doc(uid), { displayName, joinedAt: Date.now() }, { merge: true });
  });

  return { householdId: householdRef.id };
});

/**
 * Gives a group a new invite code, for when the old one was shared too widely.
 * The old code and link stop working; people already in the group stay.
 * Creator only, like closing the group.
 *
 * data: { householdId }
 */
export const newInviteCode = onCall(callableOptions, async (request) => {
  const uid = requireUid(request);
  const householdId = String(request.data?.householdId ?? "");
  if (!householdId) throw new HttpsError("invalid-argument", "Missing householdId.");

  const ref = db.collection("households").doc(householdId);
  const snap = await ref.get();
  if (!snap.exists) throw new HttpsError("not-found", "That group no longer exists.", { reason: "group_gone" });
  if (snap.data()?.createdBy !== uid) {
    throw new HttpsError("permission-denied", "Only the group's creator can change the invite code.");
  }
  if (snap.data()?.archived === true) {
    throw new HttpsError("failed-precondition", "This group has been closed.", { reason: "group_closed" });
  }

  const inviteCode = await uniqueInviteCode();
  await ref.update({ inviteCode });
  return { inviteCode };
});

/**
 * Removes [uid] from a group.
 *
 * - Last member out: the group and everything in it is deleted.
 * - The creator leaving: ownership passes to the member who joined earliest,
 *   so the group's plan follows someone who is still in it.
 */
export async function leaveGroup(
  uid: string,
  householdId: string
): Promise<{ left: boolean; deleted: boolean }> {
  const householdRef = db.collection("households").doc(householdId);

  // Everything is decided inside one transaction: if the last two members
  // leave at the same moment, one of the two runs is retried with fresh data
  // and sees it's the last one out, so no group is left with nobody in it.
  const outcome = await db.runTransaction(async (tx) => {
    const snap = await tx.get(householdRef);
    const memberIds: string[] = snap.data()?.memberIds ?? [];
    if (!snap.exists || !memberIds.includes(uid)) {
      // Not a member (or already gone): nothing to do
      return { left: false, lastOut: false, wasCreator: false, newOwner: null as string | null };
    }
    const wasCreator = snap.data()?.createdBy === uid;
    const others = memberIds.filter((id) => id !== uid);

    let newOwner: string | null = null;
    if (wasCreator && others.length > 0) {
      // The member who joined earliest takes over
      const members = await tx.get(householdRef.collection("members").orderBy("joinedAt"));
      newOwner = members.docs.map((d) => d.id).find((id) => others.includes(id)) ?? others[0];
    }

    const update: Record<string, unknown> = { memberIds: FieldValue.arrayRemove(uid) };
    if (newOwner) update.createdBy = newOwner;
    tx.update(householdRef, update);
    tx.delete(householdRef.collection("members").doc(uid));
    return { left: true, lastOut: others.length === 0, wasCreator, newOwner };
  });

  if (!outcome.left) return { left: false, deleted: false };

  if (outcome.lastOut) {
    // Last one out turns off the lights. Done after the transaction (a recursive
    // delete can't run inside one); the group is already empty, so nobody else
    // can be affected by it.
    await db.recursiveDelete(householdRef);
    if (outcome.wasCreator) await applyEntitlement(uid);
    return { left: true, deleted: true };
  }

  if (outcome.newOwner) {
    // The group now counts toward the new owner's plan, and no longer the old one's
    await Promise.all([applyEntitlement(outcome.newOwner), applyEntitlement(uid)]);
  }

  return { left: true, deleted: false };
}

/** Removes the caller from the group given by data.householdId. See [leaveGroup]. */
export const leaveHousehold = onCall(callableOptions, async (request) => {
  const uid = requireUid(request);
  const householdId = String(request.data?.householdId ?? "");
  if (!householdId) throw new HttpsError("invalid-argument", "Missing householdId.");
  return leaveGroup(uid, householdId);
});

/**
 * "That's me": merges a guest (someone added by name before they had the app)
 * into the caller, now that they've joined. Everything the guest paid, shared
 * or received becomes the caller's, and the guest disappears.
 *
 * data: { householdId, guestId }
 */
export const claimGuest = onCall(callableOptions, async (request) => {
  const uid = requireUid(request);
  const householdId = String(request.data?.householdId ?? "");
  const guestId = String(request.data?.guestId ?? "");
  if (!householdId || !/^g_[A-Za-z0-9]+$/.test(guestId)) {
    throw new HttpsError("invalid-argument", "Missing group or guest.");
  }

  const group = db.collection("households").doc(householdId);
  const [groupSnap, guestSnap, meSnap] = await Promise.all([
    group.get(),
    group.collection("members").doc(guestId).get(),
    group.collection("members").doc(uid).get(),
  ]);
  const memberIds: string[] = groupSnap.data()?.memberIds ?? [];
  if (!groupSnap.exists || !memberIds.includes(uid)) {
    throw new HttpsError("permission-denied", "You're not in this group.");
  }
  if (groupSnap.data()?.archived === true || groupSnap.data()?.locked === true) {
    throw new HttpsError("failed-precondition", "This group is read-only.", { reason: "group_closed" });
  }
  if (!guestSnap.exists || guestSnap.data()?.guest !== true) {
    throw new HttpsError("not-found", "That person is no longer in the group.", { reason: "guest_gone" });
  }
  const myName = String(meSnap.data()?.displayName ?? "");

  let merged = await moveGuestEntries(group, guestId, uid, myName);
  await group.collection("members").doc(guestId).delete();
  // Someone may have added an expense with the guest while the first pass ran.
  // Once the guest is gone nobody can pick them any more, so one more pass
  // catches those, instead of leaving them on a person who no longer exists.
  merged += await moveGuestEntries(group, guestId, uid, myName);
  return { merged };
});

/** Moves everything [guestId] paid, received or shared over to [uid]. Returns how many entries changed. */
async function moveGuestEntries(
  group: FirebaseFirestore.DocumentReference,
  guestId: string,
  uid: string,
  myName: string
): Promise<number> {
  const expenses = group.collection("expenses");
  const recurring = group.collection("recurring");
  const [paid, received, shared, recurringPaid] = await Promise.all([
    expenses.where("paidBy", "==", guestId).get(),
    expenses.where("transferTo", "==", guestId).get(),
    expenses.where("splitWith", "array-contains", guestId).get(),
    recurring.where("paidBy", "==", guestId).get(),
  ]);

  // Collect every change per document first, so a doc touched twice (paid by
  // the guest and shared with them) gets one combined update
  const changes = new Map<string, { ref: FirebaseFirestore.DocumentReference; data: Record<string, unknown> }>();
  const change = (ref: FirebaseFirestore.DocumentReference, data: Record<string, unknown>) => {
    const entry = changes.get(ref.path) ?? { ref, data: {} };
    Object.assign(entry.data, data);
    changes.set(ref.path, entry);
  };
  paid.docs.forEach((d) => change(d.ref, { paidBy: uid, paidByName: myName }));
  recurringPaid.docs.forEach((d) => change(d.ref, { paidBy: uid, paidByName: myName }));
  received.docs.forEach((d) => change(d.ref, { transferTo: uid, transferToName: myName }));
  shared.docs.forEach((d) => {
    const list: string[] = d.data().splitWith ?? [];
    // The guest was this person all along: one share, not two
    const merged = Array.from(new Set(list.map((id) => (id === guestId ? uid : id))));
    change(d.ref, { splitWith: merged });
  });

  const all = Array.from(changes.values());
  for (let i = 0; i < all.length; i += 450) {
    const batch = db.batch();
    for (const { ref, data } of all.slice(i, i + 450)) batch.update(ref, data);
    await batch.commit();
  }
  return all.length;
}
