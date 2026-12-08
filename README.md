# Fayoum Ride (مشوار الفيوم)

Native Android ride-hailing app built with Kotlin, Jetpack Compose, Firebase Authentication and Cloud Firestore.

## Current app features

- Google Sign-In authentication.
- Free profile setup after Google sign-in; name and account type are required, Egyptian phone number is optional.
- No WhatsApp/SMS OTP is required by the onboarding flow. A phone number entered in the profile is **not** considered verified.
- Rider booking, fare estimates, vehicle categories, ride lifecycle and ratings.
- Driver registration, vehicle/license information, admin approval, online presence, ride offers and earnings summary.
- Admin dashboard, Arabic/English UI and Fayoum landmark map.

## Security changes

- Firestore rules deny access by default.
- Users cannot mark their own phone number as verified.
- Only approved, online drivers can query open ride offers.
- Ride acceptance requires an approved, online driver and a matching vehicle category.
- Driver license data remains restricted to its owner and administrators.
- Ride commission is constrained to the configured 5% rate in Firestore rules.
- Admin authorization is checked through verified admin identity or the protected `admins/{uid}` collection.

## Free-tier / no paid-provider dependency

The standard onboarding path uses Google Sign-In and does not call Akedly, SMS or WhatsApp OTP services. The Android app's local fare estimate and map do not require a paid routing provider.

Firebase and Google services still have quotas, billing policies and account-level configuration requirements. Free use is not an unlimited-cost guarantee: keep the Firebase project on an eligible no-cost plan, monitor usage, and do not enable paid billing or paid APIs unless you intentionally choose to. Firestore may stop serving requests when free quotas are exhausted.

## Important production limitations

This repository is not yet a complete Uber/DiDi-scale production service. Before public launch, add and verify server-authoritative ride pricing and dispatch, atomic one-active-ride constraints, abuse/rate limiting, driver document upload and review, location freshness/expiry, background location tracking with explicit consent, real road routing and ETA, push notifications, support/disputes, cancellation policy, privacy/data retention, monitoring and automated Android/Firebase emulator tests.

The canvas map and Haversine-based fare calculation are estimates, not turn-by-turn road navigation or guaranteed route distances. The 6 km dispatch radius must be enforced by trusted server logic before treating it as a production guarantee.

## Local verification

Use the repository's Gradle wrapper to build the Android app. Firestore rules tests require Node.js dependencies and a running Firestore emulator on the configured host/port. Tests have not been claimed as passing unless they are actually run in CI or locally.

## Configuration

- Keep `.env`, Firebase service configuration, signing keys and all private credentials out of Git.
- Never put provider secrets in Android `BuildConfig` or any client application.
- Use only public Firebase client configuration in the Android app; enforce access through Firebase Authentication and Firestore Security Rules.
