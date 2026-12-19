package com.fayoumride.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        UserEntity::class,
        OtpEntity::class,
        DriverEntity::class,
        RideEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class FayoumDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun otpDao(): OtpDao
    abstract fun driverDao(): DriverDao
    abstract fun rideDao(): RideDao

    companion object {
        @Volatile
        private var INSTANCE: FayoumDatabase? = null

        fun getInstance(context: Context): FayoumDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FayoumDatabase::class.java,
                    "fayoum_ride.db"
                ).fallbackToDestructiveMigration(true).build().also { INSTANCE = it }
            }
        }
    }
}
