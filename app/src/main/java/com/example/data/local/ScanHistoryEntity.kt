package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scan_history")
data class ScanHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val rawUidHex: String,
    val reversedUidHex: String,
    val facilityCode: Int,
    val cardNumber: String,
    val calculatedId: String,
    val isMatched: Boolean,
    val matchedDisplayName: String? = null,
    val matchedFieldsJson: String? = null,
    val scanSource: String = SOURCE_NFC
) {
    fun parsedFields(): List<ChipField> =
        matchedFieldsJson?.let { ChipEntity.decodeFieldsJson(it) } ?: emptyList()

    companion object {
        const val SOURCE_NFC = "NFC"
        const val SOURCE_MANUAL = "RUČNÍ"
    }
}
