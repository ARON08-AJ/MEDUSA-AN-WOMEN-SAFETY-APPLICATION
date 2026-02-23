package com.womensafety.eps.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.womensafety.eps.data.model.JourneyState
import com.womensafety.eps.data.model.RoadSegment
import com.womensafety.eps.data.model.SafetyReport

@Database(
    entities = [
        RoadSegment::class,
        SafetyReport::class,
        JourneyState::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class SafetyDatabase : RoomDatabase() {
    
    abstract fun roadSegmentDao(): RoadSegmentDao
    abstract fun safetyReportDao(): SafetyReportDao
    abstract fun journeyStateDao(): JourneyStateDao
    
    companion object {
        @Volatile
        private var INSTANCE: SafetyDatabase? = null
        
        fun getDatabase(context: Context): SafetyDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    SafetyDatabase::class.java,
                    "women_safety_database"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
