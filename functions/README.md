# Fayoum Ride — Cloud Functions

Server-side backend for the Fayoum Ride Android app (Firebase project
**`fayoum-ride`**). It exists so fares cannot be tampered with from the
client, and so drivers/riders get push notifications even when the app is
closed.

| Function | Type | What it does |
|---|---|---|
| `quoteFare` | Callable (auth required) | Returns `{price, commission, distanceKm, durationMin, currency: 'EGP', source: 'server'}` computed with the exact `FayoumCatalog` formula. |
| `requestRide` | Callable (auth required) | Creates `rides/{rideId}` with **server-computed** price/commission (any client-sent price is ignored), `status: 'searching'`, `riderId` = caller uid, server timestamps. Returns `{rideId, price, commission}`. |
| `onRideCreated` | Firestore trigger | On a new `searching` ride, pushes to online, approved drivers of the same `vehicleType` within 6 km whose `lastLocationAt` is fresh (≤ 150 s). |
| `onRideUpdated` | Firestore trigger | On status change, pushes to the rider (`accepted` / `arrived` / `started` / `completed` / `cancelled`) and to the driver on `cancelled`. |

Notification text is Arabic + English; the FCM data payload is
`{type, rideId, status, ...}` plus `titleAr/titleEn/bodyAr/bodyEn` so the
app can render its own UI. Dead FCM tokens
(`messaging/registration-token-not-registered`,
`messaging/invalid-registration-token`) are pruned by deleting their
`fcm_tokens/{uid}` doc. Missing tokens are skipped silently — never an error.

## Assumptions the app/rules must match

- **FCM tokens:** `fcm_tokens/{uid}` = `{ token: string, platform: string, updatedAt: timestamp }`,
  one doc per user. The app must write/refresh this doc (and delete it on
  sign-out); security rules should let a user write only their own doc.
  Functions read it via the Admin SDK, which bypasses rules.
- **Drivers:** `drivers/{uid}` has `status` (`pending`/`approved`/`suspended`),
  `online` (bool), `lat`, `lng`, `lastLocationAt` (timestamp), `vehicleType`
  (`motorcycle`/`economy`/`comfort`/`taxi`). A driver whose location is older
  than 150 s is treated as offline for dispatch pushes.
- **Callable input** (both functions):
  `{ fromLat, fromLng, toLat, toLng, vehicle, fromName, toName, riderName? }`
  (names only required for `requestRide`). Coordinates must be within
  lat 28–32 / lng 29–33. Nested `{from:{lat,lng,name}, to:{...}}` and
  `vehicleType` as an alias of `vehicle` are also accepted.
- **Region:** all functions deploy to **`europe-west1`**. The Android client
  must call them in that region, e.g.
  `FirebaseFunctions.getInstance("europe-west1")`, or calls will 404.
- **Named Firestore database:** this project does **not** use `(default)`.
  The database id `ai-studio-android-fayoumri-63d896de-eaef-4ff9-9fe0-c7f99e0b95f1`
  (from `app/src/main/res/values/firebase_applet_config.xml`) is used for the
  Admin SDK (`getFirestore(databaseId)`) and for both triggers (the
  `database` trigger option). If the database is ever recreated, update
  `DATABASE_ID` in `index.js` (or set the `FIRESTORE_DATABASE_ID` env var),
  the Android config XML, and `firebase.json` together — otherwise the
  triggers will silently listen to the wrong database.

## Before you deploy (one-time)

1. **Blaze plan required.** Cloud Functions (2nd gen) does not run on the
   free Spark plan. In the [Firebase console](https://console.firebase.google.com/)
   open project `fayoum-ride` → ⚙️ → *Usage and billing* → upgrade to
   **Blaze (pay as you go)** and attach a billing account.
   ⚠️ **Cost warning:** Blaze has no hard spending cap. Set a budget alert
   immediately (Google Cloud console → *Billing* → *Budgets & alerts*,
   e.g. alert at $5 / $10 / $25). At Fayoum Ride's scale the expected cost
   is near zero — 2nd-gen functions include a monthly free quota
   (2M invocations), FCM itself is free, and `maxInstances: 10` caps
   runaway scaling — but Firestore reads/writes, Cloud Run, Artifact
   Registry image storage, and log ingestion are all billable beyond their
   free tiers, and a bug or abuse loop can generate real charges. The
   budget alert is your safety net; check *Usage and billing* weekly at first.
2. **Install tools:** Node.js **20** (the runtime pinned in `package.json`)
   and the Firebase CLI: `npm install -g firebase-tools`.
3. **Log in and select the project:**
   ```bash
   firebase login
   firebase use fayoum-ride
   ```
4. **Merge the functions config into the repo-root `firebase.json`**
   (keep the existing `firestore` section — add this alongside it; without
   it, `firebase deploy --only functions` finds nothing to deploy):
   ```json
   "functions": [
     {
       "source": "functions",
       "codebase": "default",
       "runtime": "nodejs20",
       "ignore": ["node_modules", ".git", "*.log"]
     }
   ]
   ```
5. **Install dependencies:**
   ```bash
   cd functions
   npm install
   npm test        # pure fare unit tests, no Firebase packages needed
   cd ..
   ```
   No service-account key or secret is needed anywhere — deployed functions
   authenticate to Firestore/FCM automatically inside the project. Never
   commit a service-account JSON file.

## Deploy

From the **repo root** (where `firebase.json` lives):

```bash
firebase deploy --only functions
```

First deploy takes a few minutes (it enables Cloud Functions, Cloud Run,
Cloud Build, Artifact Registry, and Eventarc APIs for you). Re-running the
same command redeploys after code changes. To remove everything:
`firebase functions:delete quoteFare requestRide onRideCreated onRideUpdated --region europe-west1`.

## Verify it works

1. Firebase console → *Functions*: `quoteFare`, `requestRide`,
   `onRideCreated`, `onRideUpdated` are listed in `europe-west1`.
2. Logs: `firebase functions:log` (or console → *Functions* → *Logs*).
   A successful ride request logs `requestRide: ride created`, and dispatch
   logs `onRideCreated: dispatch push done` with candidate/nearby/sent counts.
3. End-to-end: sign in as a rider in the app and request a ride; the
   `rides` doc in the **named** database should appear with the
   server-computed `price`/`commission`. Then sign in as an approved,
   online driver of the same vehicle type within 6 km (with a fresh
   location and an `fcm_tokens/{uid}` doc) and request another ride — the
   driver phone should get the "طلب رحلة جديد / New ride request" push.
   Accept/arrive/start/complete/cancel the ride and check the rider gets
   each status push.
4. Sanity check auth: calling `quoteFare`/`requestRide` while signed out
   must fail with `unauthenticated`; sending a fake `price: 1` in the
   request must have no effect on the stored fare.

## Local development

```bash
cd functions
npm test                          # node --test, fare logic only
npm run serve                     # firebase emulators:start --only functions
npm run logs                      # firebase functions:log
```

Note: the emulator only exercises the Firestore triggers if the Firestore
emulator is also running against the named database; callable functions can
be tested against the emulator on their own.

## App Check (do this after the client ships it)

Enforcement is currently **off** (`enforceAppCheck: false` in `index.js`)
so existing app builds keep working. Once the app includes Firebase App
Check with Play Integrity and the console (*App Check* → *APIs*) shows
verified requests from real builds, flip `enforceAppCheck` to `true`,
redeploy, and watch the logs. Flipping it **before** the client sends App
Check tokens will reject every callable request. Firestore triggers are
not affected by App Check.

## Known limitations / notes

- `requestRide` is not idempotent: a double-tap that fires two calls creates
  two rides. The client should disable the request button while a call is
  in flight (or we can add a client-generated idempotency key later).
- Dispatch push caps: at most 200 drivers are queried and the nearest 100
  are notified, to bound cost. The equality-only driver query needs no
  composite index.
- One FCM token per user (latest device wins). Multi-device would need a
  `fcm_tokens/{uid}/devices/{deviceId}` subcollection.
- Old container images accumulate in Artifact Registry after each deploy
  and are billable storage; set a cleanup policy there if costs appear.
