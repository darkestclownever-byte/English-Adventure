# English Adventure — Cloud Functions

Backend for the kids' English-learning game: server-authoritative rewards, bot
seeding for the weekly leaderboard, and weekly league rollovers.

Runtime: **Node.js 20**, **firebase-functions v2**, **TypeScript 5**.

## Functions

| Name              | Type       | Trigger                                   | Purpose |
|-------------------|------------|-------------------------------------------|---------|
| `onSubmitAttempt` | Callable   | Client call (`functions.httpsCallable`)   | Server-authoritative XP/stars/streak awards (mirrors `RewardEngine.kt`) |
| `seedBots`        | Scheduled  | every 30 minutes (Asia/Kolkata)           | Seeds/maintains the 12 leaderboard bots with monotonic, time-proportional XP |
| `weeklyRollover`  | Scheduled  | cron `5 0 * * 1` Mon 00:05 IST            | Promote top-3 / demote bottom-20% leagues from previous week |
| `healthz`         | HTTPS      | GET                                       | Liveness probe returning `"ok"` |

## Prerequisites

1. **Blaze (pay-as-you-go) plan** is REQUIRED — scheduled (Cloud Scheduler)
   functions do not exist on the free Spark plan.
2. Firebase CLI installed and authenticated:
   ```
   npm install -g firebase-tools
   firebase login
   ```
3. Project selected/aliased: **`english-adventure-4d5b4`**
   ```
   firebase use english-adventure-4d5b4
   ```

## Deploy

This directory is already scaffolded (package.json, tsconfig.json). From
`functions/`:

```bash
npm ci                 # clean install of pinned dependency ranges
npx tsc                # compile TypeScript -> lib/ (sanity check)
firebase deploy --only functions
```

Deploying also uploads the **Firestore security rules** when you include them:

```bash
firebase deploy --only functions,firestore:rules   # from project root, with firebase.json referencing ../firestore.rules
```

## Local verification

```bash
npm run build                      # type-check + emit lib/index.js
npm run serve                      # emulator (functions only)
curl http://localhost:5001/english-adventure-4d5b4/us-central1/healthz   # -> ok
```

## Notes

- `main` is `lib/index.js`; edit only files under `src/`, then rebuild.
- `onSubmitAttempt` becomes the reward path when RemoteConfig
  `server_authoritative_rewards=true` (wiring TODO in the app). It writes via
  the Admin SDK, which bypasses `firestore.rules` — the rules' blast-radius
  caps stay as defense-in-depth for legacy direct client writes.
- Bots (`isBot:true`) are created exclusively by `seedBots`; clients can never
  claim bot identity (enforced in rules AND by the callable's own writes).
