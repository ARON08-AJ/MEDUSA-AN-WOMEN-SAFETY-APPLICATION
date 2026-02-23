package com.womensafety.eps.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.womensafety.eps.data.model.JourneyState
import kotlinx.coroutines.flow.Flow

@Dao
interface JourneyStateDao {
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertJourney(journey: JourneyState)
    
    @Update
    suspend fun updateJourney(journey: JourneyState)
    
    @Query("SELECT * FROM journey_state WHERE journeyId = :journeyId")
    suspend fun getJourneyById(journeyId: String): JourneyState?
    
    @Query("SELECT * FROM journey_state WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveJourney(): JourneyState?
    
    @Query("SELECT * FROM journey_state WHERE isActive = 1 LIMIT 1")
    fun observeActiveJourney(): Flow<JourneyState?>
    
    @Query("UPDATE journey_state SET isActive = 0, endTime = :endTime WHERE journeyId = :journeyId")
    suspend fun endJourney(journeyId: String, endTime: Long)
    
    @Query("UPDATE journey_state SET currentSegmentIndex = :index, lastKnownLat = :lat, lastKnownLng = :lng, lastLocationUpdate = :timestamp WHERE journeyId = :journeyId")
    suspend fun updateJourneyProgress(
        journeyId: String,
        index: Int,
        lat: Double,
        lng: Double,
        timestamp: Long
    )
    
    @Query("UPDATE journey_state SET isOfflineMode = :isOffline WHERE journeyId = :journeyId")
    suspend fun setOfflineMode(journeyId: String, isOffline: Boolean)
    
    @Query("DELETE FROM journey_state WHERE isActive = 0 AND endTime < :cutoffTime")
    suspend fun deleteOldJourneys(cutoffTime: Long)
}
