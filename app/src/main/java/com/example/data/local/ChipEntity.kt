package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject

data class ChipField(
    val key: String,
    val value: String
)

@Entity(tableName = "chips")
data class ChipEntity(
    @PrimaryKey
    val chipId: String,
    val displayName: String,
    val note: String = "",
    val fieldsJson: String = "[]",
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun parsedFields(): List<ChipField> = decodeFieldsJson(fieldsJson)

    companion object {
        fun encodeFieldsJson(fields: List<ChipField>): String {
            val array = JSONArray()
            fields.forEach { field ->
                val obj = JSONObject()
                obj.put("key", field.key)
                obj.put("value", field.value)
                array.put(obj)
            }
            return array.toString()
        }

        fun decodeFieldsJson(json: String): List<ChipField> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(json)
                buildList(array.length()) {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val key = obj.optString("key")
                        val value = obj.optString("value")
                        if (key.isNotBlank()) {
                            add(ChipField(key = key, value = value))
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}
