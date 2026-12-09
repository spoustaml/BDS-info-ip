package com.example.data.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Cleans user-entered or decoded chip card numbers into a canonical string of digits
 * without spaces or leading zeros (e.g. " 0024853086 " -> "24853086").
 */
fun normalizeKartaCislo(raw: String): String {
    val digits = raw.filter { it.isDigit() }
    if (digits.isEmpty()) return ""
    return digits.trimStart('0').ifEmpty { "0" }
}

internal fun coerceFirestoreString(value: Any?): String = when (value) {
    null -> ""
    is String -> value.trim()
    is Long -> value.toString()
    is Int -> value.toString()
    is Double -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
    is Float -> if (value % 1.0f == 0.0f) value.toLong().toString() else value.toString()
    is Number -> value.toLong().toString()
    is Timestamp -> SimpleDateFormat("yyyy-MM-dd", Locale.US).format(value.toDate())
    is Boolean -> value.toString()
    else -> value.toString().trim()
}

internal fun coerceFirestoreLong(value: Any?, default: Long = 0L): Long = when (value) {
    is Number -> value.toLong()
    is String -> value.trim().toLongOrNull() ?: default
    else -> default
}

internal fun coerceFirestoreIntOrNull(value: Any?): Int? = when (value) {
    is Number -> value.toInt()
    is String -> value.trim().toIntOrNull()
    else -> null
}

internal fun coerceFirestoreBoolean(value: Any?, default: Boolean = false): Boolean = when (value) {
    is Boolean -> value
    is Number -> value.toInt() != 0
    is String -> when (value.trim().lowercase()) {
        "true", "1", "ano", "yes", "aktivni", "aktivní" -> true
        "false", "0", "ne", "no", "neaktivni", "neaktivní" -> false
        else -> default
    }
    else -> default
}

internal fun coerceFirestoreStringList(value: Any?): List<String> = when (value) {
    is List<*> -> value.mapNotNull { item ->
        coerceFirestoreString(item).takeIf { it.isNotEmpty() }
    }
    is String -> value.split(',', ';')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    else -> emptyList()
}

enum class CipKategorie(val rawValue: String, val labelCs: String) {
    BYT("byt", "Bytový"),
    NEBYT("nebyt", "Nebytový"),
    SERVIS("servis", "Servis / UNI"),
    REZERVA("rezerva", "Rezerva"),
    OSTATNI("ostatni", "Ostatní");

    companion object {
        fun fromRaw(raw: String?): CipKategorie =
            entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) } ?: REZERVA
    }
}

@Keep
@IgnoreExtraProperties
data class CipDocument(
    val kartaCislo: String = "",
    val systemId: Long = 0L,
    val bytId: String? = null,
    val cp: String = "UNI",
    val puvodniOznaceni: String = "",
    val kategorie: String = CipKategorie.REZERVA.rawValue,
    val aktivni: Boolean = true,
    val platnostOd: String = "",
    val platnostDo: String = "",
    val poznamka: String = "",
    val revizeNutna: Boolean = false,
    val updatedAt: Timestamp? = null
) {
    val resolvedKategorie: CipKategorie
        get() = CipKategorie.fromRaw(kategorie)

    fun toFullMap(): Map<String, Any?> = mapOf(
        "kartaCislo" to kartaCislo,
        "systemId" to systemId,
        "bytId" to bytId?.takeIf { it.isNotBlank() },
        "cp" to cp,
        "puvodniOznaceni" to puvodniOznaceni,
        "kategorie" to kategorie,
        "aktivni" to aktivni,
        "platnostOd" to platnostOd,
        "platnostDo" to platnostDo,
        "poznamka" to poznamka,
        "revizeNutna" to revizeNutna,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    companion object {
        fun fromMap(docId: String, data: Map<String, Any?>): CipDocument {
            val rawId = coerceFirestoreString(data["kartaCislo"]).ifEmpty { docId.trim() }
            val normalizedId = normalizeKartaCislo(rawId).ifEmpty { rawId }
            val rawBytId = coerceFirestoreString(data["bytId"]).takeIf { it.isNotEmpty() }
            val rawKat = coerceFirestoreString(data["kategorie"]).lowercase()
                .ifEmpty { if (rawBytId != null) CipKategorie.BYT.rawValue else CipKategorie.REZERVA.rawValue }
            return CipDocument(
                kartaCislo = normalizedId,
                systemId = coerceFirestoreLong(data["systemId"], 0L),
                bytId = rawBytId,
                cp = coerceFirestoreString(data["cp"]).ifEmpty { "UNI" },
                puvodniOznaceni = coerceFirestoreString(data["puvodniOznaceni"]),
                kategorie = rawKat,
                aktivni = coerceFirestoreBoolean(data["aktivni"], default = false),
                platnostOd = coerceFirestoreString(data["platnostOd"]),
                platnostDo = coerceFirestoreString(data["platnostDo"]),
                poznamka = coerceFirestoreString(data["poznamka"]),
                revizeNutna = coerceFirestoreBoolean(data["revizeNutna"], default = false),
                updatedAt = data["updatedAt"] as? Timestamp
            )
        }

        fun fromSnapshot(doc: DocumentSnapshot): CipDocument? {
            if (!doc.exists()) return null
            val data = doc.data ?: return null
            return fromMap(doc.id, data)
        }
    }
}

const val CHIP_DESIGNATION_DEACTIVATED = "deaktivován"

fun isDeactivatedDesignation(designation: String): Boolean {
    val normalized = designation.trim().lowercase(Locale.ROOT)
    return normalized == "deaktivován" || normalized == "deaktivovan"
}

fun resolveApartmentDesignation(obyvatel: ObyvatelDocument?, bytId: String?): String {
    val prostor = obyvatel?.prostor?.trim().orEmpty()
    if (prostor.isNotEmpty()) {
        return prostor.uppercase(Locale.getDefault())
    }
    val rawBytId = bytId?.trim().orEmpty()
    if (rawBytId.isNotEmpty()) {
        val afterCp = if ('-' in rawBytId) rawBytId.substringAfter('-') else rawBytId
        val cleaned = afterCp.replace('-', ' ').trim()
        if (cleaned.isNotEmpty()) {
            return cleaned.uppercase(Locale.getDefault())
        }
    }
    return ""
}

fun buildDeactivateChipUpdates(): Map<String, Any?> = mapOf(
    "aktivni" to false,
    "puvodniOznaceni" to CHIP_DESIGNATION_DEACTIVATED,
    "updatedAt" to FieldValue.serverTimestamp()
)

fun buildActivateChipUpdates(
    currentDesignation: String,
    obyvatel: ObyvatelDocument?,
    bytId: String?
): Map<String, Any?> {
    val changes = linkedMapOf<String, Any?>(
        "aktivni" to true,
        "updatedAt" to FieldValue.serverTimestamp()
    )
    if (isDeactivatedDesignation(currentDesignation)) {
        changes["puvodniOznaceni"] = resolveApartmentDesignation(obyvatel, bytId)
    }
    return changes
}

fun buildChangeChipCategoryUpdates(
    cip: CipDocument,
    targetKategorie: CipKategorie,
    selectedObyvatel: ObyvatelDocument? = null,
    customCp: String? = null,
    customDesignation: String? = null,
    customAktivni: Boolean? = null
): Map<String, Any?> {
    val resolvedBytId: String?
    val resolvedCp: String
    val resolvedAktivni: Boolean
    val resolvedDesignation: String

    when (targetKategorie) {
        CipKategorie.REZERVA -> {
            resolvedBytId = null
            resolvedCp = customCp?.trim()?.takeIf { it.isNotEmpty() } ?: cip.cp.ifBlank { "UNI" }
            resolvedAktivni = false
            resolvedDesignation = if (cip.systemId > 0L) cip.systemId.toString() else ""
        }
        CipKategorie.SERVIS -> {
            resolvedBytId = null
            resolvedCp = "UNI"
            resolvedAktivni = true
            resolvedDesignation = customDesignation?.trim().orEmpty()
        }
        CipKategorie.BYT, CipKategorie.NEBYT -> {
            val ob = requireNotNull(selectedObyvatel) {
                "Pro kategorii ${targetKategorie.labelCs} vyberte byt nebo nebyt ze seznamu obyvatel."
            }
            resolvedBytId = ob.bytId.trim().takeIf { it.isNotEmpty() }
                ?: throw IllegalArgumentException("Vybraný záznam v kolekci obyvatele nemá platné bytId.")
            resolvedCp = ob.cp.trim().ifEmpty { "UNI" }
            resolvedAktivni = true
            resolvedDesignation = customDesignation?.trim()?.takeIf { it.isNotEmpty() }
                ?: resolveApartmentDesignation(ob, resolvedBytId)
        }
        CipKategorie.OSTATNI -> {
            resolvedBytId = null
            resolvedCp = customCp?.trim()?.takeIf { it.isNotEmpty() } ?: cip.cp.ifBlank { "UNI" }
            resolvedAktivni = customAktivni ?: cip.aktivni
            resolvedDesignation = customDesignation?.trim().orEmpty()
        }
    }

    return linkedMapOf<String, Any?>(
        "kategorie" to targetKategorie.rawValue,
        "bytId" to resolvedBytId,
        "cp" to resolvedCp,
        "aktivni" to resolvedAktivni,
        "puvodniOznaceni" to resolvedDesignation,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class ObyvatelDocument(
    val bytId: String = "",
    val cp: String = "",
    val prostor: String = "",
    val typProstoru: String = "byt",
    val cisloProstoru: Int = 0,
    val uzivatel: String = "",
    val vztah: String = "",
    val podlazi: Int? = null,
    val telefon: String = "",
    val dalsiTelefony: List<String> = emptyList(),
    val email: String = "",
    val pocetOsob: Int? = null
) {
    val allPhones: List<String>
        get() = (listOf(telefon.trim()) + dalsiTelefony.map { it.trim() })
            .filter { it.isNotBlank() }
            .distinct()

    val cpAndProstorLabel: String
        get() = listOfNotNull(
            cp.takeIf { it.isNotBlank() }?.let { "Vchod $it" },
            prostor.takeIf { it.isNotBlank() }
        ).joinToString(" • ").ifEmpty { bytId }

    companion object {
        fun fromMap(docId: String, data: Map<String, Any?>): ObyvatelDocument {
            val resolvedBytId = coerceFirestoreString(data["bytId"]).ifEmpty { docId.trim() }
            return ObyvatelDocument(
                bytId = resolvedBytId,
                cp = coerceFirestoreString(data["cp"]),
                prostor = coerceFirestoreString(data["prostor"]),
                typProstoru = coerceFirestoreString(data["typProstoru"]).lowercase()
                    .ifEmpty { "byt" },
                cisloProstoru = coerceFirestoreIntOrNull(data["cisloProstoru"]) ?: 0,
                uzivatel = coerceFirestoreString(data["uzivatel"]),
                vztah = coerceFirestoreString(data["vztah"]),
                podlazi = coerceFirestoreIntOrNull(data["podlazi"]),
                telefon = coerceFirestoreString(data["telefon"]),
                dalsiTelefony = coerceFirestoreStringList(data["dalsiTelefony"]),
                email = coerceFirestoreString(data["email"]),
                pocetOsob = coerceFirestoreIntOrNull(data["pocetOsob"])
            )
        }

        fun fromSnapshot(doc: DocumentSnapshot): ObyvatelDocument? {
            if (!doc.exists()) return null
            val data = doc.data ?: return null
            return fromMap(doc.id, data)
        }
    }
}

enum class PortalConnectionStatus(val labelCs: String) {
    CONNECTING("Připojování…"),
    CONNECTED("Připojeno (live)"),
    AUTH_REQUIRED("Vyžaduje přihlášení Google"),
    ERROR("Chyba připojení")
}

@Keep
@IgnoreExtraProperties
data class PredavaciFormularVzhled(
    val logoBase64: String = "",
    val logoSirkaPx: Int = 140,
    val zarovnaniLoga: String = ALIGN_LEFT,
    val primarniBarva: String = DEFAULT_PRIMARY_HEX,
    val akcentBarva: String = DEFAULT_ACCENT_HEX
) {
    val isLogoCentered: Boolean
        get() = zarovnaniLoga.equals(ALIGN_CENTER, ignoreCase = true) ||
            zarovnaniLoga.equals("stred", ignoreCase = true) ||
            zarovnaniLoga.equals("střed", ignoreCase = true)

    companion object {
        const val ALIGN_LEFT = "left"
        const val ALIGN_CENTER = "center"
        const val DEFAULT_PRIMARY_HEX = "#0F294A"
        const val DEFAULT_ACCENT_HEX = "#1D4ED8"

        fun fromAny(raw: Any?): PredavaciFormularVzhled {
            val map = raw as? Map<*, *> ?: return PredavaciFormularVzhled()
            val logoBase64 = coerceFirestoreString(map["logoBase64"])
            val rawWidth = coerceFirestoreIntOrNull(map["logoSirkaPx"]) ?: 140
            val widthPx = rawWidth.coerceIn(32, 480)
            val rawAlign = coerceFirestoreString(map["zarovnaniLoga"]).lowercase()
            val align = when (rawAlign) {
                "center", "stred", "střed" -> ALIGN_CENTER
                else -> ALIGN_LEFT
            }
            val primary = normalizeHexColor(
                coerceFirestoreString(map["primarniBarva"]),
                DEFAULT_PRIMARY_HEX
            )
            val accent = normalizeHexColor(
                coerceFirestoreString(map["akcentBarva"]),
                DEFAULT_ACCENT_HEX
            )
            return PredavaciFormularVzhled(
                logoBase64 = logoBase64,
                logoSirkaPx = widthPx,
                zarovnaniLoga = align,
                primarniBarva = primary,
                akcentBarva = accent
            )
        }

        fun normalizeHexColor(raw: String, fallback: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return fallback
            val withHash = if (trimmed.startsWith("#")) trimmed else "#$trimmed"
            val hexDigits = withHash.removePrefix("#")
            return when {
                hexDigits.length == 3 && hexDigits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } -> {
                    val expanded = hexDigits.map { "$it$it" }.joinToString("")
                    "#${expanded.uppercase()}"
                }
                (hexDigits.length == 6 || hexDigits.length == 8) &&
                    hexDigits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } -> {
                    "#${hexDigits.uppercase()}"
                }
                else -> fallback
            }
        }
    }
}

@Keep
@IgnoreExtraProperties
data class PredavaciFormularPole(
    val key: String = "",
    val nazev: String = "",
    val viditelne: Boolean = true,
    val povinne: Boolean = false,
    val poradi: Int = 0
) {
    companion object {
        val DEFAULT_FIELDS = listOf(
            PredavaciFormularPole(key = "typUkonu", nazev = "Typ úkonu", viditelne = true, povinne = true, poradi = 1),
            PredavaciFormularPole(key = "cp", nazev = "Číslo popisné (vchod)", viditelne = true, povinne = true, poradi = 2),
            PredavaciFormularPole(key = "prostor", nazev = "Prostor / byt", viditelne = true, povinne = true, poradi = 3),
            PredavaciFormularPole(key = "uzivatel", nazev = "Uživatel / nájemce", viditelne = true, povinne = true, poradi = 4),
            PredavaciFormularPole(key = "emailPrijemce", nazev = "E-mail příjemce", viditelne = true, povinne = false, poradi = 5),
            PredavaciFormularPole(key = "predaneCipy", nazev = "Předané / vrácené čipy", viditelne = true, povinne = true, poradi = 6),
            PredavaciFormularPole(key = "poznamka", nazev = "Poznámka", viditelne = true, povinne = false, poradi = 7)
        )

        fun parseList(raw: Any?): List<PredavaciFormularPole> {
            val parsed = when (raw) {
                is List<*> -> raw.mapIndexedNotNull { idx, item -> parseEntry(item, idx + 1) }
                is Map<*, *> -> raw.entries.mapIndexedNotNull { idx, (k, v) ->
                    when (v) {
                        is Map<*, *> -> parseEntry(
                            v + mapOf("key" to (v["key"] ?: k)),
                            idx + 1
                        )
                        is String -> PredavaciFormularPole(
                            key = k?.toString().orEmpty().trim(),
                            nazev = v.trim(),
                            poradi = idx + 1
                        )
                        else -> null
                    }
                }
                else -> emptyList()
            }
            return parsed
                .filter { it.key.isNotBlank() || it.nazev.isNotBlank() }
                .sortedBy { it.poradi }
                .ifEmpty { DEFAULT_FIELDS }
        }

        private fun parseEntry(item: Any?, defaultOrder: Int): PredavaciFormularPole? = when (item) {
            is String -> {
                val clean = item.trim()
                if (clean.isEmpty()) null
                else PredavaciFormularPole(
                    key = normalizeFieldKey(clean),
                    nazev = defaultLabelForKey(clean),
                    viditelne = true,
                    povinne = false,
                    poradi = defaultOrder
                )
            }
            is Map<*, *> -> {
                val rawKey = coerceFirestoreString(item["key"] ?: item["id"] ?: item["pole"] ?: item["field"])
                val rawName = coerceFirestoreString(item["nazev"] ?: item["label"] ?: item["title"] ?: item["popisek"])
                val normalizedKey = normalizeFieldKey(rawKey.ifEmpty { rawName })
                val label = rawName.ifEmpty { defaultLabelForKey(normalizedKey) }
                val visible = if (item.containsKey("viditelne") || item.containsKey("visible")) {
                    coerceFirestoreBoolean(item["viditelne"] ?: item["visible"], default = true)
                } else {
                    true
                }
                val required = coerceFirestoreBoolean(item["povinne"] ?: item["required"], default = false)
                val order = coerceFirestoreIntOrNull(item["poradi"] ?: item["order"]) ?: defaultOrder
                PredavaciFormularPole(
                    key = normalizedKey,
                    nazev = label,
                    viditelne = visible,
                    povinne = required,
                    poradi = order
                )
            }
            else -> null
        }

        fun normalizeFieldKey(raw: String): String {
            val low = raw.trim().lowercase()
            return when (low) {
                "typukonu", "typ_ukonu", "ukon", "typ úkonu" -> "typUkonu"
                "bytid", "byt_id" -> "bytId"
                "cp", "č.p.", "vchod", "cislo popisne", "číslo popisné" -> "cp"
                "prostor", "byt", "prostor / byt" -> "prostor"
                "uzivatel", "uživatel", "obyvatel", "jmeno", "jméno" -> "uzivatel"
                "emailprijemce", "email_prijemce", "email", "e-mail", "e-mail příjemce" -> "emailPrijemce"
                "predanecipy", "predane_cipy", "cipy", "čipy", "kartaCislo" -> "predaneCipy"
                "poznamka", "poznámka" -> "poznamka"
                else -> raw.trim()
            }
        }

        fun defaultLabelForKey(keyOrName: String): String = when (normalizeFieldKey(keyOrName)) {
            "typUkonu" -> "Typ úkonu"
            "bytId" -> "ID bytu (bytId)"
            "cp" -> "Číslo popisné (vchod)"
            "prostor" -> "Prostor / byt"
            "uzivatel" -> "Uživatel / nájemce"
            "emailPrijemce" -> "E-mail příjemce"
            "predaneCipy" -> "Předané / vrácené čipy"
            "poznamka" -> "Poznámka"
            else -> keyOrName.trim().ifEmpty { "Pole" }
        }
    }
}

@Keep
@IgnoreExtraProperties
data class PredavaciFormularTemplate(
    val nazev: String = DEFAULT_TITLE,
    val hlavickaOrganizace: String = "",
    val textProhlaseni: String = DEFAULT_DECLARATION,
    val predmetEmailu: String = DEFAULT_EMAIL_SUBJECT,
    val kopieEmail: String = "",
    val poleFormulare: List<PredavaciFormularPole> = PredavaciFormularPole.DEFAULT_FIELDS,
    val vzhled: PredavaciFormularVzhled = PredavaciFormularVzhled(),
    val isLoadedFromFirestore: Boolean = false
) {
    fun formatEmailSubject(prostor: String, uzivatel: String, cp: String): String {
        val raw = predmetEmailu.ifBlank { DEFAULT_EMAIL_SUBJECT }
        return raw
            .replace("{prostor}", prostor.trim(), ignoreCase = true)
            .replace("{uzivatel}", uzivatel.trim(), ignoreCase = true)
            .replace("{cp}", cp.trim(), ignoreCase = true)
            .replace("  ", " ")
            .trim()
    }

    fun labelForField(key: String, fallback: String): String =
        poleFormulare.firstOrNull { it.key.equals(key, ignoreCase = true) }
            ?.nazev
            ?.takeIf { it.isNotBlank() }
            ?: fallback

    fun orderedFieldKeys(): List<String> {
        val configured = poleFormulare
            .filter { it.viditelne && it.key.isNotBlank() }
            .map { it.key }
        val defaults = listOf("typUkonu", "cp", "prostor", "uzivatel", "emailPrijemce", "predaneCipy", "poznamka")
        return (configured + defaults.filter { def -> configured.none { it.equals(def, ignoreCase = true) } })
            .distinctBy { it.lowercase() }
    }

    companion object {
        const val DEFAULT_TITLE = "Protokol o předání přístupového čipu"
        const val DEFAULT_EMAIL_SUBJECT =
            "Protokol o předání přístupového čipu – č.p. {cp}, {prostor} ({uzivatel})"
        const val DEFAULT_DECLARATION =
            "Potvrzuji převzetí / vrácení výše uvedených přístupových čipů do společných prostor domu. " +
                "Zavazuji se čipy chránit před ztrátou či zneužitím a případnou ztrátu neprodleně nahlásit správci domu."

        fun fromMap(data: Map<String, Any?>): PredavaciFormularTemplate {
            val nazev = coerceFirestoreString(data["nazev"]).ifEmpty { DEFAULT_TITLE }
            val hlavicka = coerceFirestoreString(data["hlavickaOrganizace"])
            val prohlaseni = coerceFirestoreString(data["textProhlaseni"]).ifEmpty { DEFAULT_DECLARATION }
            val predmet = coerceFirestoreString(data["predmetEmailu"]).ifEmpty { DEFAULT_EMAIL_SUBJECT }
            val kopie = coerceFirestoreString(data["kopieEmail"])
            val pole = PredavaciFormularPole.parseList(data["poleFormulare"])
            val vzhled = PredavaciFormularVzhled.fromAny(data["vzhled"])
            return PredavaciFormularTemplate(
                nazev = nazev,
                hlavickaOrganizace = hlavicka,
                textProhlaseni = prohlaseni,
                predmetEmailu = predmet,
                kopieEmail = kopie,
                poleFormulare = pole,
                vzhled = vzhled,
                isLoadedFromFirestore = true
            )
        }

        fun fromSnapshot(doc: DocumentSnapshot): PredavaciFormularTemplate {
            if (!doc.exists()) return PredavaciFormularTemplate(isLoadedFromFirestore = false)
            val data = doc.data ?: return PredavaciFormularTemplate(isLoadedFromFirestore = false)
            return fromMap(data)
        }
    }
}

enum class HandoverActionType(val rawValue: String, val labelCs: String) {
    PREDANI("predani", "Předání čipu"),
    VRACENI("vraceni", "Vrácení čipu");

    companion object {
        fun fromRaw(raw: String?): HandoverActionType =
            entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) } ?: PREDANI
    }
}

@Keep
@IgnoreExtraProperties
data class PredavaciProtokolRecord(
    val id: String = "",
    val nazevProtokolu: String = PredavaciFormularTemplate.DEFAULT_TITLE,
    val bytId: String = "",
    val cp: String = "",
    val prostor: String = "",
    val uzivatel: String = "",
    val emailPrijemce: String = "",
    val predaneCipy: List<String> = emptyList(),
    val typUkonu: String = HandoverActionType.PREDANI.rawValue,
    val poznamka: String = "",
    val odeslanoZ: String = SOURCE_APP,
    val datumOdeslani: Timestamp? = null
) {
    val actionType: HandoverActionType
        get() = HandoverActionType.fromRaw(typUkonu)

    val sentAtMillis: Long
        get() = datumOdeslani?.toDate()?.time ?: 0L

    fun toFirestoreCreateMap(): Map<String, Any?> = mapOf(
        "nazevProtokolu" to nazevProtokolu,
        "bytId" to bytId,
        "cp" to cp,
        "prostor" to prostor,
        "uzivatel" to uzivatel,
        "emailPrijemce" to emailPrijemce,
        "predaneCipy" to predaneCipy,
        "typUkonu" to actionType.rawValue,
        "poznamka" to poznamka,
        "odeslanoZ" to SOURCE_APP,
        "datumOdeslani" to FieldValue.serverTimestamp()
    )

    companion object {
        const val SOURCE_APP = "BDS INFO čip"
        const val SOURCE_PORTAL = "BDS portál"

        fun fromMap(docId: String, data: Map<String, Any?>, timestamp: Timestamp? = null): PredavaciProtokolRecord {
            val resolvedTs = timestamp ?: (data["datumOdeslani"] as? Timestamp)
            return PredavaciProtokolRecord(
                id = docId,
                nazevProtokolu = coerceFirestoreString(data["nazevProtokolu"])
                    .ifEmpty { PredavaciFormularTemplate.DEFAULT_TITLE },
                bytId = coerceFirestoreString(data["bytId"]),
                cp = coerceFirestoreString(data["cp"]),
                prostor = coerceFirestoreString(data["prostor"]),
                uzivatel = coerceFirestoreString(data["uzivatel"]),
                emailPrijemce = coerceFirestoreString(data["emailPrijemce"]),
                predaneCipy = coerceFirestoreStringList(data["predaneCipy"]),
                typUkonu = HandoverActionType.fromRaw(coerceFirestoreString(data["typUkonu"])).rawValue,
                poznamka = coerceFirestoreString(data["poznamka"]),
                odeslanoZ = coerceFirestoreString(data["odeslanoZ"]).ifEmpty { SOURCE_PORTAL },
                datumOdeslani = resolvedTs
            )
        }

        fun fromSnapshot(doc: DocumentSnapshot): PredavaciProtokolRecord? {
            if (!doc.exists()) return null
            val data = doc.data ?: return null
            val ts = doc.getTimestamp("datumOdeslani", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            return fromMap(doc.id, data, ts)
        }
    }
}

@Keep
@IgnoreExtraProperties
data class InfocipVerzeDocument(
    val versionCode: Int = 0,
    val versionName: String = "",
    val apkUrl: String = DEFAULT_APK_URL,
    val updatedAt: Timestamp? = null
) {
    fun isNewerThan(installedVersionCode: Int): Boolean =
        versionCode > installedVersionCode && apkUrl.isNotBlank()

    fun formatUpdateDialogMessage(): String =
        "Je k dispozici nová verze BDS INFO čip (v$versionName). Chcete ji nyní stáhnout a nainstalovat?"

    companion object {
        const val DEFAULT_APK_URL = "https://github.com/spoustaml/bds-infocip-dist/releases/latest/download/bds-infocip.apk"
        const val DIALOG_TITLE = "Dostupná aktualizace aplikace"

        fun fromMap(data: Map<String, Any?>): InfocipVerzeDocument {
            val code = coerceFirestoreIntOrNull(data["versionCode"]) ?: 0
            val rawName = coerceFirestoreString(data["versionName"])
            val resolvedName = rawName.ifEmpty { if (code > 0) "1.0.$code" else "" }
            val resolvedUrl = coerceFirestoreString(data["apkUrl"]).ifEmpty { DEFAULT_APK_URL }
            return InfocipVerzeDocument(
                versionCode = code,
                versionName = resolvedName,
                apkUrl = resolvedUrl,
                updatedAt = data["updatedAt"] as? Timestamp
            )
        }

        fun fromSnapshot(doc: DocumentSnapshot): InfocipVerzeDocument? {
            if (!doc.exists()) return null
            val data = doc.data ?: return null
            val parsed = fromMap(data)
            val ts = parsed.updatedAt
                ?: doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            return parsed.copy(updatedAt = ts)
        }
    }
}

data class PortalCollectionBatch<T>(
    val items: List<T>,
    val isFromCache: Boolean = false,
    val hasPendingWrites: Boolean = false,
    val pendingIds: Set<String> = emptySet()
)

data class HandoverWriteResult(
    val docId: String,
    val outcome: FirestoreWriteOutcome
)

data class PortalDatabaseUiState(
    val projectId: String = BDS_PORTAL_PROJECT_ID,
    val databaseName: String = BDS_PORTAL_DATABASE_NAME,
    val connectionStatus: PortalConnectionStatus = PortalConnectionStatus.CONNECTING,
    val isDeviceOffline: Boolean = false,
    val isFromCache: Boolean = false,
    val hasPendingWrites: Boolean = false,
    val pendingChipIds: Set<String> = emptySet(),
    val errorMessage: String? = null,
    val cipyError: String? = null,
    val obyvateleError: String? = null,
    val cipy: List<CipDocument> = emptyList(),
    val obyvatele: List<ObyvatelDocument> = emptyList(),
    val cipyById: Map<String, CipDocument> = emptyMap(),
    val obyvateleById: Map<String, ObyvatelDocument> = emptyMap(),
    val activeChipsByBytId: Map<String, List<CipDocument>> = emptyMap(),
    val handoverTemplate: PredavaciFormularTemplate = PredavaciFormularTemplate()
) {
    val isOfflineMode: Boolean
        get() = isDeviceOffline || isFromCache

    val isOnlineAndSynced: Boolean
        get() = !isOfflineMode &&
            !hasPendingWrites &&
            connectionStatus == PortalConnectionStatus.CONNECTED

    companion object {
        const val BDS_PORTAL_PROJECT_ID = "bds-portal-b2278"
        const val BDS_PORTAL_DATABASE_NAME = "ai-studio-bdsportl-4a9a5079-083b-41be-b8b4-ebf5ceeae750"
    }
}
