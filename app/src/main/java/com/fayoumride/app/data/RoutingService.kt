package com.fayoumride.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max
import kotlin.math.roundToInt

data class RouteEstimate(
    val distanceKm: Double,
    val durationMin: Int,
    /** true when distance/duration came from the road network, false for the straight-line estimate. */
    val isRoadRoute: Boolean
)

/**
 * Road distance/ETA via the public OSRM demo server (no API key).
 * The public server is best-effort and rate-limited; any failure, timeout or
 * implausible result falls back to the Haversine x road-factor estimate.
 * Fare pricing intentionally stays on the shared Haversine formula so the
 * client quote always matches the server-side fare function.
 */
object RoutingService {
    private const val TIMEOUT_MS = 4_000

    suspend fun estimate(from: FayoumPlace, to: FayoumPlace): RouteEstimate {
        val fallback = fallbackEstimate(from, to)
        return try {
            withContext(Dispatchers.IO) {
                val url = URL(
                    "https://router.project-osrm.org/route/v1/driving/" +
                        "${from.lng},${from.lat};${to.lng},${to.lat}?overview=false"
                )
                val connection = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    setRequestProperty("User-Agent", "FayoumRide/1.0 (Android)")
                }
                try {
                    if (connection.responseCode != HttpURLConnection.HTTP_OK) return@withContext fallback
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    val routes = JSONObject(body).optJSONArray("routes") ?: return@withContext fallback
                    if (routes.length() == 0) return@withContext fallback
                    val route = routes.getJSONObject(0)
                    val distanceKm = route.optDouble("distance", -1.0) / 1000.0
                    val durationMin = (route.optDouble("duration", -1.0) / 60.0).roundToInt()
                    // Sanity bounds for the Fayoum service area.
                    if (distanceKm !in 0.1..250.0 || durationMin !in 1..600) return@withContext fallback
                    RouteEstimate(
                        distanceKm = (distanceKm * 10.0).roundToInt() / 10.0,
                        durationMin = max(2, durationMin),
                        isRoadRoute = true
                    )
                } finally {
                    connection.disconnect()
                }
            }
        } catch (_: Exception) {
            fallback
        }
    }

    fun fallbackEstimate(from: FayoumPlace, to: FayoumPlace): RouteEstimate {
        val quote = FayoumCatalog.calculateQuote(from, to)
        return RouteEstimate(
            distanceKm = quote.km,
            durationMin = quote.durationMin,
            isRoadRoute = false
        )
    }
}
