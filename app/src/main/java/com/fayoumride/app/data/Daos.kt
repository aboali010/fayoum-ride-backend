package com.fayoumride.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM users WHERE phone = :phone LIMIT 1")
    suspend fun getByPhone(phone: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<UserEntity?>

    @Query("SELECT * FROM users ORDER BY created_at DESC")
    fun observeAll(): Flow<List<UserEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(user: UserEntity): Long

    @Update
    suspend fun update(user: UserEntity)
}

@Dao
interface OtpDao {
    @Query("SELECT * FROM otps WHERE phone = :phone LIMIT 1")
    suspend fun getByPhone(phone: String): OtpEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(otp: OtpEntity)

    @Query("UPDATE otps SET tries = tries + 1 WHERE phone = :phone")
    suspend fun incrementTries(phone: String)

    @Query("DELETE FROM otps WHERE phone = :phone")
    suspend fun deleteByPhone(phone: String)
}

@Dao
interface DriverDao {
    @Query("SELECT * FROM drivers WHERE user_id = :userId LIMIT 1")
    suspend fun getByUserId(userId: Long): DriverEntity?

    @Query("SELECT * FROM drivers WHERE user_id = :userId LIMIT 1")
    fun observeByUserId(userId: Long): Flow<DriverEntity?>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(driver: DriverEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(driver: DriverEntity)

    @Query(
        """
        SELECT u.id, u.phone, u.name, d.license_name, d.driver_license_number, d.vehicle_license_number,
               d.vehicle_model, d.vehicle_color, d.plate, d.vehicle_condition,
               d.vehicle_type, d.status, d.online, d.lat, d.lng
        FROM users u
        INNER JOIN drivers d ON d.user_id = u.id
        ORDER BY CASE d.status WHEN 'pending' THEN 0 WHEN 'approved' THEN 1 ELSE 2 END, u.created_at DESC
        """
    )
    fun observeAllDriverProfiles(): Flow<List<DriverProfileRow>>

    @Query(
        """
        SELECT u.id, u.phone, u.name, d.license_name, d.driver_license_number, d.vehicle_license_number,
               d.vehicle_model, d.vehicle_color, d.plate, d.vehicle_condition,
               d.vehicle_type, d.status, d.online, d.lat, d.lng
        FROM users u
        INNER JOIN drivers d ON d.user_id = u.id
        WHERE d.status = 'approved' AND d.online = 1
        """
    )
    fun observeOnlineApprovedDrivers(): Flow<List<DriverProfileRow>>

    @Query("UPDATE drivers SET status = :status, online = CASE WHEN :status = 'approved' THEN online ELSE 0 END WHERE user_id = :userId")
    suspend fun updateStatus(userId: Long, status: String)

    @Query("UPDATE drivers SET online = :online, lat = :lat, lng = :lng WHERE user_id = :userId")
    suspend fun updatePresence(userId: Long, online: Boolean, lat: Double, lng: Double)

    @Query("UPDATE drivers SET lat = :lat, lng = :lng WHERE user_id = :userId")
    suspend fun updateLocation(userId: Long, lat: Double, lng: Double)
}

@Dao
interface RideDao {
    @Query("SELECT * FROM rides ORDER BY created_at DESC")
    fun observeAllRides(): Flow<List<RideEntity>>

    @Query("SELECT * FROM rides WHERE rider_id = :riderId ORDER BY created_at DESC")
    fun observeRidesForRider(riderId: Long): Flow<List<RideEntity>>

    @Query("SELECT * FROM rides WHERE status = 'searching' ORDER BY created_at DESC")
    fun observeSearchingRides(): Flow<List<RideEntity>>

    @Query("SELECT * FROM rides WHERE driver_id = :driverId ORDER BY created_at DESC")
    fun observeRidesForDriver(driverId: Long): Flow<List<RideEntity>>

    @Query("SELECT * FROM rides WHERE id = :rideId LIMIT 1")
    suspend fun getById(rideId: Long): RideEntity?

    @Insert
    suspend fun insert(ride: RideEntity): Long

    @Query("UPDATE rides SET driver_id = :driverId, status = 'accepted', accepted_at = :acceptedAt WHERE id = :rideId AND status = 'searching'")
    suspend fun acceptIfSearching(rideId: Long, driverId: Long, acceptedAt: Long): Int

    @Query("UPDATE rides SET status = :status WHERE id = :rideId")
    suspend fun updateStatus(rideId: Long, status: String)

    @Query("UPDATE rides SET status = 'completed', commission = :commission, finished_at = :finishedAt WHERE id = :rideId")
    suspend fun completeRide(rideId: Long, commission: Double, finishedAt: Long)

    @Query("UPDATE rides SET rating = :rating WHERE id = :rideId AND status = 'completed'")
    suspend fun rateRide(rideId: Long, rating: Int)
}
