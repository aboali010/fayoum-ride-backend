package com.fayoumride.app.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await

object LocationHelper {
    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentGpsLocation(context: Context): Result<Pair<Double, Double>> {
        if (!hasLocationPermission(context)) {
            return Result.failure(SecurityException("LOCATION_PERMISSION_DENIED"))
        }
        return runCatching {
            val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
            val cts = CancellationTokenSource()
            val fresh = runCatching {
                client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await()
            }.getOrNull()
            val location = fresh ?: client.lastLocation.await()
                ?: throw IllegalStateException("GPS_UNAVAILABLE")
            if (LocationIntegrity.isMockLocation(location)) {
                throw IllegalStateException("MOCK_LOCATION_REJECTED")
            }
            location.latitude to location.longitude
        }
    }
}
