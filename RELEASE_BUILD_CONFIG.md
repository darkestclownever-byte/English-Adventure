# Local Google Play release configuration

The release build reads credentials and owner-provided URLs/AdMob IDs from the root `local.properties` file. That file is ignored by Git. Never commit it, a keystore, signing passwords, tester credentials, or service-account keys.

```properties
# Play upload key. Use the upload key you will register with Play Console.
keystore.path=/absolute/or/repository-relative/path/to/upload-key.jks
keystore.password=YOUR_LOCAL_STORE_PASSWORD
keystore.keyPassword=YOUR_LOCAL_KEY_PASSWORD
keystore.alias=YOUR_UPLOAD_KEY_ALIAS

# Optional: set only to the SHA-256 of the Play App Signing certificate after Play Console is configured.
# This is not the upload certificate fingerprint. Leave blank until verified.
signing.expectedSha256=

# Required for release. Both pages must be public, HTTPS, and reachable without sign-in.
privacy.policyUrl=https://YOUR_PUBLIC_PRIVACY_POLICY_URL
accountDeletion.url=https://YOUR_PUBLIC_ACCOUNT_DELETION_URL

# Optional. To enable banner/interstitial/app-open ads, provide your AdMob App ID
# and three distinct production ad-unit IDs. If missing/invalid, those ads are off.
admob.appId=ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY
admob.bannerUnitId=ca-app-pub-XXXXXXXXXXXXXXXX/BBBBBBBBBB
admob.interstitialUnitId=ca-app-pub-XXXXXXXXXXXXXXXX/IIIIIIIIII
admob.appOpenUnitId=ca-app-pub-XXXXXXXXXXXXXXXX/AAAAAAAAAA

# Rewarded is opt-in and remains off by default. Enable it only after the SSV
# function is deployed/configured and its URL is registered in the AdMob unit.
admob.rewardedEnabled=false
#admob.rewardedInterstitialUnitId=ca-app-pub-XXXXXXXXXXXXXXXX/RRRRRRRRRR

# Configure the same production rewarded unit ID for Cloud Functions, e.g. in
# functions/.env.english-adventure-4d5b4 (ignored by Git):
# ADMOB_REWARDED_INTERSTITIAL_UNIT_ID=ca-app-pub-XXXXXXXXXXXXXXXX/RRRRRRRRRR
```

## Ad frequency and child-directed settings

`AdMobManager.initialize()` keeps child-directed treatment enabled and the maximum ad content rating at `G`. App-open, interstitial, and user-initiated rewarded interstitial ads share a persisted cap of two full-screen impressions per UTC day, with at least 30 minutes between impressions; the limit survives process restarts. Rewarded ads count toward the same cap so the user cannot get around it by switching formats.

For every production banner ad unit, set automatic refresh to **No refresh** in AdMob. The SDK's banner refresh behavior is configured on the ad unit, so the app cannot override that console setting; `BannerAd` itself issues one initial load per attached `AdView` and has no app-managed refresh timer. Recheck this setting if a banner unit is replaced or recreated.

## Build

Install JDK 17 or newer compatible with the project's AGP 9.3.2/Gradle 9.5.0 and Android SDK Platform 37. Set `JAVA_HOME`/`ANDROID_HOME`; the repository no longer pins a developer-specific `org.gradle.java.home`. Then, from the repository root:

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:bundleRelease
```

The release packaging task fails unless upload signing is configured and both public HTTPS URLs are present. Its URL check checks syntax only; the owner must open both pages from a signed-out browser and verify that they are accurate and usable. A successful build is not a Play Console submission.

Debug builds use Google's official AdMob test App ID and unit IDs. Release builds use only configured production values; the App ID and three non-rewarded unit IDs must be valid, non-sample, and distinct or ads remain off. Debug rewarded ads remain off. Release rewarded ads remain off unless `admob.rewardedEnabled=true` and a distinct production rewarded unit ID is configured. The backend separately requires the exact same `ADMOB_REWARDED_INTERSTITIAL_UNIT_ID`; configure the AdMob unit reward as item `stars`, amount `2`, and register the deployed `admobRewardSsv` HTTPS function as its SSV callback URL. Do not enable the Gradle flag before those server/console steps and end-to-end validation are complete. AdMob IDs are configuration values, not passwords; add them locally only when ready.

Register both the upload certificate and the Play App Signing certificate fingerprints with the relevant Firebase/Google sign-in configuration where required. The runtime signature pin, if used, must match the certificate that signs the APK delivered by Play, not merely the upload key.
