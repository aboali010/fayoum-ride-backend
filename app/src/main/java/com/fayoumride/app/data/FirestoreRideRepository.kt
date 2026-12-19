package com.fayoumride.app.data

import android.content.Context
import android.net.Uri
import com.fayoumride.app.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.storage.FirebaseStorage
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class FirestoreRideRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> Flow<T>.wrapFirestoreErrors(
        operationType: OperationType,
        path: String,
        expectedUid: String? = null
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val currentUid = auth.currentUser?.uid
        val shouldLog = currentUid != null && (expectedUid == null || expectedUid == currentUid)
        if (shouldLog) {
            handleFirestoreError(firestoreError ?: error, operationType, path)
        }
        throw error
    }

    // --- Admin authorization check ---

    suspend fun checkIsAdmin(uid: String): Boolean {
        val current = auth.currentUser ?: return false
        if (current.uid != uid) return false
        if (current.isEmailVerified && current.email.equals(ADMIN_EMAIL, ignoreCase = true)) {
            return true
        }
        return try {
            db.collection("admins").document(uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    // --- Real-time Firestore observation streams ---

    fun observeUser(userId: String): Flow<UserProfileFs?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(UserProfileFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .wrapFirestoreErrors(OperationType.GET, path, uid)
        )
    }

    fun observeDriver(driverId: String): Flow<DriverProfileFs?> = flow {
        val uid = requireUserId()
        check(uid == driverId) { "Signed-in user mismatch" }
        val path = "drivers/$driverId"
        emitAll(
            db.collection("drivers").document(driverId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(DriverProfileFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .wrapFirestoreErrors(OperationType.GET, path, uid)
        )
    }

    fun observeDriverLicense(driverId: String): Flow<DriverLicenseFs?> = flow {
        val uid = requireUserId()
        check(uid == driverId) { "Signed-in user mismatch" }
        val path = "driver_licenses/$driverId"
        emitAll(
            db.collection("driver_licenses").document(driverId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(DriverLicenseFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .wrapFirestoreErrors(OperationType.GET, path, uid)
        )
    }

    fun observeOnlineApprovedDrivers(): Flow<List<DriverProfileFs>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("drivers")
                .whereEqualTo("status", "approved")
                .whereEqualTo("online", true)
                .snapshots()
                .map { qs ->
                    val now = System.currentTimeMillis()
                    qs.toObjects(DriverProfileFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { driver ->
                            val heartbeat = driver.lastLocationAt?.toDate()?.time ?: 0L
                            heartbeat in (now - 150_000L)..now
                        }
                }
                .wrapFirestoreErrors(OperationType.LIST, "drivers", uid)
        )
    }

    fun observeRiderRides(riderId: String): Flow<List<RideFs>> = flow {
        val uid = requireUserId()
        check(uid == riderId) { "Signed-in user mismatch" }
        emitAll(
            db.collection("rides")
                .whereEqualTo("riderId", riderId)
                .snapshots()
                .map { qs ->
                    qs.toObjects(RideFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .wrapFirestoreErrors(OperationType.LIST, "rides", uid)
        )
    }

    fun observeDriverRides(driverId: String): Flow<List<RideFs>> = flow {
        val uid = requireUserId()
        check(uid == driverId) { "Signed-in user mismatch" }
        emitAll(
            db.collection("rides")
                .whereEqualTo("driverId", driverId)
                .snapshots()
                .map { qs ->
                    qs.toObjects(RideFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .wrapFirestoreErrors(OperationType.LIST, "rides", uid)
        )
    }

    fun observeSearchingRides(): Flow<List<RideFs>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("rides")
                .whereEqualTo("status", "searching")
                .snapshots()
                .map { qs ->
                    qs.toObjects(RideFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .wrapFirestoreErrors(OperationType.LIST, "rides", uid)
        )
    }

    // --- Admin-only collection streams (collect ONLY when isAdmin == true) ---

    fun observeAllUsers(): Flow<List<UserProfileFs>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("users")
                .snapshots()
                .map { qs ->
                    qs.toObjects(UserProfileFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .wrapFirestoreErrors(OperationType.LIST, "users", uid)
        )
    }

    fun observeAllDrivers(): Flow<List<DriverProfileFs>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("drivers")
                .snapshots()
                .map { qs ->
                    val statusOrder = mapOf("pending" to 0, "approved" to 1, "suspended" to 2)
                    qs.toObjects(DriverProfileFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareBy<DriverProfileFs> { statusOrder[it.status] ?: 3 }
                                .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
                        )
                }
                .wrapFirestoreErrors(OperationType.LIST, "drivers", uid)
        )
    }

    fun observeAllDriverLicenses(): Flow<List<DriverLicenseFs>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("driver_licenses")
                .snapshots()
                .map { qs ->
                    qs.toObjects(DriverLicenseFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .wrapFirestoreErrors(OperationType.LIST, "driver_licenses", uid)
        )
    }

    fun observeAllRides(): Flow<List<RideFs>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("rides")
                .snapshots()
                .map { qs ->
                    qs.toObjects(RideFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .wrapFirestoreErrors(OperationType.LIST, "rides", uid)
        )
    }

    suspend fun saveVerifiedUserProfile(
        userId: String,
        name: String,
        phone: String,
        role: String
    ): Result<UserProfileFs> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val normalizedRole = if (role == "driver") "driver" else "rider"
            val googleFallbackName = auth.currentUser?.displayName?.trim().orEmpty()
            val sanitizedName = name.trim()
                .ifEmpty { googleFallbackName }
                .ifEmpty { if (normalizedRole == "driver") "سواق الفيوم" else "راكب الفيوم" }
                .take(80)
            val cleanPhone = phone.trim().take(20)

            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "name" to sanitizedName,
                        "phone" to cleanPhone,
                        "role" to normalizedRole,
                        "phoneVerified" to (existing.getBoolean("phoneVerified") ?: false),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to sanitizedName,
                        "phone" to cleanPhone,
                        "role" to normalizedRole,
                        "phoneVerified" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val saved = docRef.get().await()
                .toObject(UserProfileFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: UserProfileFs(
                    id = uid,
                    userId = uid,
                    name = sanitizedName,
                    phone = cleanPhone,
                    role = normalizedRole,
                    phoneVerified = false
                )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun switchUserRole(userId: String, newRole: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val normalized = if (newRole == "driver") "driver" else "rider"
            db.collection("users").document(uid).update(
                mapOf(
                    "role" to normalized,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Driver Registration & Presence ---

    suspend fun registerDriverVehicle(
        userId: String,
        driverDisplayName: String,
        driverPhone: String,
        licenseName: String,
        driverLicenseNumber: String,
        vehicleLicenseNumber: String,
        vehicleModel: String,
        vehicleColor: String,
        plate: String,
        vehicleCondition: String,
        vehicleType: String,
        lat: Double,
        lng: Double
    ): Result<Unit> {
        if (
            licenseName.isBlank() ||
            driverLicenseNumber.isBlank() ||
            vehicleLicenseNumber.isBlank() ||
            vehicleModel.isBlank() ||
            vehicleColor.isBlank() ||
            plate.isBlank() ||
            vehicleCondition.isBlank()
        ) {
            return Result.failure(IllegalArgumentException("VEHICLE_FIELDS_REQUIRED"))
        }

        val driverPath = "drivers/$userId"
        val licensePath = "driver_licenses/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }

            val cleanDisplayName = driverDisplayName.trim().ifEmpty { licenseName.trim() }.take(80)
            val cleanPhone = driverPhone.trim().take(20)
            val cleanLicenseName = licenseName.trim().take(80)
            val cleanDriverLic = driverLicenseNumber.trim().take(40)
            val cleanVehicleLic = vehicleLicenseNumber.trim().take(40)
            val cleanModel = vehicleModel.trim().take(80)
            val cleanColor = vehicleColor.trim().take(40)
            val cleanPlate = plate.trim().take(30)
            val cleanCondition = vehicleCondition.trim().take(40)
            val cleanType = if (vehicleType in listOf("motorcycle", "economy", "comfort", "taxi")) vehicleType else "economy"
            val boundedLat = lat.coerceIn(28.0, 32.0)
            val boundedLng = lng.coerceIn(29.0, 33.0)

            val driverRef = db.collection("drivers").document(uid)
            val licenseRef = db.collection("driver_licenses").document(uid)
            val existingDriver = driverRef.get().await()
            val existingLicense = licenseRef.get().await()

            val batch = db.batch()
            if (existingDriver.exists()) {
                batch.update(
                    driverRef,
                    mapOf(
                        "displayName" to cleanDisplayName,
                        "vehicleModel" to cleanModel,
                        "vehicleColor" to cleanColor,
                        "plate" to cleanPlate,
                        "vehicleCondition" to cleanCondition,
                        "vehicleType" to cleanType,
                        "status" to "pending",
                        "online" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    driverRef,
                    mapOf(
                        "driverId" to uid,
                        "displayName" to cleanDisplayName,
                        "vehicleModel" to cleanModel,
                        "vehicleColor" to cleanColor,
                        "plate" to cleanPlate,
                        "vehicleCondition" to cleanCondition,
                        "vehicleType" to cleanType,
                        "status" to "pending",
                        "online" to false,
                        "lat" to boundedLat,
                        "lng" to boundedLng,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            if (existingLicense.exists()) {
                batch.update(
                    licenseRef,
                    mapOf(
                        "phone" to cleanPhone,
                        "driverName" to cleanDisplayName,
                        "licenseName" to cleanLicenseName,
                        "driverLicenseNumber" to cleanDriverLic,
                        "vehicleLicenseNumber" to cleanVehicleLic,
                        "vehicleModel" to cleanModel,
                        "vehicleColor" to cleanColor,
                        "plate" to cleanPlate,
                        "vehicleCondition" to cleanCondition,
                        "vehicleType" to cleanType,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    licenseRef,
                    mapOf(
                        "driverId" to uid,
                        "phone" to cleanPhone,
                        "driverName" to cleanDisplayName,
                        "licenseName" to cleanLicenseName,
                        "driverLicenseNumber" to cleanDriverLic,
                        "vehicleLicenseNumber" to cleanVehicleLic,
                        "vehicleModel" to cleanModel,
                        "vehicleColor" to cleanColor,
                        "plate" to cleanPlate,
                        "vehicleCondition" to cleanCondition,
                        "vehicleType" to cleanType,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "$driverPath + $licensePath")
            Result.failure(e)
        }
    }

    suspend fun setDriverOnline(userId: String, online: Boolean, lat: Double, lng: Double): Result<Unit> {
        val path = "drivers/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val docRef = db.collection("drivers").document(uid)
            val snap = docRef.get().await()
            val status = snap.getString("status")
            if (!snap.exists() || status != "approved") {
                return Result.failure(IllegalStateException("NOT_APPROVED"))
            }
            docRef.update(
                mapOf(
                    "online" to online,
                    "lat" to lat.coerceIn(28.0, 32.0),
                    "lng" to lng.coerceIn(29.0, 33.0),
                    "lastLocationAt" to FieldValue.delete(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateDriverLocation(userId: String, online: Boolean, lat: Double, lng: Double): Result<Unit> {
        val path = "drivers/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val docRef = db.collection("drivers").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists() || snap.getString("status") != "approved") {
                return Result.failure(IllegalStateException("NOT_APPROVED"))
            }
            docRef.update(
                mapOf(
                    "online" to online,
                    "lat" to lat.coerceIn(28.0, 32.0),
                    "lng" to lng.coerceIn(29.0, 33.0),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Ride Lifecycle ---

    suspend fun requestRide(
        riderId: String,
        riderName: String,
        from: FayoumPlace,
        to: FayoumPlace,
        tier: VehicleTier
    ): Result<String> {
        if (from.id == to.id || (from.lat == to.lat && from.lng == to.lng)) {
            return Result.failure(IllegalArgumentException("SAME_ORIGIN_DESTINATION"))
        }
        var docPath = "rides"
        return try {
            val uid = requireUserId()
            check(uid == riderId) { "Signed-in user mismatch" }
            // Preferred path: Cloud Function computes price/commission on the
            // server and creates the ride, so a tampered client cannot
            // undercharge. Direct Firestore creation below is only a fallback
            // while functions/ is not deployed yet (NOT_FOUND); once deployed,
            // any other function error fails the request instead of silently
            // trusting a client-calculated fare.
            try {
                val callable = FirebaseFunctions.getInstance("europe-west1")
                    .getHttpsCallable("requestRide")
                    .withTimeout(15, TimeUnit.SECONDS)
                val result = callable.call(
                    mapOf(
                        "riderName" to riderName.trim().ifEmpty { "راكب الفيوم" }.take(80),
                        "fromName" to from.nameAr.trim().ifEmpty { "نقطة انطلاق" }.take(120),
                        "toName" to to.nameAr.trim().ifEmpty { "وجهة" }.take(120),
                        "fromLat" to from.lat,
                        "fromLng" to from.lng,
                        "toLat" to to.lat,
                        "toLng" to to.lng,
                        "vehicle" to tier.key
                    )
                ).await()
                @Suppress("UNCHECKED_CAST")
                val data = result.data as? Map<String, Any?>
                val rideId = data?.get("rideId") as? String
                if (!rideId.isNullOrBlank()) return Result.success(rideId)
                throw IllegalStateException("SERVER_FARE_NO_RIDE_ID")
            } catch (e: FirebaseFunctionsException) {
                if (e.code != FirebaseFunctionsException.Code.NOT_FOUND) throw e
                // Function not deployed yet: fall through to direct creation.
            }
            val price = FayoumCatalog.calculateRequestFare(from, to, tier).toDouble().coerceIn(1.0, 10000.0)
            val commission = (((price * FayoumCatalog.COMMISSION_RATE) * 100.0).roundToInt() / 100.0).coerceIn(0.0, 1000.0)
            val rideRef = db.collection("rides").document()
            docPath = rideRef.path

            val payload = mapOf(
                "riderId" to uid,
                "riderName" to riderName.trim().ifEmpty { "راكب الفيوم" }.take(80),
                "fromName" to from.nameAr.trim().ifEmpty { "نقطة انطلاق" }.take(120),
                "toName" to to.nameAr.trim().ifEmpty { "وجهة" }.take(120),
                "fromLat" to from.lat.coerceIn(28.0, 32.0),
                "fromLng" to from.lng.coerceIn(29.0, 33.0),
                "toLat" to to.lat.coerceIn(28.0, 32.0),
                "toLng" to to.lng.coerceIn(29.0, 33.0),
                "vehicle" to tier.key,
                "price" to price,
                "commission" to commission,
                "status" to "searching",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            rideRef.set(payload).await()
            Result.success(rideRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun acceptRide(rideId: String, driverId: String, driverName: String): Result<Unit> {
        val path = "rides/$rideId"
        return try {
            val uid = requireUserId()
            check(uid == driverId) { "Signed-in user mismatch" }
            require(rideId.isNotBlank()) { "Ride ID required" }

            val driverRef = db.collection("drivers").document(uid)
            val rideRef = db.collection("rides").document(rideId)
            val activeRideRef = db.collection("active_rides").document(uid)
            db.runTransaction { tx ->
                val driverSnap = tx.get(driverRef)
                if (!driverSnap.exists() ||
                    driverSnap.getString("status") != "approved" ||
                    driverSnap.getBoolean("online") != true
                ) {
                    throw IllegalStateException("NOT_APPROVED")
                }
                val lastLocation = driverSnap.getTimestamp("lastLocationAt")
                    ?: throw IllegalStateException("LOCATION_STALE")
                if (System.currentTimeMillis() - lastLocation.toDate().time > 150_000L) {
                    throw IllegalStateException("LOCATION_STALE")
                }

                val rideSnap = tx.get(rideRef)
                val activeRide = tx.get(activeRideRef)
                if (activeRide.exists()) throw IllegalStateException("DRIVER_HAS_ACTIVE_RIDE")
                if (!rideSnap.exists() || rideSnap.getString("status") != "searching") {
                    throw IllegalStateException("ALREADY_ACCEPTED")
                }
                val pickupLat = rideSnap.getDouble("fromLat") ?: 0.0
                val pickupLng = rideSnap.getDouble("fromLng") ?: 0.0
                val driverLat = driverSnap.getDouble("lat") ?: 0.0
                val driverLng = driverSnap.getDouble("lng") ?: 0.0
                if (FayoumCatalog.haversineKm(driverLat, driverLng, pickupLat, pickupLng) >
                    FayoumCatalog.DRIVER_DISPATCH_RADIUS_KM
                ) {
                    throw IllegalStateException("OUT_OF_RANGE")
                }
                val resolvedDriverName = driverName.trim()
                    .ifEmpty { driverSnap.getString("displayName").orEmpty() }
                    .ifEmpty { "سواق الفيوم" }
                    .take(80)
                tx.update(
                    rideRef,
                    mapOf(
                        "driverId" to uid,
                        "driverName" to resolvedDriverName,
                        "status" to "accepted",
                        "acceptedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    activeRideRef,
                    mapOf(
                        "ownerId" to uid,
                        "rideId" to rideId,
                        "role" to "driver",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.message != "ALREADY_ACCEPTED") {
                handleFirestoreError(e, OperationType.UPDATE, path)
            }
            Result.failure(e)
        }
    }

    suspend fun markArrived(rideId: String): Result<Unit> = updateRideProgress(rideId, "arrived", includeFinishedAt = false)

    suspend fun startRide(rideId: String): Result<Unit> = updateRideProgress(rideId, "started", includeFinishedAt = false)

    suspend fun completeRide(rideId: String): Result<Unit> = updateRideProgress(rideId, "completed", includeFinishedAt = true)

    suspend fun cancelRide(rideId: String): Result<Unit> = updateRideProgress(rideId, "cancelled", includeFinishedAt = true)

    private suspend fun updateRideProgress(
        rideId: String,
        targetStatus: String,
        includeFinishedAt: Boolean
    ): Result<Unit> {
        val path = "rides/$rideId"
        return try {
            val uid = requireUserId()
            require(rideId.isNotBlank()) { "Ride ID required" }
            val rideRef = db.collection("rides").document(rideId)
            db.runTransaction { tx ->
                val rideSnap = tx.get(rideRef)
                if (!rideSnap.exists()) throw IllegalStateException("RIDE_NOT_FOUND")
                val driverId = rideSnap.getString("driverId")
                val driverLock = driverId?.let { db.collection("active_rides").document(it) }
                // A rider may cancel an assigned trip but cannot read the driver's private lock.
                val driverLockSnap = if (driverLock != null && driverId == uid) tx.get(driverLock) else null

                val payload = mutableMapOf<String, Any>(
                    "status" to targetStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (includeFinishedAt) {
                    payload["finishedAt"] = FieldValue.serverTimestamp()
                }
                tx.update(rideRef, payload)
                if (includeFinishedAt) {
                    if (driverLock != null && (driverId != uid || driverLockSnap?.exists() == true)) {
                        tx.delete(driverLock)
                    }
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun rateRide(rideId: String, rating: Int): Result<Unit> {
        val path = "rides/$rideId"
        return try {
            requireUserId()
            require(rideId.isNotBlank()) { "Ride ID required" }
            val clamped = rating.coerceIn(1, 5)
            db.collection("rides").document(rideId).update(
                mapOf(
                    "rating" to clamped,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Support tickets ---

    suspend fun submitSupportTicket(
        userId: String,
        userName: String,
        userRole: String,
        subject: String,
        message: String
    ): Result<String> {
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val cleanSubject = subject.trim().take(100)
            val cleanMessage = message.trim().take(2000)
            require(cleanSubject.length >= 4 && cleanMessage.length >= 10) {
                "SUPPORT_FIELDS_INVALID"
            }
            require(userRole in listOf("rider", "driver")) { "INVALID_ROLE" }
            val ref = db.collection("support_tickets").document()
            ref.set(
                mapOf(
                    "userId" to uid,
                    "userName" to userName.trim().take(80),
                    "userRole" to userRole,
                    "subject" to cleanSubject,
                    "message" to cleanMessage,
                    "status" to "open",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "support_tickets")
            Result.failure(e)
        }
    }

    fun observeSupportTickets(): Flow<List<SupportTicketFs>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("support_tickets")
                .snapshots()
                .map { qs ->
                    qs.toObjects(SupportTicketFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .wrapFirestoreErrors(OperationType.LIST, "support_tickets", uid)
        )
    }

    suspend fun resolveSupportTicket(ticketId: String): Result<Unit> {
        return try {
            requireUserId()
            require(ticketId.isNotBlank())
            db.collection("support_tickets").document(ticketId).update(
                mapOf(
                    "status" to "resolved",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "support_tickets/$ticketId")
            Result.failure(e)
        }
    }

    // --- Driver documents (Cloud Storage files + Firestore metadata) ---

    fun observeDriverDocuments(driverId: String): Flow<DriverDocumentsFs?> = flow {
        val uid = requireUserId()
        check(uid == driverId) { "Signed-in user mismatch" }
        emitAll(
            db.collection("driver_documents").document(driverId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(DriverDocumentsFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .wrapFirestoreErrors(OperationType.GET, "driver_documents/$driverId", uid)
        )
    }

    fun observeAllDriverDocuments(): Flow<List<DriverDocumentsFs>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("driver_documents")
                .snapshots()
                .map { qs ->
                    qs.toObjects(DriverDocumentsFs::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .wrapFirestoreErrors(OperationType.LIST, "driver_documents", uid)
        )
    }

    /**
     * Uploads one document image/PDF to driver_documents/{uid}/{type} in
     * Cloud Storage and records the path in Firestore metadata, resetting
     * the review status to pending. Requires Storage enabled in the Firebase
     * console and storage.rules deployed.
     */
    suspend fun uploadDriverDocument(type: String, uri: Uri): Result<Unit> {
        val field = when (type) {
            "driver_license" -> "driverLicensePath"
            "vehicle_license" -> "vehicleLicensePath"
            "national_id" -> "nationalIdPath"
            else -> return Result.failure(IllegalArgumentException("INVALID_DOCUMENT_TYPE"))
        }
        return try {
            val uid = requireUserId()
            val path = "driver_documents/$uid/$type"
            FirebaseStorage.getInstance().reference.child(path).putFile(uri).await()
            val ref = db.collection("driver_documents").document(uid)
            val existing = ref.get().await()
            if (existing.exists()) {
                ref.update(
                    mapOf(
                        field to path,
                        "status" to "pending",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "driverId" to uid,
                        "driverLicensePath" to if (field == "driverLicensePath") path else "",
                        "vehicleLicensePath" to if (field == "vehicleLicensePath") path else "",
                        "nationalIdPath" to if (field == "nationalIdPath") path else "",
                        "status" to "pending",
                        "reviewNote" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "driver_documents")
            Result.failure(e)
        }
    }

    suspend fun reviewDriverDocuments(driverId: String, approved: Boolean, note: String = ""): Result<Unit> {
        return try {
            requireUserId()
            require(driverId.isNotBlank())
            db.collection("driver_documents").document(driverId).update(
                mapOf(
                    "status" to if (approved) "approved" else "rejected",
                    "reviewNote" to note.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "driver_documents/$driverId")
            Result.failure(e)
        }
    }

    suspend fun driverDocumentDownloadUrl(path: String): Result<String> {
        return try {
            requireUserId()
            require(path.startsWith("driver_documents/")) { "INVALID_PATH" }
            val url = FirebaseStorage.getInstance().reference.child(path).downloadUrl.await()
            Result.success(url.toString())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Admin Actions ---

    suspend fun approveDriver(driverId: String): Result<Unit> = setDriverStatus(driverId, "approved")

    suspend fun suspendDriver(driverId: String): Result<Unit> = setDriverStatus(driverId, "suspended")

    private suspend fun setDriverStatus(driverId: String, status: String): Result<Unit> {
        val path = "drivers/$driverId"
        return try {
            requireUserId()
            require(driverId.isNotBlank()) { "Driver ID required" }
            val updates = mutableMapOf<String, Any>(
                "status" to status,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (status != "approved") {
                updates["online"] = false
            }
            db.collection("drivers").document(driverId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveFcmToken(token: String) {
        try {
            val uid = requireUserId()
            if (token.isBlank()) return
            db.collection("fcm_tokens").document(uid).set(
                mapOf(
                    "token" to token,
                    "platform" to "android",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Push registration must never break the app; token refresh retries later.
        }
    }

    // --- Account deletion (Google Play requirement) ---

    /**
     * Deletes the signed-in user's personal data and Firebase Auth account.
     * Finished rides are anonymized (display names erased) rather than deleted
     * so the counterparty keeps their trip/earnings record; this retention is
     * disclosed in the deletion dialog. Fails with ACTIVE_RIDE if a trip is
     * still searching/accepted/arrived/started, and with REAUTH_REQUIRED if
     * Firebase demands a recent sign-in before deleting the Auth account
     * (personal documents are already removed in that case; signing in again
     * and repeating deletion finishes the job).
     */
    suspend fun deleteMyAccount(): Result<Unit> {
        return try {
            val uid = requireUserId()
            val user = auth.currentUser ?: throw IllegalStateException("NOT_SIGNED_IN")

            val riderRides = db.collection("rides").whereEqualTo("riderId", uid).get().await()
            val driverRides = db.collection("rides").whereEqualTo("driverId", uid).get().await()
            val activeStatuses = setOf("searching", "accepted", "arrived", "started")
            val hasActive = (riderRides.documents + driverRides.documents)
                .any { it.getString("status") in activeStatuses }
            if (hasActive) return Result.failure(IllegalStateException("ACTIVE_RIDE"))

            val tickets = db.collection("support_tickets").whereEqualTo("userId", uid).get().await()

            // Chunked batches (Firestore limit: 500 writes per batch).
            val operations = mutableListOf<(com.google.firebase.firestore.WriteBatch) -> Unit>()
            riderRides.documents
                .filter { it.getString("status") in setOf("completed", "cancelled") }
                .forEach { doc ->
                    operations += { batch ->
                        batch.update(doc.reference, mapOf(
                            "riderName" to "Deleted user",
                            "updatedAt" to FieldValue.serverTimestamp()
                        ))
                    }
                }
            driverRides.documents
                .filter { it.getString("status") in setOf("completed", "cancelled") }
                .forEach { doc ->
                    operations += { batch ->
                        batch.update(doc.reference, mapOf(
                            "driverName" to "Deleted driver",
                            "updatedAt" to FieldValue.serverTimestamp()
                        ))
                    }
                }
            tickets.documents.forEach { doc ->
                operations += { batch -> batch.delete(doc.reference) }
            }
            listOf("users", "drivers", "driver_licenses", "fcm_tokens", "driver_documents")
                .forEach { collection ->
                    operations += { batch -> batch.delete(db.collection(collection).document(uid)) }
                }
            operations.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { op -> op(batch) }
                batch.commit().await()
            }

            // Best-effort removal of uploaded document files.
            listOf("driver_license", "vehicle_license", "national_id").forEach { type ->
                try {
                    FirebaseStorage.getInstance().reference
                        .child("driver_documents/$uid/$type").delete().await()
                } catch (_: Exception) {
                    // File may not exist or Storage may be disabled; metadata is gone.
                }
            }

            try {
                user.delete().await()
            } catch (e: FirebaseAuthRecentLoginRequiredException) {
                return Result.failure(IllegalStateException("REAUTH_REQUIRED"))
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "account")
            Result.failure(e)
        }
    }

    companion object {
        const val ADMIN_EMAIL = "hassanqatry6@gmail.com"
    }
}
