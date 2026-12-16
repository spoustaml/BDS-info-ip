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

enum class CipRevisionStatus(val labelCs: String) {
    PENDING_REVISION("Čeká na revizi"),
    VERIFIED("Ověřeno"),
    NO_REVISION("Bez revize")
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
    val posledniRevize: Timestamp? = null,
    val reviziProvedl: String = "",
    val revizeZdroj: String = "",
    val revizePoznamka: String = "",
    val updatedAt: Timestamp? = null
) {
    val resolvedKategorie: CipKategorie
        get() = CipKategorie.fromRaw(kategorie)

    val revisionStatus: CipRevisionStatus
        get() = when {
            revizeNutna -> CipRevisionStatus.PENDING_REVISION
            posledniRevize != null -> CipRevisionStatus.VERIFIED
            else -> CipRevisionStatus.NO_REVISION
        }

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
        fun fromMap(
            docId: String,
            data: Map<String, Any?>,
            estimatedPosledniRevize: Timestamp? = null,
            estimatedUpdatedAt: Timestamp? = null
        ): CipDocument {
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
                posledniRevize = (data["posledniRevize"] as? Timestamp) ?: estimatedPosledniRevize,
                reviziProvedl = coerceFirestoreString(data["reviziProvedl"]),
                revizeZdroj = coerceFirestoreString(data["revizeZdroj"]),
                revizePoznamka = coerceFirestoreString(data["revizePoznamka"]),
                updatedAt = (data["updatedAt"] as? Timestamp) ?: estimatedUpdatedAt
            )
        }

        fun fromSnapshot(doc: DocumentSnapshot): CipDocument? {
            if (!doc.exists()) return null
            val data = doc.data ?: return null
            val revTs = doc.getTimestamp("posledniRevize", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val updTs = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            return fromMap(
                docId = doc.id,
                data = data,
                estimatedPosledniRevize = revTs,
                estimatedUpdatedAt = updTs
            )
        }
    }
}

const val CHIP_REVISION_SOURCE_APP = "BDS INFO čip"
const val CHIP_REVISION_AUDIT_ACTION_VERIFIED = "Revize čipu – ověřeno"

/**
 * Builds the exact Firestore `update()` payload for verifying a chip during revision.
 * Strictly contains ONLY the 6 keys allowed by BDS Portál `firestore.rules` (`hasOnly` / `affectedKeys`).
 */
fun buildVerifyChipRevisionUpdates(
    performedBy: String,
    note: String = ""
): Map<String, Any?> = linkedMapOf(
    "revizeNutna" to false,
    "posledniRevize" to FieldValue.serverTimestamp(),
    "reviziProvedl" to performedBy.trim().ifEmpty { "Správce" }.take(200),
    "revizeZdroj" to CHIP_REVISION_SOURCE_APP,
    "revizePoznamka" to note.trim().take(500),
    "updatedAt" to FieldValue.serverTimestamp()
)

/**
 * Builds the exact Firestore `update()` payload for requesting or cancelling revision on a chip.
 * Strictly contains ONLY `revizeNutna` and `updatedAt`.
 */
fun buildSetChipRevisionRequiredUpdates(revizeNutna: Boolean): Map<String, Any?> = linkedMapOf(
    "revizeNutna" to revizeNutna,
    "updatedAt" to FieldValue.serverTimestamp()
)

/**
 * Builds a BDS Portál compatible audit log entry for `auditLogs`.
 */
fun buildChipRevisionAuditLogMap(
    cip: CipDocument,
    performedBy: String,
    performedByEmail: String = "",
    note: String = ""
): Map<String, Any?> {
    val unitLabel = cip.bytId?.takeIf { it.isNotBlank() } ?: "nepřiřazený"
    val cleanUser = performedBy.trim().ifEmpty { performedByEmail.trim() }.ifEmpty { "Správce" }.take(200)
    val cleanNote = note.trim().take(500)
    val target = "${cip.kartaCislo} ($unitLabel) · $CHIP_REVISION_SOURCE_APP"
    return linkedMapOf(
        "action" to CHIP_REVISION_AUDIT_ACTION_VERIFIED,
        "target" to target.take(250),
        "user" to cleanUser,
        "userEmail" to performedByEmail.trim().take(200),
        "details" to cleanNote,
        "timestamp" to FieldValue.serverTimestamp()
    )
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
    val logoSirkaPx: Int = DEFAULT_LOGO_WIDTH_PX,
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
        const val DEFAULT_LOGO_WIDTH_PX = 72
        const val DEFAULT_PRIMARY_HEX = "#0F3D6E"
        const val DEFAULT_ACCENT_HEX = "#93C5FD"

        fun fromAny(raw: Any?): PredavaciFormularVzhled {
            val map = raw as? Map<*, *> ?: return PredavaciFormularVzhled()
            val logoBase64 = coerceFirestoreString(map["logoBase64"])
            val rawWidth = coerceFirestoreIntOrNull(map["logoSirkaPx"]) ?: DEFAULT_LOGO_WIDTH_PX
            val widthPx = rawWidth.coerceIn(24, 480)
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
        val DEFAULT_SECTION_KEYS = listOf(
            "typUkonu",
            "dum",
            "prostor",
            "uzivatel",
            "datumACas",
            "dotceneCipy",
            "aktivniCipy",
            "deaktivovaneCipy",
            "poznamka",
            "podpisy"
        )

        val DEFAULT_FIELDS = listOf(
            PredavaciFormularPole(key = "typUkonu", nazev = "Předmět úkonu", viditelne = true, povinne = true, poradi = 1),
            PredavaciFormularPole(key = "dum", nazev = "Pro dům / vchod", viditelne = true, povinne = true, poradi = 2),
            PredavaciFormularPole(key = "prostor", nazev = "Číslo bytu / jednotky", viditelne = true, povinne = true, poradi = 3),
            PredavaciFormularPole(key = "uzivatel", nazev = "Jméno vlastníka / uživatele", viditelne = true, povinne = true, poradi = 4),
            PredavaciFormularPole(key = "datumACas", nazev = "Datum a čas vystavení", viditelne = true, povinne = false, poradi = 5),
            PredavaciFormularPole(key = "dotceneCipy", nazev = "Dotčené čipy v tomto úkonu", viditelne = true, povinne = true, poradi = 6),
            PredavaciFormularPole(key = "aktivniCipy", nazev = "Aktivní čipy jednotky", viditelne = true, povinne = false, poradi = 7),
            PredavaciFormularPole(key = "deaktivovaneCipy", nazev = "Deaktivované čipy jednotky", viditelne = true, povinne = false, poradi = 8),
            PredavaciFormularPole(key = "poznamka", nazev = "Poznámka k předání / odebrání čipu", viditelne = true, povinne = false, poradi = 9),
            PredavaciFormularPole(key = "podpisy", nazev = "Prohlášení a podpisy", viditelne = true, povinne = false, poradi = 10)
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
                        is Boolean -> {
                            val cleanKey = normalizeFieldKey(k?.toString().orEmpty())
                            PredavaciFormularPole(
                                key = cleanKey,
                                nazev = defaultLabelForKey(cleanKey),
                                viditelne = v,
                                poradi = idx + 1
                            )
                        }
                        is String -> PredavaciFormularPole(
                            key = normalizeFieldKey(k?.toString().orEmpty()),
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
                else {
                    val normKey = normalizeFieldKey(clean)
                    PredavaciFormularPole(
                        key = normKey,
                        nazev = defaultLabelForKey(normKey),
                        viditelne = true,
                        povinne = false,
                        poradi = defaultOrder
                    )
                }
            }
            is Map<*, *> -> {
                val rawKey = coerceFirestoreString(item["key"] ?: item["id"] ?: item["pole"] ?: item["field"])
                val rawName = coerceFirestoreString(item["nazev"] ?: item["label"] ?: item["title"] ?: item["popisek"])
                val normalizedKey = normalizeFieldKey(rawKey.ifEmpty { rawName })
                val label = rawName.ifEmpty { defaultLabelForKey(normalizedKey) }
                val visible = if (item.containsKey("viditelne") || item.containsKey("visible") || item.containsKey("enabled")) {
                    coerceFirestoreBoolean(item["viditelne"] ?: item["visible"] ?: item["enabled"], default = true)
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
                "typukonu", "typ_ukonu", "ukon", "typ úkonu", "predmetukonu", "předmět úkonu" -> "typUkonu"
                "dum", "dům", "produm", "pro dům / vchod" -> "dum"
                "bytid", "byt_id" -> "bytId"
                "cp", "č.p.", "vchod", "cislo popisne", "číslo popisné" -> "cp"
                "prostor", "byt", "prostor / byt", "číslo bytu / jednotky" -> "prostor"
                "uzivatel", "uživatel", "obyvatel", "jmeno", "jméno", "jméno vlastníka / uživatele" -> "uzivatel"
                "datumacas", "datum_a_cas", "datum", "datum a čas", "datum a čas vystavení" -> "datumACas"
                "emailprijemce", "email_prijemce", "email", "e-mail", "e-mail příjemce" -> "emailPrijemce"
                "dotcenecipy", "dotcene_cipy", "dotčené čipy" -> "dotceneCipy"
                "predanecipy", "predane_cipy", "cipy", "čipy", "kartacislo" -> "predaneCipy"
                "aktivnicipy", "aktivni_cipy", "aktivní čipy", "aktivní čipy jednotky" -> "aktivniCipy"
                "deaktivovanecipy", "deaktivovane_cipy", "deaktivované čipy", "deaktivované čipy jednotky" -> "deaktivovaneCipy"
                "poznamka", "poznámka" -> "poznamka"
                "podpisy", "prohlaseni", "prohlášení", "prohlášení a podpisy" -> "podpisy"
                else -> raw.trim()
            }
        }

        fun defaultLabelForKey(keyOrName: String): String = when (normalizeFieldKey(keyOrName)) {
            "typUkonu" -> "Předmět úkonu"
            "dum" -> "Pro dům / vchod"
            "bytId" -> "ID bytu (bytId)"
            "cp" -> "Číslo popisné (vchod)"
            "prostor" -> "Číslo bytu / jednotky"
            "uzivatel" -> "Jméno vlastníka / uživatele"
            "datumACas" -> "Datum a čas vystavení"
            "emailPrijemce" -> "E-mail příjemce"
            "dotceneCipy", "predaneCipy" -> "Dotčené čipy v tomto úkonu"
            "aktivniCipy" -> "Aktivní čipy jednotky"
            "deaktivovaneCipy" -> "Deaktivované čipy jednotky"
            "poznamka" -> "Poznámka k předání / odebrání čipu"
            "podpisy" -> "Prohlášení a podpisy"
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
    fun formatDumLabel(cp: String): String {
        val cleanOrg = hlavickaOrganizace.trim()
        val cleanCp = cp.trim()
        return when {
            cleanOrg.isNotEmpty() && cleanCp.isNotEmpty() -> "$cleanOrg · Čp. $cleanCp"
            cleanCp.isNotEmpty() -> "Čp. $cleanCp"
            cleanOrg.isNotEmpty() -> cleanOrg
            else -> "—"
        }
    }

    fun formatEmailSubject(
        prostor: String,
        uzivatel: String,
        cp: String = "",
        dum: String = formatDumLabel(cp)
    ): String {
        val raw = predmetEmailu.ifBlank { DEFAULT_EMAIL_SUBJECT }
        return raw
            .replace("{prostor}", prostor.trim(), ignoreCase = true)
            .replace("{uzivatel}", uzivatel.trim(), ignoreCase = true)
            .replace("{cp}", cp.trim(), ignoreCase = true)
            .replace("{dum}", dum.trim(), ignoreCase = true)
            .replace("  ", " ")
            .trim()
    }

    fun formatDeclarationText(
        prostor: String,
        dum: String,
        uzivatel: String,
        cp: String = ""
    ): String {
        val raw = textProhlaseni.ifBlank { DEFAULT_DECLARATION }
        val resolvedProstor = prostor.trim().ifEmpty { "—" }
        val resolvedDum = dum.trim().ifEmpty { formatDumLabel(cp) }
        val resolvedUzivatel = uzivatel.trim().ifEmpty { "—" }
        return raw
            .replace("{prostor}", resolvedProstor, ignoreCase = true)
            .replace("{dum}", resolvedDum, ignoreCase = true)
            .replace("{uzivatel}", resolvedUzivatel, ignoreCase = true)
            .replace("{cp}", cp.trim().ifEmpty { "—" }, ignoreCase = true)
            .trim()
    }

    fun labelForField(key: String, fallback: String): String {
        val aliases = when (key.lowercase()) {
            "cp", "dum" -> listOf("cp", "dum")
            "predanecipy", "dotcenecipy" -> listOf("predaneCipy", "dotceneCipy")
            else -> listOf(key)
        }
        return poleFormulare.firstOrNull { field ->
            aliases.any { alias -> field.key.equals(alias, ignoreCase = true) }
        }?.nazev?.takeIf { it.isNotBlank() } ?: fallback
    }

    fun orderedFieldKeys(): List<String> {
        val configured = poleFormulare
            .filter { it.viditelne && it.key.isNotBlank() }
            .map {
                when (it.key) {
                    "dum" -> "cp"
                    "dotceneCipy" -> "predaneCipy"
                    else -> it.key
                }
            }
        val defaults = listOf("typUkonu", "cp", "prostor", "uzivatel", "emailPrijemce", "predaneCipy", "poznamka")
        return (configured + defaults.filter { def -> configured.none { it.equals(def, ignoreCase = true) } })
            .distinctBy { it.lowercase() }
    }

    /**
     * Returns the enabled print/preview sections in their configured order.
     * Supports the web BDS Portál section keys:
     * ["typUkonu", "dum", "prostor", "uzivatel", "datumACas", "dotceneCipy", "aktivniCipy", "deaktivovaneCipy", "poznamka", "podpisy"]
     */
    fun orderedPrintSectionKeys(): List<String> {
        val canonicalKeys = poleFormulare
            .filter { it.viditelne && it.key.isNotBlank() }
            .map {
                when (it.key) {
                    "cp" -> "dum"
                    "predaneCipy" -> "dotceneCipy"
                    else -> it.key
                }
            }
            .distinct()

        val hasPortalSectionConfig = poleFormulare.any {
            it.key in setOf("dum", "datumACas", "dotceneCipy", "aktivniCipy", "deaktivovaneCipy", "podpisy")
        }
        return if (hasPortalSectionConfig) {
            canonicalKeys
        } else {
            val explicitlyHidden = poleFormulare
                .filter { !it.viditelne }
                .map {
                    when (it.key) {
                        "cp" -> "dum"
                        "predaneCipy" -> "dotceneCipy"
                        else -> it.key
                    }
                }
                .toSet()
            (canonicalKeys + PredavaciFormularPole.DEFAULT_SECTION_KEYS)
                .distinct()
                .filterNot { it in explicitlyHidden }
        }
    }

    fun isPrintSectionEnabled(sectionKey: String): Boolean {
        val canonical = when (sectionKey) {
            "cp" -> "dum"
            "predaneCipy" -> "dotceneCipy"
            else -> sectionKey
        }
        return orderedPrintSectionKeys().any { it.equals(canonical, ignoreCase = true) }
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

enum class HandoverActionType(
    val rawValue: String,
    val labelCs: String,
    val protocolCheckboxLabelCs: String
) {
    PREDANI("predani", "Předání čipu", "Předání čipu"),
    VRACENI("vraceni", "Vrácení čipu", "Odebrání / deaktivace čipu");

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

    fun toFirestoreCreateMap(): Map<String, Any?> {
        val cleanTitle = nazevProtokolu.trim()
            .ifEmpty { PredavaciFormularTemplate.DEFAULT_TITLE }
            .take(200)
        val cleanBytId = bytId.trim().take(128)
        val cleanCp = cp.trim().take(16)
        val cleanProstor = prostor.trim().take(64)
        val cleanUzivatel = deduplicateUserName(uzivatel).take(150)
        val cleanEmail = emailPrijemce.trim().take(150)
        val cleanCipy = predaneCipy
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(50)
        val cleanPoznamka = poznamka.trim().take(1000)

        return mapOf(
            "nazevProtokolu" to cleanTitle,
            "bytId" to cleanBytId,
            "cp" to cleanCp,
            "prostor" to cleanProstor,
            "uzivatel" to cleanUzivatel,
            "emailPrijemce" to cleanEmail,
            "predaneCipy" to cleanCipy,
            "typUkonu" to actionType.rawValue,
            "poznamka" to cleanPoznamka,
            "odeslanoZ" to SOURCE_APP,
            "datumOdeslani" to FieldValue.serverTimestamp()
        )
    }

    companion object {
        const val SOURCE_APP = "BDS INFO čip"
        const val SOURCE_PORTAL = "BDS portál"

        fun deduplicateUserName(raw: String): String {
            val collapsedSpaces = raw.trim().replace(Regex("\\s+"), " ")
            if (collapsedSpaces.isEmpty()) return ""
            // Deduplicate if separated by bullet/comma/dash (e.g. "Jan Novák · Jan Novák")
            val sepParts = collapsedSpaces.split(Regex("\\s*[·•,;\\-|/]\\s*"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
            val joined = if (sepParts.isNotEmpty()) sepParts.joinToString(", ") else collapsedSpaces
            // Also check if the exact half of words is repeated twice (e.g. "Jan Novák Jan Novák")
            val words = joined.split(" ")
            if (words.size >= 2 && words.size % 2 == 0) {
                val half = words.size / 2
                val firstHalf = words.subList(0, half).joinToString(" ")
                val secondHalf = words.subList(half, words.size).joinToString(" ")
                if (firstHalf.equals(secondHalf, ignoreCase = true)) {
                    return firstHalf
                }
            }
            return joined
        }

        fun fromMap(docId: String, data: Map<String, Any?>, timestamp: Timestamp? = null): PredavaciProtokolRecord {
            val resolvedTs = timestamp ?: (data["datumOdeslani"] as? Timestamp)
            return PredavaciProtokolRecord(
                id = docId,
                nazevProtokolu = coerceFirestoreString(data["nazevProtokolu"])
                    .ifEmpty { PredavaciFormularTemplate.DEFAULT_TITLE },
                bytId = coerceFirestoreString(data["bytId"]),
                cp = coerceFirestoreString(data["cp"]),
                prostor = coerceFirestoreString(data["prostor"]),
                uzivatel = deduplicateUserName(coerceFirestoreString(data["uzivatel"])),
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
data class AppUpdateReleaseEntry(
    val versionName: String = "",
    val versionCode: Int = 0,
    val releaseDate: String = "",
    val summary: String = "",
    val highlights: List<String> = emptyList()
) {
    companion object {
        fun fromMap(data: Map<String, Any?>): AppUpdateReleaseEntry? {
            val code = coerceFirestoreIntOrNull(data["versionCode"]) ?: 0
            val rawName = coerceFirestoreString(data["versionName"]).ifEmpty {
                coerceFirestoreString(data["verze"])
            }
            val resolvedName = rawName.ifEmpty { if (code > 0) "1.0.$code" else "" }
            if (resolvedName.isEmpty() && code <= 0) return null

            val dateStr = coerceFirestoreString(data["datum"]).ifEmpty {
                coerceFirestoreString(data["releaseDate"])
            }
            val summaryStr = coerceFirestoreString(data["popisZmen"]).ifEmpty {
                coerceFirestoreString(data["summary"]).ifEmpty {
                    coerceFirestoreString(data["releaseNotes"])
                }
            }
            val highlightsList = parseHighlightsList(data["zmeny"] ?: data["highlights"], summaryStr)

            return AppUpdateReleaseEntry(
                versionName = resolvedName,
                versionCode = code,
                releaseDate = dateStr,
                summary = summaryStr.ifEmpty { DEFAULT_SUMMARY_FOR_UPDATE },
                highlights = highlightsList
            )
        }

        internal fun parseHighlightsList(raw: Any?, fallbackText: String = ""): List<String> {
            val fromList = (raw as? Iterable<*>)
                ?.mapNotNull { coerceFirestoreString(it).trim().takeIf { s -> s.isNotEmpty() } }
                .orEmpty()
            if (fromList.isNotEmpty()) return fromList

            val rawString = coerceFirestoreString(raw).ifEmpty { fallbackText }
            if (rawString.isBlank()) return emptyList()

            val lines = rawString
                .lines()
                .map { line ->
                    line.trim()
                        .removePrefix("•")
                        .removePrefix("-")
                        .removePrefix("*")
                        .trim()
                }
                .filter { it.isNotEmpty() }

            return if (lines.size > 1) lines else emptyList()
        }

        const val DEFAULT_SUMMARY_FOR_UPDATE =
            "Vylepšení stability, synchronizace s BDS Portálem a opravy drobných chyb."
    }
}

@Keep
@IgnoreExtraProperties
data class InfocipVerzeDocument(
    val versionCode: Int = 0,
    val versionName: String = "",
    val apkUrl: String = DEFAULT_APK_URL,
    val releaseNotes: String = "",
    val releaseHighlights: List<String> = emptyList(),
    val remoteHistory: List<AppUpdateReleaseEntry> = emptyList(),
    val updatedAt: Timestamp? = null
) {
    fun isNewerThan(installedVersionCode: Int): Boolean =
        versionCode > installedVersionCode && apkUrl.isNotBlank()

    fun formatUpdateDialogMessage(): String =
        "Je k dispozici nová verze BDS INFO čip (v$versionName). Chcete ji nyní stáhnout a nainstalovat?"

    /**
     * Basic summary of changes brought by this update for the update offer dialog.
     */
    val resolvedReleaseNotesSummary: String
        get() {
            val clean = releaseNotes.trim()
            if (clean.isNotEmpty()) {
                val firstLine = clean.lines().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                if (firstLine.isNotEmpty()) {
                    return firstLine.removePrefix("•").removePrefix("-").trim()
                }
            }
            val matchedBuiltIn = BUILT_IN_RELEASE_HISTORY.firstOrNull {
                it.versionName.equals(versionName, ignoreCase = true) ||
                    (versionCode > 0 && it.versionCode == versionCode)
            }
            if (matchedBuiltIn != null && matchedBuiltIn.summary.isNotBlank()) {
                return matchedBuiltIn.summary
            }
            return DEFAULT_UPDATE_SUMMARY
        }

    /**
     * Bullet-point highlights of changes brought by this update for the update offer dialog.
     */
    val resolvedReleaseHighlights: List<String>
        get() {
            if (releaseHighlights.isNotEmpty()) return releaseHighlights
            val matchedBuiltIn = BUILT_IN_RELEASE_HISTORY.firstOrNull {
                it.versionName.equals(versionName, ignoreCase = true) ||
                    (versionCode > 0 && it.versionCode == versionCode)
            }
            if (matchedBuiltIn != null && matchedBuiltIn.highlights.isNotEmpty()) {
                return matchedBuiltIn.highlights
            }
            return DEFAULT_UPDATE_HIGHLIGHTS
        }

    companion object {
        const val DEFAULT_APK_URL = "https://github.com/spoustaml/bds-infocip-dist/releases/latest/download/bds-infocip.apk"
        const val DIALOG_TITLE = "Dostupná aktualizace aplikace"
        const val DEFAULT_UPDATE_SUMMARY =
            "Aktualizace přináší vylepšení funkcí čtečky, předávacích protokolů a synchronizace s databází BDS Portál."

        val DEFAULT_UPDATE_HIGHLIGHTS: List<String> = listOf(
            "Spolehlivější stahování a přímá instalace aktualizací uvnitř aplikace",
            "Sjednocený A4 předávací protokol čipů s webovým BDS Portálem (tisk i PDF export)",
            "Zrychlení synchronizace s kolekcemi cipy a obyvatele včetně offline režimu"
        )

        /**
         * Built-in chronological release history of BDS - Info čip (newest first).
         */
        val BUILT_IN_RELEASE_HISTORY: List<AppUpdateReleaseEntry> = listOf(
            AppUpdateReleaseEntry(
                versionName = "1.0.5",
                versionCode = 5,
                releaseDate = "Prosinec 2026",
                summary = "Spolehlivá instalace aktualizací na pozadí, přehled novinek a sjednocený A4 předávací protokol",
                highlights = listOf(
                    "Oprava automatické instalace staženého APK balíčku (oprávnění REQUEST_INSTALL_PACKAGES a kontrola integrity archivu)",
                    "Přehled novinek přímo v okně nabídky aktualizace a kompletní historie verzí v okně Info aplikace",
                    "100% sjednocení A4 předávacího protokolu čipů (aktivní i deaktivované čipy jednotky, živá šablona z Firestore, tisk a PDF export) s webovým BDS Portálem"
                )
            ),
            AppUpdateReleaseEntry(
                versionName = "1.0.4",
                versionCode = 4,
                releaseDate = "Prosinec 2026",
                summary = "Stahování aktualizací přímo v aplikaci, ochrana proti dvojitému načtení NFC čipu a rychlé přihlášení",
                highlights = listOf(
                    "Vnitřní stahování aktualizace s ukazatelem průběhu (0–100 %) do mezipaměti aplikace bez otevírání prohlížeče a automatický úklid po instalaci",
                    "Ochrana proti duplicitnímu načtení NFC čipu (potlačení opakovaného skenu stejného čipu do 4 sekund a při otevřeném detailu čipu)",
                    "Zjednodušené jednoklikové přihlášení ve vývojovém prostředí"
                )
            ),
            AppUpdateReleaseEntry(
                versionName = "1.0.3",
                versionCode = 3,
                releaseDate = "Prosinec 2026",
                summary = "Změna kategorie čipu pro administrátory a automatická distribuce aktualizací přes GitHub Releases",
                highlights = listOf(
                    "Možnost měnit kategorii čipu (Bytový, Nebytový, Servis / UNI, Rezerva, Ostatní) přímo v detailu čipu s oprávněním pro administrátora",
                    "Automatické sestavení podepsaného APK na GitHubu, nahrání do GitHub Releases a zápis verze do kolekce nastaveni/infocip_verze"
                )
            ),
            AppUpdateReleaseEntry(
                versionName = "1.0.2",
                versionCode = 2,
                releaseDate = "Listopad 2026",
                summary = "Plnohodnotný offline režim Firestore a elektronické předávací protokoly čipů",
                highlights = listOf(
                    "Neomezená lokální mezipaměť Firestore pro čtení i zápis čipů a obyvatel bez připojení k internetu",
                    "Vystavování a ukládání předávacích protokolů (predavaci_protokoly) s exportem do PDF a odesláním e-mailem"
                )
            ),
            AppUpdateReleaseEntry(
                versionName = "1.0.1",
                versionCode = 1,
                releaseDate = "Říjen 2026",
                summary = "První vydání mobilní čtečky a správy přístupových čipů BDS - Info čip",
                highlights = listOf(
                    "Okamžité načtení čipu přes NFC nebo ruční vyhledání podle kódu (Wiegand / HEX / DEC)",
                    "Napojení na sdílenou databázi BDS Portál (kolekce cipy a obyvatele), aktivace/deaktivace čipů a import/export Excel (.xlsx / .csv)"
                )
            )
        )

        /**
         * Merges any remote release history from Firestore (`nastaveni/infocip_verze`)
         * with the built-in release history, ordered newest first without duplicates.
         */
        fun resolveMergedHistory(remoteDoc: InfocipVerzeDocument?): List<AppUpdateReleaseEntry> {
            val byVersionName = linkedMapOf<String, AppUpdateReleaseEntry>()

            if (remoteDoc != null && remoteDoc.versionName.isNotBlank()) {
                val matchedBuiltIn = BUILT_IN_RELEASE_HISTORY.firstOrNull {
                    it.versionName.equals(remoteDoc.versionName, ignoreCase = true)
                }
                val topEntry = AppUpdateReleaseEntry(
                    versionName = remoteDoc.versionName,
                    versionCode = remoteDoc.versionCode,
                    releaseDate = matchedBuiltIn?.releaseDate?.ifBlank { "Nejnovější vydání" } ?: "Nejnovější vydání",
                    summary = remoteDoc.resolvedReleaseNotesSummary,
                    highlights = remoteDoc.resolvedReleaseHighlights
                )
                byVersionName[topEntry.versionName.lowercase()] = topEntry
            }

            remoteDoc?.remoteHistory?.forEach { entry ->
                val key = entry.versionName.lowercase()
                if (key.isNotBlank() && !byVersionName.containsKey(key)) {
                    byVersionName[key] = entry
                }
            }

            BUILT_IN_RELEASE_HISTORY.forEach { builtIn ->
                val key = builtIn.versionName.lowercase()
                if (!byVersionName.containsKey(key)) {
                    byVersionName[key] = builtIn
                }
            }

            return byVersionName.values.sortedWith(
                compareByDescending<AppUpdateReleaseEntry> { it.versionCode }
                    .thenByDescending { it.versionName }
            )
        }

        fun fromMap(data: Map<String, Any?>): InfocipVerzeDocument {
            val code = coerceFirestoreIntOrNull(data["versionCode"]) ?: 0
            val rawName = coerceFirestoreString(data["versionName"])
            val resolvedName = rawName.ifEmpty { if (code > 0) "1.0.$code" else "" }
            val resolvedUrl = coerceFirestoreString(data["apkUrl"]).ifEmpty { DEFAULT_APK_URL }

            val rawNotes = coerceFirestoreString(data["popisZmen"]).ifEmpty {
                coerceFirestoreString(data["releaseNotes"]).ifEmpty {
                    coerceFirestoreString(data["changelog"])
                }
            }
            val parsedHighlights = AppUpdateReleaseEntry.parseHighlightsList(
                raw = data["zmeny"] ?: data["highlights"],
                fallbackText = rawNotes
            )
            val parsedHistory = (data["historieVerzi"] as? Iterable<*> ?: data["history"] as? Iterable<*>)
                ?.mapNotNull { item ->
                    val map = item as? Map<*, *> ?: return@mapNotNull null
                    val stringKeyed = map.entries.associate { (k, v) -> k.toString() to v }
                    AppUpdateReleaseEntry.fromMap(stringKeyed)
                }
                .orEmpty()

            return InfocipVerzeDocument(
                versionCode = code,
                versionName = resolvedName,
                apkUrl = resolvedUrl,
                releaseNotes = rawNotes,
                releaseHighlights = parsedHighlights,
                remoteHistory = parsedHistory,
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

@Keep
@IgnoreExtraProperties
data class RevizeCipuCampaignDocument(
    val aktivni: Boolean = false,
    val nazev: String = "",
    val rozsah: String = "",
    val zahajenoDne: Timestamp? = null,
    val zahajil: String = "",
    val celkemKRevizi: Int = 0,
    val poznamka: String = ""
) {
    val resolvedTitle: String
        get() = nazev.ifBlank { "Revize čipů" }

    val resolvedScope: String
        get() = rozsah.ifBlank { "Všechny aktivní čipy" }

    companion object {
        fun fromMap(
            data: Map<String, Any?>,
            estimatedZahajenoDne: Timestamp? = null
        ): RevizeCipuCampaignDocument {
            return RevizeCipuCampaignDocument(
                aktivni = coerceFirestoreBoolean(data["aktivni"], default = false),
                nazev = coerceFirestoreString(data["nazev"]),
                rozsah = coerceFirestoreString(data["rozsah"]),
                zahajenoDne = (data["zahajenoDne"] as? Timestamp) ?: estimatedZahajenoDne,
                zahajil = coerceFirestoreString(data["zahajil"]),
                celkemKRevizi = (coerceFirestoreIntOrNull(data["celkemKRevizi"]) ?: 0).coerceAtLeast(0),
                poznamka = coerceFirestoreString(data["poznamka"])
            )
        }

        fun fromSnapshot(doc: DocumentSnapshot): RevizeCipuCampaignDocument? {
            if (!doc.exists()) return null
            val data = doc.data ?: return null
            val ts = doc.getTimestamp("zahajenoDne", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            return fromMap(data, estimatedZahajenoDne = ts)
        }
    }
}

/**
 * Optional role & fine-grained permission document read from the shared BDS Portál database (`users/{uid}`).
 */
@Keep
@IgnoreExtraProperties
data class PortalUserRoleInfo(
    val role: String = "",
    val canActivateChip: Boolean = false,
    val canChangeCategory: Boolean = false
) {
    val isAdminOrManager: Boolean
        get() {
            val norm = role.trim().lowercase(Locale.ROOT)
            return norm == "admin" || norm == "spravce" || norm == "správce"
        }

    val canVerifyChipRevision: Boolean
        get() = isAdminOrManager || canActivateChip || canChangeCategory

    companion object {
        fun fromMap(data: Map<String, Any?>): PortalUserRoleInfo {
            val roleStr = coerceFirestoreString(data["role"]).ifEmpty {
                coerceFirestoreString(data["roleId"])
            }
            val prava = (data["prava"] as? Map<*, *>)
                ?: (data["permissions"] as? Map<*, *>)
                ?: emptyMap<Any?, Any?>()
            val canActivate = coerceFirestoreBoolean(prava["aktivace_cipu"], default = false) ||
                coerceFirestoreBoolean(data["aktivace_cipu"], default = false)
            val canCategory = coerceFirestoreBoolean(prava["kategorie_cipu"], default = false) ||
                coerceFirestoreBoolean(data["kategorie_cipu"], default = false)
            return PortalUserRoleInfo(
                role = roleStr,
                canActivateChip = canActivate,
                canChangeCategory = canCategory
            )
        }

        fun fromSnapshot(doc: DocumentSnapshot): PortalUserRoleInfo? {
            if (!doc.exists()) return null
            val data = doc.data ?: return null
            return fromMap(data)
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
    val handoverTemplate: PredavaciFormularTemplate = PredavaciFormularTemplate(),
    val latestVersionInfo: InfocipVerzeDocument? = null,
    val revisionCampaign: RevizeCipuCampaignDocument? = null,
    val portalUserRole: PortalUserRoleInfo? = null
) {
    val isOfflineMode: Boolean
        get() = isDeviceOffline || isFromCache

    val isOnlineAndSynced: Boolean
        get() = !isOfflineMode &&
            !hasPendingWrites &&
            connectionStatus == PortalConnectionStatus.CONNECTED

    val pendingRevisionChipCount: Int
        get() = cipy.count { it.revizeNutna }

    companion object {
        const val BDS_PORTAL_PROJECT_ID = "bds-portal-b2278"
        const val BDS_PORTAL_DATABASE_NAME = "ai-studio-bdsportl-4a9a5079-083b-41be-b8b4-ebf5ceeae750"
    }
}
