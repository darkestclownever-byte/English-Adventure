# 🔧 Firebase Console Setup Guide (Required — ~5 minutes)

The app code is complete and running on your device, but Google Sign-In and Firestore
need one-time console configuration. The device test showed exactly 2 blockers.

---

## ❌ Blocker 1: SHA-1 Mismatch (causes DEVELOPER_ERROR on sign-in)

Your `google-services.json` contains fingerprint `4d2df7dd...`, but your PC's debug
keystore is actually:

```
SHA-1: F9:EA:FB:8F:71:FA:73:7F:11:03:D3:C0:6B:F9:83:61:A4:04:69:F4
```

### Fix
1. Open [Firebase Console](https://console.firebase.google.com/) → project **english-adventure-4d5b4**
2. ⚙️ **Project Settings** → **General** → scroll to **Your apps** → select the Android app
3. Click **Add fingerprint** → paste the SHA-1 above → **Save**
4. Click **Download google-services.json** (re-download!)
5. Replace the file at `app/google-services.json` in the project
6. Also make sure **Authentication → Sign-in method → Google** is **Enabled**
   (if asked for support email, provide any email)

---

## ❌ Blocker 2: Firestore Not Created (causes PERMISSION_DENIED / API disabled)

Logcat: *"Cloud Firestore API has not been used in project ... or it is disabled"*

### Fix
1. Firebase Console → left menu **Firestore Database** → **Create database**
2. Location: `asia-south1` (Mumbai) recommended
3. Start in **Production mode** (security rules come from our repo file)
4. After creation → **Rules** tab → copy-paste the entire content of
   [firestore.rules](file:///C:/Users/Kartik%20tyagi/AndroidStudioProjects/EnglishAdventure/firestore.rules)
   from the project root → **Publish**
   (Or deploy via CLI later: `firebase deploy --only firestore:rules`)

---

## ⚙️ Optional (recommended, can skip for now)

| Item | Steps |
|---|---|
| **App Check debug token** | Console → App Check → Apps → your Android app → **Manage debug tokens** → add `17bc44d6-061c-4681-96b3-e03a9bf65035`. Not required until you turn on enforcement. |
| **Cloud Functions (bots + server-authoritative rewards)** | From project root: `cd functions && npm install && npx tsc && cd .. && firebase deploy --only functions`. Needs Blaze plan + `npm` + `firebase-tools`. The game fully works without them (bots simply won't appear on leaderboards). |

---

## ✅ After you finish
Tell me **"ho gaya"** — I will:
1. Rebuild + reinstall the app
2. Complete the full E2E test: login → profile → home → lesson → quiz → result →
   games → leaderboard → verify data in Firestore
