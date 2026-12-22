import { initializeApp, getApps } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { HttpsError, CallableRequest } from "firebase-functions/v2/https";
import { createHash } from "node:crypto";

if (getApps().length === 0) initializeApp();
export const db = getFirestore();

// Must match HouseholdRepository.FUNCTIONS_REGION on the Android side.
export const REGION = "europe-west1";

/**
 * Firebase App Check for the app's Cloud Functions. Leave false until the
 * Firebase console (App Check → APIs → Cloud Functions) shows nearly all
 * requests as verified, then set true and redeploy: requests that don't come
 * from the real CSpend app are refused. deleteAccount never enforces it,
 * because the web page at /delete-account can't use Play Integrity.
 */
export const ENFORCE_APP_CHECK = false;

/** Options for every callable function the app uses. */
export const callableOptions = { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK };

// Must match the app's applicationId and the subscription created in Play Console.
export const PACKAGE_NAME = "com.vlad.basedspendingtracker";
export const SUBSCRIPTION_ID = "cspend_plus";

// Every signed-in user can have this many open groups they created, for free.
// Closed groups don't count, so a finished trip frees the slot.
export const FREE_OPEN_GROUPS = 1;

// Limits that keep a single account (or a script) from running up the bill.
export const MAX_MEMBERS_PER_GROUP = 20;
export const MAX_GROUPS_PER_USER = 50;

export function requireUid(request: CallableRequest): string {
  const uid = request.auth?.uid;
  if (!uid) throw new HttpsError("unauthenticated", "You must be signed in.");
  return uid;
}

/**
 * The error the app turns into "show the paywall". The reason travels in
 * the error details so the app doesn't depend on the (English) message.
 */
export function freeLimitError(): HttpsError {
  return new HttpsError(
    "failed-precondition",
    `Without CSpend Plus you can have ${FREE_OPEN_GROUPS} open group that you created.`,
    { reason: "free_limit" }
  );
}

export function sha256Hex(value: string): string {
  return createHash("sha256").update(value).digest("hex");
}

/**
 * config/plans: a switch you flip in the Firebase console. The app can read it
 * but never write it.
 *
 *   freeLimitEnabled  true: without CSpend Plus, FREE_OPEN_GROUPS open groups
 *                     per creator. Missing or false: no limit, nothing pauses.
 *   freeLimitSince    when it was switched on (a timestamp, or epoch millis).
 *                     Groups created before then are never paused.
 *
 * Read at most once a minute per server instance, so it costs next to nothing.
 */
export interface PlanConfig {
  freeLimitEnabled: boolean;
  freeLimitSince: number;
}

let cachedConfig: { value: PlanConfig; at: number } | null = null;

export async function planConfig(): Promise<PlanConfig> {
  if (cachedConfig && Date.now() - cachedConfig.at < 60_000) return cachedConfig.value;
  let value: PlanConfig = { freeLimitEnabled: false, freeLimitSince: 0 };
  try {
    const data = (await db.collection("config").doc("plans").get()).data();
    const since = data?.freeLimitSince;
    value = {
      freeLimitEnabled: data?.freeLimitEnabled === true,
      // Accepts a Firestore timestamp (what the console offers) or plain millis
      freeLimitSince: typeof since?.toMillis === "function" ? since.toMillis() : Number(since ?? 0),
    };
  } catch {
    // Keep the safe default (no limit) if the read fails
  }
  cachedConfig = { value, at: Date.now() };
  return value;
}
