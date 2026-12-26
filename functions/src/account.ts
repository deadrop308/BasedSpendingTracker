import { onCall, HttpsError } from "firebase-functions/v2/https";
import { getAuth } from "firebase-admin/auth";
import { logger } from "firebase-functions";
import { db, REGION, requireUid } from "./shared";
import { leaveGroup } from "./groups";

// Deleting an account needs a fresh sign-in, so a phone left unlocked (or an
// old session) can't wipe someone's account
const MAX_SIGN_IN_AGE_SECONDS = 10 * 60;

/**
 * Deletes the caller's CSpend account. Used by the app (Settings → Delete
 * account) and by the web page at /delete-account.
 *
 * 1. Leaves every group. Groups where they were the last member are deleted
 *    with everything in them. In groups that continue, ownership passes on,
 *    and their name is removed from the entries they added: other members'
 *    balances still depend on those amounts, so the entries stay, shown as
 *    "Former member".
 * 2. Deletes their CSpend Plus record and purchase links.
 * 3. Deletes their sign-in account.
 *
 * It does not cancel a Google Play subscription: only the user can, in Google
 * Play. The app and web page say so before deleting.
 *
 * Personal (offline) data lives only on the phone and isn't touched here.
 */
export const deleteAccount = onCall({ region: REGION, timeoutSeconds: 300 }, async (request) => {
  const uid = requireUid(request);

  const authTime = Number(request.auth?.token?.auth_time ?? 0);
  if (Date.now() / 1000 - authTime > MAX_SIGN_IN_AGE_SECONDS) {
    throw new HttpsError(
      "failed-precondition",
      "Please sign in again to confirm it's you.",
      { reason: "recent_login_required" }
    );
  }

  const groups = await db.collection("households").where("memberIds", "array-contains", uid).get();
  let deletedGroups = 0;
  let leftGroups = 0;

  for (const group of groups.docs) {
    const result = await leaveGroup(uid, group.id);
    if (result.deleted) {
      deletedGroups++;
    } else if (result.left) {
      leftGroups++;
      await removeNameFromGroup(uid, group.id);
    }
  }

  // Plus status and purchase links. The Play subscription itself is the user's
  // to cancel in Google Play.
  const tokens = await db.collection("playTokens").where("uid", "==", uid).get();
  const batch = db.batch();
  tokens.docs.forEach((t) => batch.delete(t.ref));
  batch.delete(db.collection("users").doc(uid));
  batch.delete(db.collection("joinAttempts").doc(uid));
  await batch.commit();

  try {
    await getAuth().deleteUser(uid);
  } catch (e) {
    // Already gone is fine; anything else is worth knowing about
    if ((e as { code?: string }).code !== "auth/user-not-found") throw e;
  }

  logger.info("Account deleted", { deletedGroups, leftGroups });
  return { deletedGroups, leftGroups };
});

/**
 * Blanks the stored name on everything [uid] added to a group that continues
 * without them. The app shows a blank name as "Former member".
 */
async function removeNameFromGroup(uid: string, householdId: string): Promise<void> {
  const group = db.collection("households").doc(householdId);
  const [paid, received, recurringPaid, recurringCreated] = await Promise.all([
    group.collection("expenses").where("paidBy", "==", uid).get(),
    group.collection("expenses").where("transferTo", "==", uid).get(),
    group.collection("recurring").where("paidBy", "==", uid).get(),
    group.collection("recurring").where("createdBy", "==", uid).get(),
  ]);

  const updates: Array<[FirebaseFirestore.DocumentReference, Record<string, string>]> = [
    ...paid.docs.map((d) => [d.ref, { paidByName: "" }] as [FirebaseFirestore.DocumentReference, Record<string, string>]),
    ...received.docs.map((d) => [d.ref, { transferToName: "" }] as [FirebaseFirestore.DocumentReference, Record<string, string>]),
    ...recurringPaid.docs.map((d) => [d.ref, { paidByName: "" }] as [FirebaseFirestore.DocumentReference, Record<string, string>]),
    ...recurringCreated.docs.map((d) => [d.ref, { createdByName: "" }] as [FirebaseFirestore.DocumentReference, Record<string, string>]),
  ];

  // Firestore batches hold up to 500 writes
  for (let i = 0; i < updates.length; i += 450) {
    const batch = db.batch();
    for (const [ref, data] of updates.slice(i, i + 450)) batch.update(ref, data);
    await batch.commit();
  }
}
