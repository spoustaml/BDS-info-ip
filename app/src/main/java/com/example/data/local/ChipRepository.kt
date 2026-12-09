package com.example.data.local

import kotlinx.coroutines.flow.Flow
import java.util.Calendar

class ChipRepository(
    private val chipDao: ChipDao,
    private val scanHistoryDao: ScanHistoryDao
) {
    val allChips: Flow<List<ChipEntity>> = chipDao.getAllChips()
    val chipCount: Flow<Int> = chipDao.getChipCount()
    val allHistory: Flow<List<ScanHistoryEntity>> = scanHistoryDao.getAllHistory()
    val recentScans: Flow<List<ScanHistoryEntity>> = scanHistoryDao.getRecentScans(5)

    fun getTodayScanCount(): Flow<Int> {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return scanHistoryDao.getScanCountSince(cal.timeInMillis)
    }

    fun getTodayNfcScanCount(): Flow<Int> {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return scanHistoryDao.getScanCountSinceBySource(
            cal.timeInMillis,
            ScanHistoryEntity.SOURCE_NFC
        )
    }

    suspend fun findChipById(chipId: String): ChipEntity? =
        chipDao.getChipById(chipId.trim())

    suspend fun upsertChip(chip: ChipEntity) = chipDao.upsertChip(chip)

    suspend fun importChips(chips: List<ChipEntity>, replaceExisting: Boolean) {
        if (replaceExisting) {
            chipDao.replaceAllChips(chips)
        } else {
            chipDao.upsertChips(chips)
        }
    }

    suspend fun deleteChip(chipId: String) = chipDao.deleteChipById(chipId)

    suspend fun deleteAllChips() = chipDao.deleteAllChips()

    suspend fun logScan(scan: ScanHistoryEntity): Long = scanHistoryDao.insertScan(scan)

    suspend fun deleteScan(id: Long) = scanHistoryDao.deleteScanById(id)

    suspend fun clearHistory() = scanHistoryDao.clearAllHistory()
}
