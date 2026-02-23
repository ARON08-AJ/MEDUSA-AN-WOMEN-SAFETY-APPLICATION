package com.womensafety.eps.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.womensafety.eps.data.model.SafetyReport
import kotlinx.coroutines.flow.Flow

@Dao
interface SafetyReportDao {
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReport(report: SafetyReport)
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReports(reports: List<SafetyReport>)
    
    @Update
    suspend fun updateReport(report: SafetyReport)
    
    @Query("SELECT * FROM safety_reports WHERE segmentId = :segmentId AND expiresAt > :currentTime ORDER BY lastFetchedAt DESC LIMIT 1")
    suspend fun getValidReportForSegment(segmentId: String, currentTime: Long): SafetyReport?
    
    @Query("SELECT * FROM safety_reports WHERE segmentId = :segmentId ORDER BY lastFetchedAt DESC LIMIT 1")
    suspend fun getLatestReportForSegment(segmentId: String): SafetyReport?
    
    @Query("SELECT * FROM safety_reports WHERE expiresAt > :currentTime")
    fun observeValidReports(currentTime: Long): Flow<List<SafetyReport>>
    
    @Query("DELETE FROM safety_reports WHERE expiresAt < :currentTime")
    suspend fun deleteExpiredReports(currentTime: Long)
    
    @Query("DELETE FROM safety_reports")
    suspend fun clearAllReports()
}
