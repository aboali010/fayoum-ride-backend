package com.example.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ServiceCompat
import com.example.R
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Location sharing is active only while an approved driver has explicitly switched Online.
 * The persistent notification makes background collection visible to the driver.
 */
class DriverLocationService : Service() {

    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val firestore by lazy {
        FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
    }
    private var driverUid: String? = null
    private var locationStarted = false

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val location = result.lastLocation ?: return
            val uid = driverUid ?: return
            val lat = location.latitude
            val lng = location.longitude
            val inServiceArea = lat in 29.10..29.60 && lng in 30.30..31.10

            val update = mutableMapOf<String, Any>(
                "lat" to lat,
                "lng" to lng,
                "lastLocationAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!inServiceArea) update["online"] = false

            firestore.collection("drivers").document(uid).update(update)
                .addOnSuccessListener {
                    if (!inServiceArea) stopTrackingAndService()
                }
                .addOnFailureListener {
                    // A failed heartbeat must not leave the driver discoverable indefinitely.
                    if (it is SecurityException) stopTrackingAndService()
                }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTrackingAndService()
            return START_NOT_STICKY
        }

        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        driverUid = user.uid

        val notification = buildNotification()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                0
            }
        )
        verifyDriverAndStart(user.uid)
        return START_NOT_STICKY
    }

    private fun verifyDriverAndStart(uid: String) {
        firestore.collection("drivers").document(uid).get()
            .addOnSuccessListener { snapshot ->
                if (!snapshot.exists() ||
                    snapshot.getString("status") != "approved" ||
                    snapshot.getBoolean("online") != true
                ) {
                    stopTrackingAndService()
                    return@addOnSuccessListener
                }
                startLocationUpdates()
            }
            .addOnFailureListener { stopTrackingAndService() }
    }

    @Suppress("MissingPermission")
    private fun startLocationUpdates() {
        if (locationStarted) return
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, UPDATE_INTERVAL_MS)
            .setMinUpdateIntervalMillis(MIN_UPDATE_INTERVAL_MS)
            .setMinUpdateDistanceMeters(20f)
            .build()
        try {
            fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
                .addOnSuccessListener { locationStarted = true }
                .addOnFailureListener { stopTrackingAndService() }
        } catch (_: SecurityException) {
            stopTrackingAndService()
        }
    }

    private fun stopTrackingAndService() {
        if (locationStarted) {
            fused.removeLocationUpdates(callback)
            locationStarted = false
        }
        driverUid?.let { uid ->
            firestore.collection("drivers").document(uid).update(
                mapOf(
                    "online" to false,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(): Notification =
        Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("مشاركة موقعك مفعّلة لأنك متصل لاستقبال الرحلات")
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Driver location",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Visible while an approved driver is online"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        if (locationStarted) {
            fused.removeLocationUpdates(callback)
            locationStarted = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "driver_location"
        private const val NOTIFICATION_ID = 4107
        private const val UPDATE_INTERVAL_MS = 15_000L
        private const val MIN_UPDATE_INTERVAL_MS = 10_000L
        private const val ACTION_START = "com.example.action.START_DRIVER_LOCATION"
        private const val ACTION_STOP = "com.example.action.STOP_DRIVER_LOCATION"

        fun start(context: Context) {
            val intent = Intent(context, DriverLocationService::class.java).setAction(ACTION_START)
            androidx.core.content.ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, DriverLocationService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
