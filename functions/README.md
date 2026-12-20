# English Adventure — Cloud Functions

Backend for English Adventure: authenticated reward/economy mutations, weekly
leaderboard maintenance, and account deletion.

Runtime: **Node.js 20**, **firebase-functions v2**, **TypeScript 5**.

## Functions

| Name | Type | Trigger | Purpose |
|---|---|---|---|
| `onSubmitAttempt` | Callable | Signed-in client | Validates bundled activity IDs/counts and credits capped XP, stars, streaks, and server-owned lifetime counters |
| `claimDailyReward` | Callable | Signed-in client | Claims one bounded, catalog-valued daily reward for the current IST date |
| `purchaseShopItem` | Callable | Signed-in client | Charges the server catalog price and grants the matching inventory quantity atomically |
| `spendHintStars` | Callable | Signed-in client | Charges the fixed hint-tier price and deduplicates retries |
| `claimAchievementReward` | Callable | Signed-in client | Rechecks server-visible progress and awards each achievement once |
| `markVocabularyLearned` | Callable | Signed-in client | Validates bundled word IDs and atomically updates learned-word state/counters |
| `seedBots` | Scheduled | Every 30 minutes (Asia/Kolkata) | Seeds/maintains 12 leaderboard bots with monotonic, time-proportional XP |
| `weeklyRollover` | Scheduled | Monday 00:05 IST | Promotes top-3 / demotes bottom-20% leagues from the previous week |
| `healthz` | HTTPS | GET | Liveness probe returning `"ok"` |
| `createAdRewardSession` | Callable | Signed-in client | Creates a random, one-use session bound to the UID and configured rewarded unit |
| `claimAdReward` | Callable | Signed-in client | Reports pending/verified status only; never grants stars |
| `admobRewardSsv` | HTTPS | Public GET from AdMob | Verifies Google's ECDSA signature and atomically credits an idempotent reward |
| `deleteUserAccount` | Callable | Signed-in client | Deletes the caller's app data, leaderboard rows, and Firebase Auth account |

## Prerequisites

1. **Blaze (pay-as-you-go) plan** is required for scheduled Cloud Scheduler
   functions.
2. Firebase CLI installed and authenticated outside this repository:
   ```
   npm install -g firebase-tools
   firebase login
   ```
3. Project selected/aliased: **`english-adventure-4d5b4`**
   ```
   firebase use english-adventure-4d5b4
   ```

## Deploy

From the repository root:

```bash
npm ci --prefix functions
npm run build --prefix functions
firebase deploy --only functions,firestore:rules,firestore:indexes
```

Deploy only after completing the emulator/security checks and confirming the
Firebase project, billing plan, and release configuration. `firestore_test.rules`
is permissive and must never be deployed.

### Rewarded-ad SSV configuration

The server-side verifier is implemented but is fail-closed until configured; no
Firebase deployment has been performed. Before enabling the client rewarded
flag, set the production rewarded interstitial unit ID in the ignored project
parameter file, for example:

```dotenv
# functions/.env.english-adventure-4d5b4 (ignored by Git)
ADMOB_REWARDED_INTERSTITIAL_UNIT_ID=ca-app-pub-XXXXXXXXXXXXXXXX/RRRRRRRRRR
```

The value must exactly match the rewarded unit configured in the release
`local.properties`. Configure that AdMob unit's reward as item `stars`, amount
`2`. Deploy the Functions code, copy the deployed `admobRewardSsv` HTTPS URL
from Firebase, and register that URL as the unit's AdMob SSV callback URL. Then
validate a signed callback against a non-production profile and
confirm duplicate callbacks do not add extra stars. Only after that end-to-end
check should release config set `admob.rewardedEnabled=true`. The app defaults
to rewarded ads off, and the server refuses to create sessions without a valid
production unit ID.

## Local verification

```bash
npm ci --prefix functions
npm run build --prefix functions
npm run test:ssv --prefix functions
npm run verify:catalogs --prefix functions
firebase emulators:start --only functions,firestore
```

`test:ssv` checks raw-query parsing, ECDSA/SHA-256 verification, tampering,
key parsing, and required parameter ordering using a locally generated test
key; it does not contact Google's key server or exercise Firestore transactions.
The Firestore and Functions emulators require a supported Java runtime. The
Android/Functions release checklist records which local prerequisites are
missing in the current workspace.

## Security notes

- `onSubmitAttempt` validates IDs/counts against `src/rewardCatalog.ts`, derives
  boss status from that catalog, checks score math, and caps repeat XP/stars.
  Answers and elapsed time are still client supplied, so this does not prove
  honest play or correct answers.
- Star balances, inventory, achievement claims, and lifetime counters are
  mutated through these callables; production Firestore Rules deny direct
  client writes to those fields. Shop prices, hint costs, achievement rewards,
  and vocabulary IDs are mirrored in `src/economyCatalog.ts` and
  `src/vocabularyCatalog.ts` and must stay synchronized with Android assets.
- Daily rewards are limited to the current IST date, one claim per account/day,
  and the bundled reward pairs. Daily progress is still client-originated and
  is not proof that a child completed a task; the Rules constrain it to one
  increment per write, but a modified client could still simulate progress.
- Rewarded ads use server-issued, random one-use session IDs as AdMob `custom_data`
  and a separate random session-scoped pseudonym as AdMob `user_id` (the Firebase
  UID is never sent to AdMob). `admobRewardSsv` checks
  the raw signed query with Google's rotating P-256 ECDSA/SHA-256 verifier keys
  (cached for 23 hours), then validates the configured unit, reward item/amount,
  timestamp, session owner/expiry, and transaction ID. A Firestore transaction
  deduplicates callbacks and atomically updates the profile and session receipt.
  `claimAdReward` is status-only; neither it nor the local SDK callback credits
  stars. Key-fetch and Firestore failures return retryable HTTP errors; duplicate
  or stale valid callbacks are acknowledged without another reward.
- SSV logic is code-complete but not operationally verified: local tests use a
  generated key and do not emulate Firestore contention, contact Google, or
  validate a live AdMob callback. Rewarded ads stay off until the production
  unit ID, callback URL, Firebase deployment, emulator/integration tests, and
  owner audience/ads declarations are complete.
- `deleteUserAccount` takes the UID from the verified authentication context,
  recursively deletes user data, removes matching leaderboard entries using
  the collection-group index in `firestore.indexes.json`, then deletes the
  Firebase Auth user. Test this in a non-production project before release.
- Bots (`isBot:true`) are created only by `seedBots`; clients cannot claim bot
  identity (enforced in Rules and by server-owned writes).
