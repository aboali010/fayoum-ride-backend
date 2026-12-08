# Fayoum Ride (مشوار الفيوم)

Android ride-hailing app built with Kotlin, Jetpack Compose, Firebase Authentication and Cloud Firestore.

## Existing app features retained

- Google Sign-In and free profile setup without WhatsApp/SMS OTP.
- Optional phone number; a phone entered without verification is never marked verified.
- Rider booking, vehicle categories, fare estimates, ride status, cancellation before trip start and ratings.
- Driver registration, license details, admin approval, online presence, ride offers and earnings summary.
- Admin dashboard, Arabic/English UI and the Fayoum landmark map.

## Security and operations implemented in this branch

- Firestore rules deny access by default and protect user, driver-license and support-ticket data.
- Users cannot mark their own phone number as verified.
- Only approved online drivers with a recent GPS heartbeat can read ride offers.
- Ride acceptance checks vehicle category, a recent GPS heartbeat and a six-kilometre pickup radius.
- The six-kilometre gate is checked again by Firestore rules using a local planar approximation suitable for the Fayoum area.
- An atomic Firestore lock prevents a driver from accepting a second active ride. The lock is released in the same transaction that completes or cancels the trip.
- Drivers share GPS while online through an Android location foreground service with an ongoing notification. The service stops on sign-out/offline and publishes a heartbeat about once per minute.
- Stale driver locations are hidden from rider availability and cannot be used to accept a trip.
- Riders and drivers can submit support tickets; only administrators can read the complete queue and resolve tickets.
- Riders and assigned drivers can cancel a trip before it starts; started trips cannot be cancelled through this flow.
- GitHub Actions checks Firestore rules and compiles a debug APK. The build job uses an ephemeral placeholder Firebase config only to validate compilation; it is not a working Firebase configuration.

## No-cost design and important limits

The default sign-in flow does not call Akedly, SMS or WhatsApp providers. Local fare estimates and the existing canvas map do not require a paid maps API. Firestore, Firebase Authentication, GitHub Actions and FCM have quotas or plan requirements; free use is limited, not unlimited. Do not enable billing or paid APIs unless you explicitly decide to.

## Not yet production-complete

The following cannot honestly be claimed as complete with the current client-only Firebase architecture and a strict zero-payment requirement:

1. **Server-authoritative fare and dispatch:** the current fare is still calculated by the Android client. Firestore rules check bounds and the 5% commission relationship, but cannot independently reproduce the full Haversine/time-based fare formula. A trusted server is required to prevent modified clients from changing prices.
2. **Anti-spoof location:** the foreground service reports device GPS and Firestore checks heartbeat freshness and approximate distance. A modified client can still forge location; a trusted server and device integrity attestation are required for strong anti-fraud.
3. **Real road maps and ETA:** the canvas map and Haversine estimate are not road routing. No public routing/tile server is embedded as a production dependency because public demo endpoints do not provide a dependable commercial SLA.
4. **Driver document images:** license numbers and details are stored with restricted Firestore access, but secure image upload/review storage is not configured. Firebase Storage availability and billing requirements depend on the Firebase project and bucket plan.
5. **Remote push notifications:** Firestore real-time listeners update the app while connected. Sending reliable push notifications after the app is closed requires a trusted message sender/backend.
6. **Production monitoring and abuse controls:** CI and rules tests are present, but Crashlytics/App Check configuration, server-side rate limiting, operational alerting and a security review on the live Firebase project remain necessary.

## Build and verification

- Android build: `./gradlew assembleDebug --no-daemon`.
- Firestore rules tests: `npx firebase emulators:exec --only firestore --project demo-no-project "node --test firestore.test.js"`.
- GitHub Actions uses a temporary dummy `google-services.json` only for compile-time resource generation. The real Firebase project file must be supplied locally and must not be committed if it contains project-specific configuration that the owner does not want public.
- A green CI build proves compilation only; it does not prove that Google Sign-In, Firestore access, background location or Play Store policy configuration work on a real device.

## Configuration and privacy

- Keep service-account keys, signing keys, OAuth secrets and private provider credentials out of Git.
- Do not put privileged credentials in the Android app.
- Review data retention and delete driver identity documents when no longer legally or operationally required.


## Launch readiness and publication plan

See [the Arabic launch checklist](docs/LAUNCH_READINESS_AR.md) for the legal/compliance blockers, store fees, payment options, competitor desk research, install steps, and the staged marketing plan. The app remains a test build until those items are closed.
