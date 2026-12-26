import { onCall, HttpsError } from "firebase-functions/v2/https";
import { onMessagePublished } from "firebase-functions/v2/pubsub";
import { onSchedule } from "firebase-functions/v2/scheduler";
import { logger } from "firebase-functions";
import { GoogleAuth } from "google-auth-library";
import { db, REGION, callableOptions, PACKAGE_NAME, SUBSCRIPTION_ID, requireUid, sha256Hex } from "./shared";
import { applyEntitlement } from "./entitlement";

/*
 * CSpend Plus: a Google Play subscription (SUBSCRIPTION_ID) with monthly and
 * yearly base plans, each with a 30-day free trial offer.
 *
 * Google Play is the source of truth. The app never decides on its own that
 * someone paid: it sends the purchase token here, these functions ask Google,
 * and they write the result to users/{uid}, which the app and security rules read.
 *
 * Three ways a subscription gets (re)checked:
 *   1. verifyPurchase: the app, right after buying and on each start
 *   2. onPlayNotification: Google's real-time notifications (renewals,
 *      cancellations, expiry, refunds)
 *   3. sweepExpiredSubscriptions: once a day, in case a notification was missed
 *
 * playTokens/{sha256(token)} remembers which user owns which purchase, so a
 * notification (which only carries the token) can find the user, and so one
 * purchase can't be claimed by two accounts. Server-only.
 */

const PLAY_API = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications";

// The functions' own service account. It needs access in Play Console
// (Users and permissions); see BILLING_SETUP.md.
const auth = new GoogleAuth({ scopes: ["https://www.googleapis.com/auth/androidpublisher"] });

// Google's subscription states that still give access
const ACTIVE_STATES = new Set([
  "SUBSCRIPTION_STATE_ACTIVE",
  "SUBSCRIPTION_STATE_IN_GRACE_PERIOD", // payment failed, Google is retrying: keep access
  "SUBSCRIPTION_STATE_CANCELED", // auto-renew turned off: access until the period ends
]);

interface PlaySubscription {
  subscriptionState?: string;
  acknowledgementState?: string;
  linkedPurchaseToken?: string;
  externalAccountIdentifiers?: { obfuscatedExternalAccountId?: string };
  lineItems?: Array<{
    productId?: string;
    expiryTime?: string;
    autoRenewingPlan?: { autoRenewEnabled?: boolean };
    offerDetails?: { basePlanId?: string; offerId?: string };
  }>;
}

async function playRequest<T>(method: "GET" | "POST", path: string): Promise<T> {
  const client = await auth.getClient();
  const response = await client.request<T>({ url: `${PLAY_API}/${PACKAGE_NAME}/${path}`, method });
  return response.data;
}

async function fetchSubscription(token: string): Promise<PlaySubscription> {
  return playRequest<PlaySubscription>("GET", `purchases/subscriptionsv2/tokens/${encodeURIComponent(token)}`);
}

async function acknowledge(token: string): Promise<void> {
  await playRequest(
    "POST",
    `purchases/subscriptions/${SUBSCRIPTION_ID}/tokens/${encodeURIComponent(token)}:acknowledge`
  );
}

/**
 * Reads the subscription from Google and records it for [uid]. Acknowledges
 * new purchases (Google refunds purchases left unacknowledged for 3 days).
 */
async function syncSubscription(uid: string, token: string): Promise<{ premium: boolean; premiumUntil: number }> {
  const sub = await fetchSubscription(token);
  const item = (sub.lineItems ?? []).find((li) => li.productId === SUBSCRIPTION_ID);
  if (!item) throw new HttpsError("invalid-argument", "That purchase isn't CSpend Plus.");

  const state = sub.subscriptionState ?? "";
  const expiry = item.expiryTime ? Date.parse(item.expiryTime) : 0;
  const premium = ACTIVE_STATES.has(state) && expiry > Date.now();
  const premiumUntil = premium ? expiry : 0;

  if (premium && sub.acknowledgementState === "ACKNOWLEDGEMENT_STATE_PENDING") {
    await acknowledge(token);
  }

  const tokenHash = sha256Hex(token);
  const userRef = db.collection("users").doc(uid);
  const batch = db.batch();
  batch.set(db.collection("playTokens").doc(tokenHash), { uid, token, updatedAt: Date.now() });

  // An old purchase (say, before the user resubscribed) can still send an
  // "expired" notification. Only the user's current purchase may take Plus away.
  const current = (await userRef.get()).data();
  const isCurrentPurchase = !current?.activeTokenHash || current.activeTokenHash === tokenHash;
  if (premium || isCurrentPurchase) {
    batch.set(userRef, {
      premium,
      premiumUntil,
      activeTokenHash: tokenHash,
      subscriptionState: state,
      basePlanId: item.offerDetails?.basePlanId ?? "",
      autoRenewing: item.autoRenewingPlan?.autoRenewEnabled === true,
      updatedAt: Date.now(),
    }, { merge: true });
  }
  await batch.commit();

  await applyEntitlement(uid);
  return { premium, premiumUntil };
}

/**
 * Called by the app after a purchase and on each start.
 * data: { purchaseToken }
 */
export const verifyPurchase = onCall(callableOptions, async (request) => {
  const uid = requireUid(request);
  const token = String(request.data?.purchaseToken ?? "");
  if (!token || token.length > 1000) throw new HttpsError("invalid-argument", "Missing purchase token.");

  // One purchase belongs to one CSpend account
  const owner = await db.collection("playTokens").doc(sha256Hex(token)).get();
  if (owner.exists && owner.data()?.uid !== uid) {
    throw new HttpsError(
      "permission-denied",
      "This subscription belongs to another CSpend account.",
      { reason: "other_account" }
    );
  }

  let sub: PlaySubscription;
  try {
    sub = await fetchSubscription(token);
  } catch (e) {
    logger.error("Play API lookup failed", e);
    throw new HttpsError("unavailable", "Couldn't check the purchase with Google Play. Please try again.");
  }

  // The app tags each purchase with sha256(uid) (setObfuscatedAccountId), so a
  // token copied from someone else's phone doesn't match this account
  const tag = sub.externalAccountIdentifiers?.obfuscatedExternalAccountId;
  if (tag && tag !== sha256Hex(uid)) {
    throw new HttpsError(
      "permission-denied",
      "This subscription belongs to another CSpend account.",
      { reason: "other_account" }
    );
  }

  return syncSubscription(uid, token);
});

/**
 * Google Play real-time developer notifications, delivered through the Pub/Sub
 * topic set in Play Console (Monetization setup). Fires on renewals,
 * cancellations, expiry, refunds, and so on.
 */
export const onPlayNotification = onMessagePublished(
  { topic: "play-billing", region: REGION },
  async (event) => {
    const message = event.data.message.json as {
      packageName?: string;
      testNotification?: unknown;
      subscriptionNotification?: { purchaseToken?: string; subscriptionId?: string; notificationType?: number };
    };
    if (message?.testNotification) {
      logger.info("Play test notification received");
      return;
    }
    const note = message?.subscriptionNotification;
    if (!note?.purchaseToken || message.packageName !== PACKAGE_NAME) return;

    const owner = await db.collection("playTokens").doc(sha256Hex(note.purchaseToken)).get();
    const uid = owner.data()?.uid as string | undefined;
    if (!uid) {
      // Not linked yet: the app links it via verifyPurchase right after buying
      logger.info("Notification for an unlinked purchase", { type: note.notificationType });
      return;
    }
    await syncSubscription(uid, note.purchaseToken);
  }
);

/**
 * Once a day: anyone whose paid period has ended but is still marked premium
 * (a missed notification) is re-checked with Google, and their groups are
 * locked if it really ended.
 */
export const sweepExpiredSubscriptions = onSchedule(
  { schedule: "every day 03:30", timeZone: "UTC", region: REGION },
  async () => {
    const now = Date.now();
    // Range on one field only, so no composite index is needed
    const due = await db.collection("users")
      .where("premiumUntil", ">", 0)
      .where("premiumUntil", "<", now)
      .get();

    for (const userDoc of due.docs) {
      if (userDoc.data().premium !== true) continue;
      const uid = userDoc.id;
      try {
        const tokens = await db.collection("playTokens").where("uid", "==", uid).get();
        let stillPremium = false;
        for (const t of tokens.docs) {
          // One bad token (say, a long-expired one Google no longer knows) must
          // not stop the others from being checked, or the user from being updated
          try {
            const result = await syncSubscription(uid, String(t.data().token));
            if (result.premium) { stillPremium = true; break; }
          } catch (e) {
            logger.warn("Sweep couldn't check a purchase", { uid, error: String(e) });
          }
        }
        // Their paid period has already ended (premiumUntil is in the past), so
        // the app already treats them as free. This only makes the flag and the
        // group locks match. A renewal we missed is restored by the next Play
        // notification or app start.
        if (!stillPremium) {
          await userDoc.ref.set({ premium: false, premiumUntil: 0, updatedAt: now }, { merge: true });
          await applyEntitlement(uid);
        }
      } catch (e) {
        logger.error("Sweep failed for a user", { uid, error: String(e) });
      }
    }
  }
);
