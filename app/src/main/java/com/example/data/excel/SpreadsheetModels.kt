package com.example.data.excel

data class ParsedTable(
    val fileName: String,
    val headers: List<String>,
    val rows: List<List<String>>
)

data class ImportColumnMapping(
    val idColumnIndex: Int,
    val nameColumnIndex: Int,
    val replaceExisting: Boolean
)

data class ImportSummary(
    val importedCount: Int,
    val skippedCount: Int
)

object ColumnAutoDetector {
    private val idKeywords = listOf(
        "id", "čip", "cip", "chip", "chip_id", "chipid", "kód", "kod", "code",
        "číslo", "cislo", "karta", "card", "uid", "identifikátor", "identifikator"
    )

    private val nameKeywords = listOf(
        "jméno", "jmeno", "název", "nazev", "name", "osoba", "zaměstnanec",
        "zamestnanec", "uživatel", "uzivatel", "pracovník", "pracovnik",
        "držitel", "drzitel", "popis", "title", "majitel", "firma"
    )

    fun guessIdColumn(headers: List<String>): Int {
        headers.forEachIndexed { index, header ->
            val normalized = header.trim().lowercase()
            if (idKeywords.any { normalized == it || normalized.contains(it) }) {
                return index
            }
        }
        return 0
    }

    fun guessNameColumn(headers: List<String>, idColIndex: Int): Int {
        headers.forEachIndexed { index, header ->
            if (index == idColIndex) return@forEachIndexed
            val normalized = header.trim().lowercase()
            if (nameKeywords.any { normalized == it || normalized.contains(it) }) {
                return index
            }
        }
        // Fallback: pick first column that isn't idColIndex, or idColIndex if single-column sheet
        return headers.indices.firstOrNull { it != idColIndex } ?: idColIndex
    }
}
