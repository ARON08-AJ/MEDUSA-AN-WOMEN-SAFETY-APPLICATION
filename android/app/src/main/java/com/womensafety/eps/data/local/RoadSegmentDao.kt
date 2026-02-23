package com.womensafety.eps.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.womensafety.eps.data.model.RoadSegment
import com.womensafety.eps.data.model.SafetyStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface RoadSegmentDao {
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegment(segment: RoadSegment)
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegments(segments: List<RoadSegment>)
    
    @Update
    suspend fun updateSegment(segment: RoadSegment)
    
    @Query("SELECT * FROM road_segments WHERE segmentId = :segmentId")
    suspend fun getSegmentById(segmentId: String): RoadSegment?
    
    @Query("SELECT * FROM road_segments WHERE segmentId = :segmentId")
    fun observeSegmentById(segmentId: String): Flow<RoadSegment?>
    
    @Query("SELECT * FROM road_segments ORDER BY segmentOrder ASC")
    fun observeAllSegments(): Flow<List<RoadSegment>>
    
    @Query("SELECT * FROM road_segments ORDER BY segmentOrder ASC")
    suspend fun getAllSegments(): List<RoadSegment>
    
    @Query("UPDATE road_segments SET safetyStatus = :status, confidence = :confidence, explanation = :explanation, lastUpdated = :timestamp WHERE segmentId = :segmentId")
    suspend fun updateSegmentSafety(
        segmentId: String,
        status: SafetyStatus,
        confidence: Float,
        explanation: String?,
        timestamp: Long
    )
    
    @Query("SELECT * FROM road_segments WHERE safetyStatus = :status")
    suspend fun getSegmentsByStatus(status: SafetyStatus): List<RoadSegment>
    
    @Query("DELETE FROM road_segments")
    suspend fun clearAllSegments()
    
    @Query("DELETE FROM road_segments WHERE segmentId = :segmentId")
    suspend fun deleteSegment(segmentId: String)
}
