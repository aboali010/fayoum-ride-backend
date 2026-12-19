package com.fayoumride.app.data

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class FayoumPlace(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val lat: Double,
    val lng: Double
)

enum class VehicleTier(
    val key: String,
    val labelAr: String,
    val labelEn: String,
    val baseFare: Double,
    val perKm: Double,
    val perMin: Double
) {
    MOTORCYCLE(
        key = "motorcycle",
        labelAr = "موتوسيكل",
        labelEn = "Motorcycle",
        baseFare = 5.0,
        perKm = 2.0,
        perMin = 0.2
    ),
    ECONOMY(
        key = "economy",
        labelAr = "عادية",
        labelEn = "Economy",
        baseFare = 8.0,
        perKm = 3.5,
        perMin = 0.3
    ),
    COMFORT(
        key = "comfort",
        labelAr = "مريحة",
        labelEn = "Comfort",
        baseFare = 12.0,
        perKm = 5.5,
        perMin = 0.5
    ),
    TAXI(
        key = "taxi",
        labelAr = "تاكسي",
        labelEn = "Taxi (Strict)",
        baseFare = 10.0,
        perKm = 4.0,
        perMin = 0.35
    );

    companion object {
        fun fromKey(key: String): VehicleTier =
            entries.firstOrNull { it.key == key } ?: ECONOMY
    }
}

data class VehicleQuote(
    val tier: VehicleTier,
    val priceEgp: Int
)

data class RideQuote(
    val km: Double,
    val durationMin: Int,
    val options: List<VehicleQuote>,
    /** true when km/durationMin come from road routing instead of the straight-line estimate. */
    val isRoadRoute: Boolean = false
)

object FayoumCatalog {
    const val COMMISSION_RATE = 0.05
    const val DRIVER_DISPATCH_RADIUS_KM = 6.0
    const val ROAD_FACTOR = 1.3

    // Exact places ported from server.js PLACES
    val PLACES: List<FayoumPlace> = listOf(
        FayoumPlace("station", "محطة قطار الفيوم", "Fayoum Train Station", 29.3084, 30.8418),
        FayoumPlace("cairo_stand", "موقف القاهرة", "Cairo Bus Stand", 29.3100, 30.8400),
        FayoumPlace("hospital", "مستشفى الفيوم العام", "Fayoum General Hospital", 29.3105, 30.8440),
        FayoumPlace("university", "جامعة الفيوم", "Fayoum University", 29.3190, 30.8700),
        FayoumPlace("sinnuris", "سنورس", "Sinnuris", 29.4134, 30.8664),
        FayoumPlace("itsa", "إطسا", "Itsa", 29.2333, 30.8500),
        FayoumPlace("tamiya", "طامية", "Tamiya", 29.4833, 30.9667),
        FayoumPlace("tunis", "قرية تونس", "Tunis Village", 29.4678, 30.5844),
        FayoumPlace("qarun", "بحيرة قارون", "Lake Qarun", 29.4700, 30.6000),
        FayoumPlace("rayan", "وادي الريان", "Wadi El Rayan", 29.1800, 30.3800)
    )

    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2.0)
        return 2.0 * r * asin(sqrt(a))
    }

    fun calculateQuote(from: FayoumPlace, to: FayoumPlace): RideQuote {
        val rawKm = haversineKm(from.lat, from.lng, to.lat, to.lng)
        val adjustedKm = max(0.5, rawKm * ROAD_FACTOR)
        val roundedKm = (adjustedKm * 10.0).roundToInt() / 10.0
        val durationMin = max(2, (adjustedKm * 3.0).roundToInt())

        val options = VehicleTier.entries.map { tier ->
            val rawPrice = tier.baseFare + (tier.perKm * adjustedKm) + (tier.perMin * durationMin)
            val roundedPrice = max(tier.baseFare.roundToInt(), rawPrice.roundToInt())
            VehicleQuote(tier = tier, priceEgp = roundedPrice)
        }
        return RideQuote(km = roundedKm, durationMin = durationMin, options = options)
    }

    fun calculateRequestFare(from: FayoumPlace, to: FayoumPlace, tier: VehicleTier): Int {
        val quote = calculateQuote(from, to)
        return quote.options.firstOrNull { it.tier == tier }?.priceEgp ?: tier.baseFare.roundToInt()
    }

    fun customMapPlace(lat: Double, lng: Double): FayoumPlace {
        val clampedLat = lat.coerceIn(29.13, 29.53)
        val clampedLng = lng.coerceIn(30.33, 31.02)
        val nearest = PLACES.minByOrNull { haversineKm(clampedLat, clampedLng, it.lat, it.lng) }
        val distKm = nearest?.let { haversineKm(clampedLat, clampedLng, it.lat, it.lng) } ?: 99.0
        val latStr = ((clampedLat * 1000.0).roundToInt() / 1000.0).toString()
        val lngStr = ((clampedLng * 1000.0).roundToInt() / 1000.0).toString()

        val nameAr = if (nearest != null && distKm <= 0.5) {
            nearest.nameAr
        } else if (nearest != null) {
            "قرب ${nearest.nameAr} ($latStr, $lngStr)"
        } else {
            "نقطة على الخريطة ($latStr, $lngStr)"
        }

        val nameEn = if (nearest != null && distKm <= 0.5) {
            nearest.nameEn
        } else if (nearest != null) {
            "Near ${nearest.nameEn} ($latStr, $lngStr)"
        } else {
            "Map Pin ($latStr, $lngStr)"
        }

        return FayoumPlace(
            id = "custom_${latStr}_${lngStr}",
            nameAr = nameAr,
            nameEn = nameEn,
            lat = clampedLat,
            lng = clampedLng
        )
    }

    fun isValidEgyptianPhone(phone: String): Boolean =
        Regex("^01\\d{9}$").matches(phone.trim())
}
