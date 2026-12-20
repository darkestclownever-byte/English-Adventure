# Google Play release readiness — English Adventure

**Status checked:** 13 December 2026<br>
**Recommended first release track:** Closed testing (selected by the owner).<br>
**Intended audience:** Mixed ages—children, teens, and adults (selected by the owner); the exact Play age bands, Families obligations, consent flow, and ad treatment still require confirmation.<br>
**Workspace branch:** `arena/c0a875e5-english-adventure`, branched from `2e49a5252f2f8dc2c7f9bbbb7a1fdba26586b446`.

This checklist distinguishes repository changes from steps requiring the developer's accounts, legal review, public hosting, or Play Console.

## Repository changes in this branch (verification/deployment pending)

- [x] Release build expects local upload signing and public HTTPS privacy-policy/account-deletion URLs; production AdMob IDs are read from ignored `local.properties`. Rewarded ads are opt-in and default off.
- [x] Debug builds retain Google's official AdMob test IDs. Release manifest and unit IDs are configurable.
- [x] Settings can show configured public Privacy Policy and account-deletion links.
- [x] Parent Zone has a PIN-gated permanent account deletion action; authenticated `deleteUserAccount` callable removes user-owned Firestore data, reward records, leaderboard rows, and the Firebase Auth user.
- [x] Added AdMob SSV plumbing: server-issued sessions, raw-query ECDSA signature verification, one-use/idempotent Firestore reward grants, and a status-only callable. Client rewards still remain disabled by default; build, emulator, live-callback, and deployment validation are pending.
- [x] Draft policy (review copy plus hostable HTML), account-deletion webpage, store listing, and local signing/AdMob setup instructions are in `PRIVACY_POLICY.md`, `PRIVACY_POLICY_DRAFT.html`, `ACCOUNT_DELETION_PAGE_DRAFT.html`, `PLAY_STORE_LISTING_DRAFT.md`, and `RELEASE_BUILD_CONFIG.md`.
- [x] Disabled Android backup and removed unused microphone/notification/vibration permissions and inactive reminder UI/channel/dependency.
- [x] Removed the machine-specific Windows `org.gradle.java.home` path and made `gradlew` executable; the app still cannot build in this environment because no JDK is installed.
- [x] Corrected `onSubmitAttempt` response parsing to match the direct Firebase callable payload; added parser unit tests.
- [x] Added `npm run test:ssv --prefix functions` for signed-query parsing, generated-key ECDSA verification, tamper detection, and verifier-key parsing. This is local cryptographic coverage only; Firestore/emulator and live AdMob callback tests remain pending.
- [x] Added a server-owned catalog for levels/games/stories, validates question counts and score math, derives boss status server-side, and caps XP rewards for repeat attempts (per level / per activity day). This reduces abuse but client-submitted answers/time are still not proof of honest play.
- [x] Removed client writes to server-only leaderboard rows and the client fallback reward transaction. Level progress/attempt logs are server-write-only; non-level best scores use owner-scoped `activityBest` documents.
- [x] Restricted profile reads to the signed-in owner; client profile updates are limited to basic preferences. Rules deny direct client writes to balances, lifetime counters, achievement claims, inventory, progress, attempts, and leaderboard rows; new profiles must start with zeroed counters and no achievements.
- [x] Added callable-backed daily claims, shop purchases, hint spending, achievement rewards, and vocabulary counters. Bundled values and catalog IDs are checked server-side; client code no longer writes stars, XP, inventory grants, achievement claims, or lifetime counters directly.
- [x] Daily rewards are limited to one current-IST-day claim and bundled reward amounts; Rules allow only +1 progress per write and prevent clients from setting/resetting the claimed flag. Daily progress itself still comes from the client, so it is not proof of task completion.
- [x] Added the Firestore collection-group index used to find and delete leaderboard rows without assuming week-parent documents exist.
- [x] Added `npm run verify:catalogs --prefix functions` to compare server reward/economy/vocabulary catalogs with bundled Android assets.
- [x] Matched the app's EN/HI/HINGLISH values and corrected Firestore Rules date/string/list validation. Direct profile-only deletion and client inventory grants are blocked.

## Blocking items before any track upload

- [ ] **Build/test the Android app:** the available environment has no Java runtime (`java: command not found`), so the Android build and unit tests have not run. Install/configure a supported JDK and Android SDK; run `./gradlew :app:testDebugUnitTest` and `./gradlew :app:bundleRelease`.
- [ ] **Signing:** provide a local upload keystore and properties as described in `RELEASE_BUILD_CONFIG.md`. Verify the upload key and Play App Signing fingerprints and register the relevant SHA fingerprints for Firebase/Google sign-in. Do not commit signing files/secrets.
- [ ] **Public legal URLs:** complete the placeholders, publish both pages at public HTTPS URLs without sign-in, and test them in a signed-out browser. A syntactically valid URL is not proof that the page is live. The exact Google hosting product is still unspecified.
- [ ] **Privacy/legal owner review:** provide the operator's legal name, working support/privacy email, address if applicable, and a confirmed deletion processing time/retention explanation. Have the final child privacy disclosures reviewed by the owner/legal adviser.
- [ ] **Audience/Families:** the owner selected a mixed audience (children, teens, adults). Still confirm the exact Play age bands, target countries, consent/age-screen flow, Families obligations, and compliant ad treatment before making Play declarations. `AdMobManager` currently requests child-directed treatment `TRUE`; have the owner/ad-policy reviewer confirm the treatment and app/ad settings for the actual age range. Do not change or disable it by assumption.
- [ ] **Production AdMob IDs and SSV:** no production IDs were supplied here. The owner wants all formats, including rewarded. Configure the App ID, distinct banner/interstitial/app-open/rewarded unit IDs, and the matching `ADMOB_REWARDED_INTERSTITIAL_UNIT_ID` server parameter. Set the AdMob reward item to `stars`, amount `2`. Deploy only after security review; register the deployed `admobRewardSsv` URL in AdMob, test valid/invalid/duplicate callbacks in a non-production project, then explicitly set `admob.rewardedEnabled=true`. Keep rewarded ads off until all of that passes and confirm child-directed/ad-treatment settings for the selected mixed audience. Complete Play's ads and Data Safety declarations from the actual release behavior.
- [x] **Resolve client economy writes:** the affected Android flows now call server functions. This is code-complete but not verified end-to-end; test every callable and the corresponding Firestore Rules in emulators before deployment. Daily completion progress remains client-originated and can be simulated by a modified client; the reward is bounded to one claim/day and fixed catalog values.
- [ ] **Test Firebase changes in emulators and a non-production project:** run Rules tests for owner profile reads/basic writes, client denial of balance/stats/achievement/inventory/progress/attempt/leaderboard/ad-session writes, daily progress constraints, and activity-best access. Test each callable (`onSubmitAttempt`, daily claim, shop purchase, hint spend/retry, achievement eligibility/one-time payout, vocabulary counters, ad-session creation/status polling, and account deletion), including insufficient-balance, duplicate, malformed input, and atomic transaction cases. Exercise the SSV endpoint with invalid signatures, wrong UID/unit/reward, unknown/expired sessions, repeated transaction IDs, concurrent callbacks, and Firestore/key-fetch failures. Verify the leaderboard collection-group index deploys. No rules/functions have been deployed.
- [ ] **Node runtime parity:** Functions target Node 20; the available Node 22.22.3 build passes but prints an engine warning. Re-run `npm ci`, `npm run build`, and the dependency audit under Node 20 before deployment.
- [x] **Dependency audit (current lockfile):** upgraded to Firebase Admin 13.10.0 (supports Node >=18), pinned compatible transitive versions for Node 20, and `npm audit --omit=dev` reports 0 vulnerabilities. Recheck after any further dependency update.
- [ ] **Play listing assets:** finalize screenshots on supported devices, feature graphic, contact details, app category, country availability, and reviewer/tester instructions. The listing markdown is only a draft; no final image assets are supplied.
- [ ] **Play Console declarations and installation checks:** complete content rating, Data Safety, ads, Families/target audience, app access, and the selected track's tester/rollout setup; install the signed bundle from Play and check sign-in, App Check/Play Integrity, rewards, leaderboards, deletion, accessibility, ads/off mode, and crashes.

## Owner-only publication steps

The Play Console/Firebase/AdMob account owner must create or use the Play developer account, configure closed-testing testers/rollout, upload the signed AAB, complete declarations, provide legal/contact information, accept current Google agreements, and submit for review. This workspace cannot access Play Console directly; no AAB has been built or submitted.

Do not share passwords, private keys, recovery codes, or one-time verification codes in chat. AdMob IDs and public HTTPS URLs are configuration values, not account passwords.
