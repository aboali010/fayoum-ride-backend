package com.fayoumride.app.data

import android.location.Location
import android.os.Build

/**
 * Client-side GPS integrity heuristics for driver heartbeats.
 *
 * These raise the bar against casual location spoofing (mock-location apps,
 * teleporting coordinates) but are NOT proof of location: a modified client
 * can bypass them. Strong assurance needs Play Integrity / App Check
 * attestation plus server-side plausibility checks, which remain launch
 * blockers documented in docs/LAUNCH_READINESS_AR.md.
 */
object LocationIntegrity {
    /** Fixes worse than this are too imprecise for 6 km dispatch decisions. */
    const val MAX_ACCURACY_METERS = 150f

    /** Sustained speed above this between heartbeats is treated as a teleport. */
    const val MAX_PLAUSIBLE_SPEED_KMH = 160.0

    /** Small movements are always plausible (GPS jitter while parked). */
    const val JITTER_ALLOWANCE_KM = 0.3

    fun isMockLocation(location: Location): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            location.isMock
        } else {
            @Suppress("DEPRECATION")
            location.isFromMockProvider
        }

    fun isAcceptableFix(location: Location): Boolean {
        if (isMockLocation(location)) return false
        if (location.hasAccuracy() && location.accuracy > MAX_ACCURACY_METERS) return false
        return true
    }

    fun isPlausibleJump(
        previousLat: Double,
        previousLng: Double,
        previousTimeMs: Long,
        lat: Double,
        lng: Double,
        timeMs: Long
    ): Boolean {
        val distanceKm = FayoumCatalog.haversineKm(previousLat, previousLng, lat, lng)
        if (distanceKm <= JITTER_ALLOWANCE_KM) return true
        val elapsedHours = (timeMs - previousTimeMs).coerceAtLeast(1_000L) / 3_600_000.0
        return distanceKm / elapsedHours <= MAX_PLAUSIBLE_SPEED_KMH
    }
}
