# English Adventure — Privacy Policy draft

**Status:** Draft only. Do not publish until all bracketed fields are completed and the app owner has reviewed the final text. This is not legal advice.

**Effective date:** [Month Day, Year]<br>
**App:** English Adventure (`com.ultrahacker.englishadventure`)<br>
**Operator:** [Legal individual or company name]<br>
**Contact:** [Public privacy/support email]<br>
**Address:** [Business address, if applicable]

## Information the app handles

English Adventure uses Google sign-in and Firebase services to create an account and sync learning progress. Depending on the features used, the app may process:

- Account identifier and profile information, such as a Firebase user ID, display name, profile image URL, avatar, grade, and language preference.
- Learning and gameplay data, including lesson/activity results, progress, answer-mastery and mistake records, vocabulary state, achievements, streaks, stars, and league information.
- A limited public leaderboard entry containing the chosen display name, avatar, and weekly experience points (XP). Other signed-in users can see those leaderboard fields. The full account profile is not intended to be publicly displayed.
- App diagnostics and usage events through Firebase Analytics and Crashlytics, and app/device integrity signals through Firebase App Check.
- If ads are enabled in a release, Google Mobile Ads (AdMob) and its partners may process device, advertising, network, and ad-interaction information as described in Google's own disclosures. The owner wants banner, interstitial, app-open, and rewarded formats, but production IDs are not configured. Rewarded ads remain off until the SSV endpoint is configured, deployed, and end-to-end verified. For a rewarded SSV callback, the app sends AdMob a random, session-scoped pseudonymous identifier and session token; it does not send the Firebase account UID in those SSV fields. Confirm the final data flow and disclosures with the owner before publication.

The app does not request microphone or notification permissions in the current release configuration. Text-to-speech uses the Android device's speech services. The app does not intentionally collect voice recordings.

## Why information is used

Information is used to authenticate the account, save and sync learning progress, provide gameplay and leaderboard features, prevent abuse, maintain app security, diagnose crashes, understand app use, and (only if configured) display and measure ads.

## Service providers and sharing

The app uses Google Firebase services, including Authentication, Cloud Firestore, Cloud Functions, Analytics, Crashlytics, and App Check. If release ads are enabled, it also uses Google Mobile Ads (AdMob). These providers process information under their own terms and privacy disclosures. The operator should confirm the final SDK configuration, data flows, and applicable regions before publishing.

We do not sell personal information. The app shares only the leaderboard fields listed above with other signed-in users, and information with service providers as needed to operate the app, comply with law, protect users, or respond to a valid request.

## Children and families

The owner selected a mixed-age audience for English Adventure, including children, teens, and adults. The exact Google Play age bands, target countries, consent or age-screen flow, and advertising treatment still require confirmation before release. The operator must review applicable child privacy and Families requirements and configure Firebase, Analytics, Crashlytics, and any AdMob use accordingly. Do not treat this draft as confirmation of legal or policy compliance.

## Retention and deletion

Account data is retained while the account is active and for any additional period required for security, legal, or operational reasons. A parent can start permanent account deletion in the app through **Settings → Parent Zone → Delete account permanently**. A public account-deletion page must also be published at [public account-deletion HTTPS URL] with a working request method. The operator must confirm and publish the actual deletion timetable and any limited retention exceptions.

Deleting an English Adventure account does not delete the user's Google account.

## Security

Reasonable technical and organizational measures are used to protect account information. No online service can guarantee absolute security.

## Changes and contact

The operator may update this policy when the app or its data practices change. The current policy will be available at [public privacy-policy HTTPS URL]. For privacy questions or requests, contact [Public privacy/support email].
