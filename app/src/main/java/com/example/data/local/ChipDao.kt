package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ChipDao {
    @Query("SELECT * FROM chips ORDER BY displayName COLLATE NOCASE ASC, chipId ASC")
    fun getAllChips(): Flow<List<ChipEntity>>

    @Query("SELECT COUNT(*) FROM chips")
    fun getChipCount(): Flow<Int>

    @Query("SELECT * FROM chips WHERE chipId = :chipId LIMIT 1")
    suspend fun getChipById(chipId: String): ChipEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChip(chip: ChipEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChips(chips: List<ChipEntity>)

    @Query("DELETE FROM chips WHERE chipId = :chipId")
    suspend fun deleteChipById(chipId: String)

    @Query("DELETE FROM chips")
    suspend fun deleteAllChips()

    @Transaction
    suspend fun replaceAllChips(chips: List<ChipEntity>) {
        deleteAllChips()
        if (chips.isNotEmpty()) {
            upsertChips(chips)
        }
    }
}
