package com.fayoumride.app.data

import android.util.Log
import androidx.annotation.Keep
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

@Keep
@IgnoreExtraProperties
data class UserProfileFs(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val phone: String = "",
    val role: String = "rider",
    val phoneVerified: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DriverProfileFs(
    @DocumentId val id: String = "",
    val driverId: String = "",
    val displayName: String = "",
    val vehicleModel: String = "",
    val vehicleColor: String = "",
    val plate: String = "",
    val vehicleCondition: String = "",
    val vehicleType: String = "economy",
    val status: String = "pending",
    val online: Boolean = false,
    val lat: Double = 29.3084,
    val lng: Double = 30.8418,
    val lastLocationAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DriverLicenseFs(
    @DocumentId val id: String = "",
    val driverId: String = "",
    val phone: String = "",
    val driverName: String = "",
    val licenseName: String = "",
    val driverLicenseNumber: String = "",
    val vehicleLicenseNumber: String = "",
    val vehicleModel: String = "",
    val vehicleColor: String = "",
    val plate: String = "",
    val vehicleCondition: String = "",
    val vehicleType: String = "economy",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RideFs(
    @DocumentId val id: String = "",
    val riderId: String = "",
    val riderName: String = "",
    val driverId: String? = null,
    val driverName: String? = null,
    val fromName: String = "",
    val toName: String = "",
    val fromLat: Double = 0.0,
    val fromLng: Double = 0.0,
    val toLat: Double = 0.0,
    val toLng: Double = 0.0,
    val vehicle: String = "economy",
    val price: Double = 0.0,
    val commission: Double = 0.0,
    val status: String = "searching",
    val rating: Int? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    val acceptedAt: Timestamp? = null,
    val finishedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SupportTicketFs(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val userRole: String = "rider",
    val subject: String = "",
    val message: String = "",
    val status: String = "open",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DriverDocumentsFs(
    @DocumentId val id: String = "",
    val driverId: String = "",
    val driverLicensePath: String = "",
    val vehicleLicensePath: String = "",
    val nationalIdPath: String = "",
    val status: String = "pending",
    val reviewNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class CombinedDriverAdminRow(
    val driver: DriverProfileFs,
    val license: DriverLicenseFs?,
    val documents: DriverDocumentsFs? = null,
    val avgRating: Double? = null,
    val ratedCount: Int = 0,
    val completedCount: Int = 0
)

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = Firebase.auth.currentUser
    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}
