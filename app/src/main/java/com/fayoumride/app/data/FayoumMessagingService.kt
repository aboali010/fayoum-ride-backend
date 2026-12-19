package com.fayoumride.app.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.fayoumride.app.MainActivity
import com.fayoumride.app.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives FCM pushes sent by the Cloud Functions in functions/ (new ride
 * offers for nearby online drivers, ride status changes for rider/driver).
 * Works when the app is closed; Firestore listeners alone cannot do that.
 */
class FayoumMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        saveToken(uid, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title
            ?: message.data["title"]
            ?: getString(R.string.app_name)
        val body = message.notification?.body
            ?: message.data["body"]
            ?: return
        showNotification(title, body, message.data["rideId"].orEmpty())
    }

    private fun saveToken(uid: String, token: String) {
        val db = FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
        db.collection("fcm_tokens").document(uid).set(
            mapOf(
                "token" to token,
                "platform" to "android",
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    private fun showNotification(title: String, body: String, rideId: String) {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Ride updates",
                NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "New ride offers and trip status changes" }
            manager.createNotificationChannel(channel)
        }
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_RIDE_ID, rideId)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            rideId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_map)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        manager.notify(rideId.hashCode(), notification)
    }

    companion object {
        private const val CHANNEL_ID = "rides"
        const val EXTRA_RIDE_ID = "rideId"
    }
}
