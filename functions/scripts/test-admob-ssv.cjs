const assert = require("node:assert/strict");
const { generateKeyPairSync, sign } = require("node:crypto");
const {
  parseAdMobSsvCallback,
  parseAdMobVerifierKeys,
  verifyAdMobSsvSignature,
} = require("../lib/admobSsv.js");

const { privateKey, publicKey } = generateKeyPairSync("ec", { namedCurve: "prime256v1" });
const signedQuery = [
  "ad_network=5450213213286189855",
  "ad_unit=1234567890",
  "custom_data=3a3f44b1-93ee-4a12-a48d-4e6257ce78f2",
  "reward_amount=2",
  "reward_item=stars",
  "timestamp=1765600000000",
  "transaction_id=18fa792de1bca816048293fc71035638",
  "user_id=abc123firebaseuid",
].join("&");
const signature = sign("sha256", Buffer.from(signedQuery, "utf8"), {
  key: privateKey,
  dsaEncoding: "der",
}).toString("base64");
const encodedSignature = encodeURIComponent(signature);
const rawUrl = `/adMobRewardSsv?${signedQuery}&signature=${encodedSignature}&key_id=123456789`;
const parsed = parseAdMobSsvCallback(rawUrl);

assert.equal(parsed.keyId, 123456789);
assert.equal(parsed.adUnit, "1234567890");
assert.equal(parsed.rewardAmount, "2");
assert.equal(parsed.rewardItem, "stars");
assert.equal(parsed.customData, "3a3f44b1-93ee-4a12-a48d-4e6257ce78f2");
assert.equal(verifyAdMobSsvSignature(parsed, publicKey), true);
const rawBase64Signature = parseAdMobSsvCallback(
  `/adMobRewardSsv?${signedQuery}&signature=${signature}&key_id=123456789`,
);
assert.equal(verifyAdMobSsvSignature(rawBase64Signature, publicKey), true);

const tampered = parseAdMobSsvCallback(rawUrl.replace("reward_amount=2", "reward_amount=200"));
assert.equal(verifyAdMobSsvSignature(tampered, publicKey), false, "signed values must not be tamperable");
assert.throws(
  () => parseAdMobSsvCallback(`/ssv?${signedQuery}&key_id=123456789&signature=${encodedSignature}`),
  /final two query parameters/,
);
assert.throws(
  () => parseAdMobSsvCallback(
    `/ssv?${signedQuery}&signature=${encodedSignature}&key_id=123456789&key_id=4`,
  ),
  /final two query parameters/,
);
assert.throws(
  () => parseAdMobSsvCallback(`/ssv?${signedQuery}&signature=%25&key_id=123456789`),
  /signature encoding|signature length/,
);

assert.throws(
  () => parseAdMobSsvCallback(rawUrl.replace("ad_unit=1234567890", "ad_unit=1234567890&ad_unit=another")),
  /exactly once/,
);

const encodedPublicKey = publicKey.export({ format: "der", type: "spki" }).toString("base64");
const keyMap = parseAdMobVerifierKeys({ keys: [{ keyId: 123456789, base64: encodedPublicKey }] });
assert.equal(verifyAdMobSsvSignature(parsed, keyMap.get(123456789)), true);
const pemPublicKey = publicKey.export({ format: "pem", type: "spki" }).toString();
const pemKeyMap = parseAdMobVerifierKeys({ keys: [{ keyId: 123456789, pem: pemPublicKey }] });
assert.equal(verifyAdMobSsvSignature(parsed, pemKeyMap.get(123456789)), true);
assert.throws(() => parseAdMobVerifierKeys({ keys: [{ keyId: 4, base64: "not-a-key" }] }));

console.log("AdMob SSV parsing and ECDSA signature tests passed.");
