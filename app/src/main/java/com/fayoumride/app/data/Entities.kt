package com.fayoumride.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val phone: String,
    val name: String,
    val role: String, // "rider" or "driver"
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "otps")
data class OtpEntity(
    @PrimaryKey val phone: String,
    val code: String,
    val expires: Long,
    val tries: Int = 0
)

@Entity(tableName = "drivers")
data class DriverEntity(
    @PrimaryKey @ColumnInfo(name = "user_id") val userId: Long,
    @ColumnInfo(name = "license_name") val licenseName: String = "",
    @ColumnInfo(name = "driver_license_number") val driverLicenseNumber: String = "",
    @ColumnInfo(name = "vehicle_license_number") val vehicleLicenseNumber: String = "",
    @ColumnInfo(name = "vehicle_model") val vehicleModel: String = "",
    @ColumnInfo(name = "vehicle_color") val vehicleColor: String = "",
    val plate: String = "",
    @ColumnInfo(name = "vehicle_condition") val vehicleCondition: String = "",
    @ColumnInfo(name = "vehicle_type") val vehicleType: String = VehicleTier.ECONOMY.key,
    val status: String = "pending", // "pending", "approved", "suspended"
    val online: Boolean = false,
    val lat: Double = 29.3084,
    val lng: Double = 30.8418
)

@Entity(tableName = "rides")
data class RideEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "rider_id") val riderId: Long,
    @ColumnInfo(name = "driver_id") val driverId: Long? = null,
    @ColumnInfo(name = "from_name") val fromName: String,
    @ColumnInfo(name = "to_name") val toName: String,
    @ColumnInfo(name = "from_lat") val fromLat: Double,
    @ColumnInfo(name = "from_lng") val fromLng: Double,
    @ColumnInfo(name = "to_lat") val toLat: Double,
    @ColumnInfo(name = "to_lng") val toLng: Double,
    val vehicle: String,
    val price: Double,
    val commission: Double = 0.0,
    val status: String = "searching", // searching, accepted, arrived, started, completed, cancelled
    val rating: Int? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "accepted_at") val acceptedAt: Long? = null,
    @ColumnInfo(name = "finished_at") val finishedAt: Long? = null
)

data class DriverProfileRow(
    val id: Long,
    val phone: String,
    val name: String,
    @ColumnInfo(name = "license_name") val licenseName: String,
    @ColumnInfo(name = "driver_license_number") val driverLicenseNumber: String,
    @ColumnInfo(name = "vehicle_license_number") val vehicleLicenseNumber: String,
    @ColumnInfo(name = "vehicle_model") val vehicleModel: String,
    @ColumnInfo(name = "vehicle_color") val vehicleColor: String,
    val plate: String,
    @ColumnInfo(name = "vehicle_condition") val vehicleCondition: String,
    @ColumnInfo(name = "vehicle_type") val vehicleType: String,
    val status: String,
    val online: Boolean,
    val lat: Double,
    val lng: Double
)

data class AdminStats(
    val totalUsers: Int = 0,
    val totalDrivers: Int = 0,
    val pendingDrivers: Int = 0,
    val approvedDrivers: Int = 0,
    val onlineDrivers: Int = 0,
    val totalRides: Int = 0,
    val completedRides: Int = 0,
    val grossRevenueEgp: Double = 0.0,
    val commissionRevenueEgp: Double = 0.0
)
