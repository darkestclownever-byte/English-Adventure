import { createPublicKey, KeyObject, verify as verifySignature } from "node:crypto";
import { get as httpsGet } from "node:https";

const ADMOB_PUBLIC_KEYS_URL = "https://www.gstatic.com/admob/reward/verifier-keys.json";
const PUBLIC_KEY_CACHE_MAX_AGE_MS = 23 * 60 * 60 * 1000;
const MAX_PUBLIC_KEY_RESPONSE_BYTES = 64 * 1024;
const MAX_CALLBACK_URL_LENGTH = 16 * 1024;

export interface ParsedAdMobSsvCallback {
  readonly keyId: number;
  readonly signature: Buffer;
  readonly signedContent: Buffer;
  readonly adUnit: string;
  readonly rewardAmount: string;
  readonly rewardItem: string;
  readonly timestamp: string;
  readonly transactionId: string;
  readonly userId: string;
  readonly customData: string;
}

export type AdMobSsvErrorKind = "invalid_callback" | "keys_unavailable";

/** Classifies invalid requests separately from transient Google key-server errors. */
export class AdMobSsvError extends Error {
  constructor(readonly kind: AdMobSsvErrorKind, message: string) {
    super(message);
    this.name = "AdMobSsvError";
  }
}

interface AdMobVerifierKeyJson {
  keyId?: unknown;
  pem?: unknown;
  base64?: unknown;
}

let cachedPublicKeys: { fetchedAtMs: number; keys: Map<number, KeyObject> } | null = null;
let pendingKeyFetch: Promise<Map<number, KeyObject>> | null = null;

function invalidCallback(message: string): never {
  throw new AdMobSsvError("invalid_callback", message);
}

/**
 * Parses Google's raw callback query without decoding the bytes being signed.
 * AdMob documents `signature` and `key_id` as the final two query parameters;
 * the signature covers the exact UTF-8 query text preceding `&signature=`.
 */
export function parseAdMobSsvCallback(rawUrl: string): ParsedAdMobSsvCallback {
  if (rawUrl.length > MAX_CALLBACK_URL_LENGTH) invalidCallback("SSV callback URL is too large.");
  const queryStart = rawUrl.indexOf("?");
  if (queryStart < 0) invalidCallback("Missing SSV query string.");
  const rawQuery = rawUrl.slice(queryStart + 1).split("#", 1)[0];
  const pairs = rawQuery.split("&");
  const signatureIndex = pairs.length - 2;
  if (
    pairs.length < 3 ||
    signatureIndex < 1 ||
    !pairs[signatureIndex].startsWith("signature=") ||
    !pairs[signatureIndex + 1].startsWith("key_id=")
  ) {
    invalidCallback("SSV signature and key_id must be the final two query parameters.");
  }

  const params = new URLSearchParams(rawQuery);
  const single = (name: string): string => {
    const values = params.getAll(name);
    if (values.length !== 1 || !values[0]) {
      invalidCallback(`SSV parameter ${name} must occur exactly once.`);
    }
    return values[0];
  };

  const keyIdText = single("key_id");
  if (!/^\d{1,12}$/.test(keyIdText)) invalidCallback("Invalid AdMob key_id.");
  const keyId = Number(keyIdText);
  if (!Number.isSafeInteger(keyId) || keyId <= 0) invalidCallback("Invalid AdMob key_id.");

  // Decode the signature value without URLSearchParams' special `+`-to-space
  // conversion; some valid base64 signatures contain literal plus characters.
  const signatureValues = params.getAll("signature");
  if (signatureValues.length !== 1) invalidCallback("SSV signature must occur exactly once.");
  let signatureText: string;
  try {
    signatureText = decodeURIComponent(pairs[signatureIndex].slice("signature=".length));
  } catch {
    invalidCallback("Invalid AdMob signature encoding.");
  }
  // Support standard base64 as well as base64url, and reject Node's permissive junk input.
  if (!/^[A-Za-z0-9+/_-]+={0,2}$/.test(signatureText)) {
    invalidCallback("Invalid AdMob signature encoding.");
  }
  const normalizedSignature = signatureText.replace(/-/g, "+").replace(/_/g, "/");
  const signature = Buffer.from(normalizedSignature, "base64");
  const canonicalSignature = signature.toString("base64").replace(/=+$/, "");
  if (
    signature.length < 48 ||
    signature.length > 128 ||
    canonicalSignature !== normalizedSignature.replace(/=+$/, "")
  ) {
    invalidCallback("Invalid AdMob signature length or encoding.");
  }

  const required = [
    "ad_unit",
    "reward_amount",
    "reward_item",
    "timestamp",
    "transaction_id",
    "user_id",
    "custom_data",
  ] as const;
  const values = Object.fromEntries(required.map((name) => [name, single(name)]));
  const signedContent = Buffer.from(pairs.slice(0, signatureIndex).join("&"), "utf8");
  if (signedContent.length === 0) invalidCallback("Empty SSV signed content.");

  return {
    keyId,
    signature,
    signedContent,
    adUnit: values["ad_unit"],
    rewardAmount: values["reward_amount"],
    rewardItem: values["reward_item"],
    timestamp: values["timestamp"],
    transactionId: values["transaction_id"],
    userId: values["user_id"],
    customData: values["custom_data"],
  };
}

/** Verifies an already-parsed callback using an injected trusted EC public key. */
export function verifyAdMobSsvSignature(
  callback: ParsedAdMobSsvCallback,
  publicKey: KeyObject,
): boolean {
  return verifySignature("sha256", callback.signedContent, publicKey, callback.signature);
}

/** Parses the JSON shape returned by the official AdMob verifier-key endpoint. */
export function parseAdMobVerifierKeys(data: unknown): Map<number, KeyObject> {
  if (typeof data !== "object" || data === null || !("keys" in data)) {
    throw new Error("AdMob verifier-key response is malformed.");
  }
  const rawKeys = (data as { keys?: unknown }).keys;
  if (!Array.isArray(rawKeys) || rawKeys.length === 0 || rawKeys.length > 32) {
    throw new Error("AdMob verifier-key response has no usable keys.");
  }

  const keys = new Map<number, KeyObject>();
  for (const rawValue of rawKeys as unknown[]) {
    if (typeof rawValue !== "object" || rawValue === null) continue;
    const rawKey = rawValue as AdMobVerifierKeyJson;
    const keyId = rawKey.keyId;
    if (typeof keyId !== "number" || !Number.isSafeInteger(keyId) || keyId <= 0) continue;
    try {
      let key: KeyObject;
      if (
        typeof rawKey.pem === "string" &&
        /-----BEGIN (?:EC )?PUBLIC KEY-----/.test(rawKey.pem)
      ) {
        key = createPublicKey(rawKey.pem);
      } else if (typeof rawKey.base64 === "string") {
        const encodedKey = Buffer.from(rawKey.base64, "base64");
        const encodedPem = encodedKey.toString("utf8");
        key = encodedPem.includes("-----BEGIN")
          ? createPublicKey(encodedPem)
          : createPublicKey({ key: encodedKey, format: "der", type: "spki" });
      } else {
        continue;
      }
      if (
        key.asymmetricKeyType !== "ec" ||
        key.asymmetricKeyDetails?.namedCurve !== "prime256v1"
      ) {
        continue;
      }
      keys.set(keyId, key);
    } catch {
      // Ignore malformed individual entries; require at least one valid key.
    }
  }
  if (keys.size === 0) throw new Error("AdMob verifier-key response contains no valid P-256 EC keys.");
  return keys;
}

function downloadPublicKeys(): Promise<Map<number, KeyObject>> {
  return new Promise((resolve, reject) => {
    const req = httpsGet(ADMOB_PUBLIC_KEYS_URL, { timeout: 5000 }, (res) => {
      if (res.statusCode !== 200) {
        res.resume();
        reject(new Error(`AdMob key server returned HTTP ${res.statusCode ?? "unknown"}.`));
        return;
      }
      let body = "";
      res.setEncoding("utf8");
      res.on("data", (chunk: string) => {
        body += chunk;
        if (Buffer.byteLength(body, "utf8") > MAX_PUBLIC_KEY_RESPONSE_BYTES) {
          req.destroy(new Error("AdMob verifier-key response exceeded the size limit."));
        }
      });
      res.on("end", () => {
        try {
          resolve(parseAdMobVerifierKeys(JSON.parse(body) as unknown));
        } catch (error) {
          reject(error);
        }
      });
    });
    req.on("timeout", () => req.destroy(new Error("AdMob key server request timed out.")));
    req.on("error", reject);
  });
}

async function loadPublicKeys(forceRefresh = false): Promise<Map<number, KeyObject>> {
  const now = Date.now();
  if (
    !forceRefresh &&
    cachedPublicKeys !== null &&
    now - cachedPublicKeys.fetchedAtMs < PUBLIC_KEY_CACHE_MAX_AGE_MS
  ) {
    return cachedPublicKeys.keys;
  }
  if (pendingKeyFetch !== null) return pendingKeyFetch;

  pendingKeyFetch = downloadPublicKeys();
  try {
    const keys = await pendingKeyFetch;
    cachedPublicKeys = { fetchedAtMs: Date.now(), keys };
    return keys;
  } finally {
    pendingKeyFetch = null;
  }
}

/** Verifies a callback using Google's current public keys (cached for < 24 hours). */
export async function verifyAdMobSsvCallback(rawUrl: string): Promise<ParsedAdMobSsvCallback> {
  const callback = parseAdMobSsvCallback(rawUrl);
  let keys: Map<number, KeyObject>;
  try {
    keys = await loadPublicKeys();
  } catch {
    throw new AdMobSsvError("keys_unavailable", "AdMob verifier keys are temporarily unavailable.");
  }

  let key = keys.get(callback.keyId);
  if (!key) {
    try {
      keys = await loadPublicKeys(true);
    } catch {
      throw new AdMobSsvError("keys_unavailable", "AdMob verifier keys are temporarily unavailable.");
    }
    key = keys.get(callback.keyId);
  }
  let signatureValid = false;
  if (key) {
    try {
      signatureValid = verifyAdMobSsvSignature(callback, key);
    } catch {
      signatureValid = false;
    }
  }
  if (!signatureValid) invalidCallback("AdMob SSV signature verification failed.");
  return callback;
}
