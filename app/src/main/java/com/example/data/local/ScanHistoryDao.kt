package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanHistoryDao {
    @Query("SELECT * FROM scan_history ORDER BY timestamp DESC")
    fun getAllHistory(): Flow<List<ScanHistoryEntity>>

    @Query("SELECT * FROM scan_history ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentScans(limit: Int = 5): Flow<List<ScanHistoryEntity>>

    @Query("SELECT COUNT(*) FROM scan_history WHERE timestamp >= :startOfDayMillis")
    fun getScanCountSince(startOfDayMillis: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM scan_history WHERE timestamp >= :startOfDayMillis AND scanSource = :source")
    fun getScanCountSinceBySource(startOfDayMillis: Long, source: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScan(scan: ScanHistoryEntity): Long

    @Query("DELETE FROM scan_history WHERE id = :id")
    suspend fun deleteScanById(id: Long)

    @Query("DELETE FROM scan_history")
    suspend fun clearAllHistory()
}
