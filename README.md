# Fayoum Ride (مشوار الفيوم) — Android App

Native Kotlin + Jetpack Compose ride-hailing application for Al-Fayoum Governorate, rewritten from `fayoum-ride-backend`.

## Features Ported
- **OTP Authentication (`AuthScreen`)**: Egyptian mobile number validation (`01xxxxxxxxx`), role selection (`Rider` / `Driver`), and 4-digit OTP verification persisted in Room (`otps` & `users` tables) with local OTP preview.
- **Rider Booking & Live Quotes (`RiderScreen`)**:
  - Interactive Al-Fayoum Oasis map canvas (`FayoumOasisMap`) displaying all 10 Fayoum landmarks (`PLACES`), route arcs, and live online driver pins.
  - Haversine distance + 1.3x road factor fare estimation across all 3 vehicle tiers (`توك توك`, `عربية عادية`, `عربية مريحة`).
  - Ride request lifecycle (`searching` -> `accepted` -> `arrived` -> `started` -> `completed` / `cancelled`) and 5-star ride rating.
- **Driver Dispatch & Earnings (`DriverScreen`)**:
  - Vehicle & license registration (`license_name`, `driver_license_number`, `vehicle_license_number`, `vehicle_model`, `vehicle_color`, `plate`, `vehicle_condition`, `vehicle_type`) with Admin approval gate.
  - Online presence & Fayoum landmark GPS hub updates, incoming ride offer acceptance, trip progression controls, and earnings summary with 5% platform commission calculation.
- **Admin Dashboard (`AdminScreen`)**:
  - Key-gated (`dev-admin`) management panel ported from `public/admin.html` with platform stats and driver approval/suspension actions.
- **Bilingual Support**: Instant English / Arabic (`عربي`) toggle with RTL/LTR layout switching.

## Stubbed / Local Behavior
- **SMS/WhatsApp OTP & External Routing**: Akedly WhatsApp OTP and OpenRouteService external HTTP calls are replaced with local OTP generation and Haversine + 1.3x road-factor pricing so the app works completely offline on-device via Room.
- **Real-time Socket.io**: Replaced with reactive Room `Flow` streams across Rider, Driver, and Admin views.
