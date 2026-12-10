package com.example.domain

import android.net.Uri
import com.example.data.firebase.CipDocument
import com.example.data.firebase.HandoverActionType
import com.example.data.firebase.PredavaciFormularTemplate
import com.example.data.firebase.PredavaciProtokolRecord
import com.example.data.firebase.normalizeKartaCislo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ResolvedUnitChips(
    val allUnitChips: List<CipDocument>,
    val activeChips: List<CipDocument>,
    val deactivatedChips: List<CipDocument>,
    val affectedChipCodes: List<String>,
    val affectedNormalizedSet: Set<String>
)

object HandoverProtocolFormatter {

    fun formatTimestamp(millis: Long): String {
        val target = if (millis > 0L) millis else System.currentTimeMillis()
        val sdf = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.forLanguageTag("cs-CZ"))
        return sdf.format(Date(target))
    }

    fun formatDateOnly(millis: Long): String {
        val target = if (millis > 0L) millis else System.currentTimeMillis()
        val sdf = SimpleDateFormat("dd.MM.yyyy", Locale.forLanguageTag("cs-CZ"))
        return sdf.format(Date(target))
    }

    fun formatTimeOnly(millis: Long): String {
        val target = if (millis > 0L) millis else System.currentTimeMillis()
        val sdf = SimpleDateFormat("HH:mm", Locale.forLanguageTag("cs-CZ"))
        return sdf.format(Date(target))
    }

    fun formatProstorWithBytId(prostor: String, bytId: String): String {
        val cleanProstor = prostor.trim()
        val cleanBytId = bytId.trim()
        return when {
            cleanProstor.isNotEmpty() && cleanBytId.isNotEmpty() &&
                !cleanProstor.equals(cleanBytId, ignoreCase = true) -> "$cleanProstor ($cleanBytId)"
            cleanProstor.isNotEmpty() -> cleanProstor
            cleanBytId.isNotEmpty() -> cleanBytId
            else -> "—"
        }
    }

    fun formatValidityRange(chip: CipDocument?): String {
        if (chip == null) return "—"
        val od = chip.platnostOd.trim()
        val doVal = chip.platnostDo.trim()
        return when {
            od.isNotEmpty() && doVal.isNotEmpty() -> "$od – $doVal"
            od.isNotEmpty() -> "od $od"
            doVal.isNotEmpty() -> "do $doVal"
            else -> "Neomezená"
        }
    }

    /**
     * Resolves all chips belonging to the protocol's unit (`where("bytId", "==", record.bytId)`)
     * from the preloaded `cipy` collection, merges any explicitly listed chips in `record.predaneCipy`,
     * and splits them into active (`aktivni == true`) and deactivated (`aktivni == false`) unit chips.
     */
    fun resolveUnitChips(
        record: PredavaciProtokolRecord,
        chipsById: Map<String, CipDocument>,
        allCipy: Collection<CipDocument> = chipsById.values
    ): ResolvedUnitChips {
        val cleanBytId = record.bytId.trim()
        val affectedCodes = record.predaneCipy
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val affectedNormSet = affectedCodes
            .map { normalizeKartaCislo(it).ifEmpty { it } }
            .toSet()

        val normalizedLookup = LinkedHashMap<String, CipDocument>()
        allCipy.forEach { cip ->
            val key = normalizeKartaCislo(cip.kartaCislo).ifEmpty { cip.kartaCislo.trim() }
            if (key.isNotEmpty()) normalizedLookup[key] = cip
        }
        chipsById.forEach { (k, cip) ->
            val key = normalizeKartaCislo(k).ifEmpty { k.trim() }
            if (key.isNotEmpty()) normalizedLookup[key] = cip
        }

        val combinedMap = LinkedHashMap<String, CipDocument>()
        if (cleanBytId.isNotEmpty()) {
            allCipy
                .filter { it.bytId?.trim().equals(cleanBytId, ignoreCase = true) }
                .forEach { cip ->
                    val key = normalizeKartaCislo(cip.kartaCislo).ifEmpty { cip.kartaCislo.trim() }
                    if (key.isNotEmpty()) combinedMap[key] = cip
                }
        }

        val isHandover = record.actionType == HandoverActionType.PREDANI
        affectedCodes.forEach { rawCode ->
            val key = normalizeKartaCislo(rawCode).ifEmpty { rawCode }
            if (!combinedMap.containsKey(key)) {
                val existing = normalizedLookup[key] ?: chipsById[rawCode]
                combinedMap[key] = existing ?: CipDocument(
                    kartaCislo = rawCode,
                    systemId = 0L,
                    bytId = cleanBytId.ifEmpty { null },
                    cp = record.cp.trim(),
                    puvodniOznaceni = record.prostor.trim().uppercase().ifEmpty { "—" },
                    kategorie = "byt",
                    aktivni = isHandover
                )
            }
        }

        val comparator = compareBy<CipDocument> {
            if (it.systemId > 0L) it.systemId else Long.MAX_VALUE
        }.thenBy { it.kartaCislo }

        val sortedAll = combinedMap.values.sortedWith(comparator)
        val active = sortedAll.filter { it.aktivni }
        val deactivated = sortedAll.filter { !it.aktivni }

        return ResolvedUnitChips(
            allUnitChips = sortedAll,
            activeChips = active,
            deactivatedChips = deactivated,
            affectedChipCodes = affectedCodes,
            affectedNormalizedSet = affectedNormSet
        )
    }

    fun isChipAffected(chip: CipDocument, affectedNormalizedSet: Set<String>): Boolean {
        val norm = normalizeKartaCislo(chip.kartaCislo).ifEmpty { chip.kartaCislo.trim() }
        return norm in affectedNormalizedSet || chip.kartaCislo.trim() in affectedNormalizedSet
    }

    fun buildEmailSubject(
        template: PredavaciFormularTemplate,
        record: PredavaciProtokolRecord
    ): String = template.formatEmailSubject(
        prostor = record.prostor,
        uzivatel = PredavaciProtokolRecord.deduplicateUserName(record.uzivatel),
        cp = record.cp,
        dum = template.formatDumLabel(record.cp)
    )

    fun buildEmailBodyText(
        record: PredavaciProtokolRecord,
        template: PredavaciFormularTemplate,
        chipsById: Map<String, CipDocument>,
        allCipy: Collection<CipDocument> = chipsById.values
    ): String {
        val actionType = HandoverActionType.fromRaw(record.typUkonu)
        val dateStr = formatTimestamp(record.sentAtMillis)
        val dumLabel = template.formatDumLabel(record.cp)
        val prostorWithByt = formatProstorWithBytId(record.prostor, record.bytId)
        val cleanUzivatel = PredavaciProtokolRecord.deduplicateUserName(record.uzivatel)
        val resolved = resolveUnitChips(record, chipsById, allCipy)
        val formattedDeclaration = template.formatDeclarationText(
            prostor = prostorWithByt,
            dum = dumLabel,
            uzivatel = cleanUzivatel,
            cp = record.cp
        )

        return buildString {
            appendLine("BDS PORTÁL · EVIDENCE PŘÍSTUPOVÝCH ČIPŮ")
            if (template.hlavickaOrganizace.isNotBlank()) {
                appendLine(template.hlavickaOrganizace)
            }
            appendLine(record.nazevProtokolu.ifBlank { template.nazev })
            appendLine("========================================")
            appendLine("Předmět úkonu: ${actionType.protocolCheckboxLabelCs} (${actionType.labelCs})")
            appendLine("Pro dům / vchod: $dumLabel")
            appendLine("Číslo bytu / jednotky: $prostorWithByt")
            appendLine("Jméno vlastníka / uživatele: ${cleanUzivatel.ifBlank { "—" }}")
            if (record.emailPrijemce.isNotBlank()) {
                appendLine("E-mail příjemce: ${record.emailPrijemce}")
            }
            appendLine("Datum a čas vystavení: $dateStr hod.")
            appendLine()
            val badgePrefix = if (actionType == HandoverActionType.PREDANI) "Předávaný" else "Odebíraný"
            appendLine("Dotčené čipy v tomto úkonu (${resolved.affectedChipCodes.size}):")
            if (resolved.affectedChipCodes.isEmpty()) {
                appendLine(" - Nebyly vybrány žádné čipy")
            } else {
                resolved.affectedChipCodes.forEach { chipId ->
                    appendLine(" • $badgePrefix: $chipId")
                }
            }
            appendLine()
            appendLine(
                "Souhrn čipů jednotky: Celkem ${resolved.allUnitChips.size} ks | " +
                    "Aktivní ${resolved.activeChips.size} ks | " +
                    "Deaktivované ${resolved.deactivatedChips.size} ks"
            )
            if (record.poznamka.isNotBlank()) {
                appendLine()
                appendLine("Poznámka k předání / odebrání čipu:")
                appendLine(record.poznamka)
            }
            if (formattedDeclaration.isNotBlank()) {
                appendLine()
                appendLine("Prohlášení:")
                appendLine(formattedDeclaration)
            }
            appendLine()
            appendLine("Odesláno z aplikace: ${record.odeslanoZ}")
        }.trim()
    }

    fun buildMailtoUriString(
        to: String,
        cc: String,
        subject: String,
        body: String
    ): String {
        val encodedTo = Uri.encode(to.trim())
        val params = buildList {
            if (cc.trim().isNotEmpty()) add("cc=${Uri.encode(cc.trim())}")
            if (subject.trim().isNotEmpty()) add("subject=${Uri.encode(subject.trim())}")
            if (body.trim().isNotEmpty()) add("body=${Uri.encode(body.trim())}")
        }
        return if (params.isEmpty()) {
            "mailto:$encodedTo"
        } else {
            "mailto:$encodedTo?${params.joinToString("&")}"
        }
    }

    fun normalizeLogoDataUrl(rawLogoBase64: String): String {
        val trimmed = rawLogoBase64.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("data:image/", ignoreCase = true)) {
            trimmed
        } else {
            "data:image/png;base64,$trimmed"
        }
    }

    fun buildHtmlDocument(
        record: PredavaciProtokolRecord,
        template: PredavaciFormularTemplate,
        chipsById: Map<String, CipDocument>,
        allCipy: Collection<CipDocument> = chipsById.values
    ): String {
        val vzhled = template.vzhled
        val primary = escapeHtml(vzhled.primarniBarva)
        val accent = escapeHtml(vzhled.akcentBarva)
        val alignCss = if (vzhled.isLogoCentered) "center" else "left"
        val logoDataUrl = normalizeLogoDataUrl(vzhled.logoBase64)

        val actionType = HandoverActionType.fromRaw(record.typUkonu)
        val isPredani = actionType == HandoverActionType.PREDANI
        val actionLabel = actionType.labelCs

        val dateOnlyStr = formatDateOnly(record.sentAtMillis)
        val timeOnlyStr = formatTimeOnly(record.sentAtMillis)
        val dateStr = "$dateOnlyStr $timeOnlyStr"
        val issuedDateTimeHod = "$dateOnlyStr · $timeOnlyStr hod."

        val cleanUzivatel = PredavaciProtokolRecord.deduplicateUserName(record.uzivatel)
        val protocolTitle = escapeHtml(record.nazevProtokolu.ifBlank { template.nazev })
        val cpDisplay = escapeHtml(record.cp.ifBlank { "—" })
        val prostorDisplay = escapeHtml(record.prostor.ifBlank { "—" })
        val uzivatelDisplay = escapeHtml(cleanUzivatel.ifBlank { "—" })
        val dumDisplay = escapeHtml(template.formatDumLabel(record.cp))
        val prostorWithBytRaw = formatProstorWithBytId(record.prostor, record.bytId)
        val prostorWithBytDisplay = escapeHtml(prostorWithBytRaw)
        val uzivatelWithEmailDisplay = buildString {
            append("<strong>$uzivatelDisplay</strong>")
            if (record.emailPrijemce.isNotBlank()) {
                append(""" <span style="color:#475569;font-size:10px;">(${escapeHtml(record.emailPrijemce.trim())})</span>""")
            }
        }

        val resolved = resolveUnitChips(record, chipsById, allCipy)
        val formattedDeclaration = template.formatDeclarationText(
            prostor = prostorWithBytRaw,
            dum = template.formatDumLabel(record.cp),
            uzivatel = cleanUzivatel,
            cp = record.cp
        )

        val logoOrBadgeHtml = if (logoDataUrl.isNotEmpty() && isSafeDataImageUri(logoDataUrl)) {
            """
            <div class="logo-wrap" style="text-align:$alignCss;">
                <img src="$logoDataUrl" style="width:${vzhled.logoSirkaPx}px;max-width:100%;height:auto;" alt="Logo organizace" />
            </div>
            """.trimIndent()
        } else {
            """
            <div class="logo-wrap" style="text-align:$alignCss;">
                <span class="bds-logo-badge">BDS</span>
            </div>
            """.trimIndent()
        }

        val orgSubtitleHtml = if (template.hlavickaOrganizace.isNotBlank()) {
            """<div class="org-subtitle" style="text-align:$alignCss;">${escapeHtml(template.hlavickaOrganizace)}</div>"""
        } else {
            ""
        }

        // Section 2: 2-column identification grid
        val showDum = template.isPrintSectionEnabled("dum")
        val showProstor = template.isPrintSectionEnabled("prostor")
        val showUzivatel = template.isPrintSectionEnabled("uzivatel")
        val showDatumACas = template.isPrintSectionEnabled("datumACas")

        val identificationGridHtml = if (showDum || showProstor || showUzivatel || showDatumACas) {
            """
            <div class="section avoid-break">
                <div class="section-title">Identifikační údaje jednotky</div>
                <table class="data-table">
                    <tr>
                        <td class="meta-label">Pro dům / vchod</td>
                        <td class="meta-val">$dumDisplay</td>
                        <td class="meta-label">Číslo bytu / jednotky</td>
                        <td class="meta-val"><strong>$prostorWithBytDisplay</strong></td>
                    </tr>
                    <tr>
                        <td class="meta-label">Jméno vlastníka / uživatele</td>
                        <td class="meta-val">$uzivatelWithEmailDisplay</td>
                        <td class="meta-label">Datum a čas vystavení</td>
                        <td class="meta-val">${escapeHtml(issuedDateTimeHod)}</td>
                    </tr>
                </table>
            </div>
            """.trimIndent()
        } else {
            ""
        }

        // Section 3: Předmět úkonu (typUkonu) with two checkboxes
        val predaniCheck = if (isPredani) "&#10003;" else "&nbsp;"
        val vraceniCheck = if (!isPredani) "&#10003;" else "&nbsp;"
        val predaniBoxClass = if (isPredani) "chk-box chk-checked" else "chk-box"
        val vraceniBoxClass = if (!isPredani) "chk-box chk-checked-danger" else "chk-box"

        val typUkonuHtml = if (template.isPrintSectionEnabled("typUkonu")) {
            """
            <div class="section avoid-break">
                <div class="section-title">Předmět úkonu (${escapeHtml(actionLabel)})</div>
                <div class="action-checkbox-row">
                    <div class="chk-item">
                        <span class="$predaniBoxClass">[$predaniCheck]</span>
                        <span class="chk-label ${if (isPredani) "chk-active-text" else ""}">Předání čipu</span>
                    </div>
                    <div class="chk-item">
                        <span class="$vraceniBoxClass">[$vraceniCheck]</span>
                        <span class="chk-label ${if (!isPredani) "chk-active-text" else ""}">Odebrání / deaktivace čipu (${escapeHtml(HandoverActionType.VRACENI.labelCs)})</span>
                    </div>
                </div>
            </div>
            """.trimIndent()
        } else {
            ""
        }

        // Section 4: Dotčené čipy v tomto úkonu (dotceneCipy) + Section 5: 3-column summary counts
        val affectedChipsPillsHtml = if (resolved.affectedChipCodes.isEmpty()) {
            """<span style="color:#64748B;font-style:italic;">Nebyly vybrány žádné čipy</span>"""
        } else {
            resolved.affectedChipCodes.joinToString(" ") { code ->
                val badgeClass = if (isPredani) "affected-pill affected-pill-green" else "affected-pill affected-pill-red"
                val prefix = if (isPredani) "Předávaný" else "Odebíraný"
                """<span class="$badgeClass">$prefix: <strong class="mono">${escapeHtml(code)}</strong></span>"""
            }
        }

        val dotceneCipyAndSummaryHtml = if (template.isPrintSectionEnabled("dotceneCipy")) {
            """
            <div class="section avoid-break">
                <div class="section-title">Dotčené čipy v tomto úkonu (${resolved.affectedChipCodes.size} ks)</div>
                <div class="affected-chips-box">
                    $affectedChipsPillsHtml
                </div>
                <table class="summary-counts-table">
                    <tr>
                        <td class="summary-cell">
                            <span class="summary-label">Celkem čipů jednotky</span>
                            <span class="summary-val">(${resolved.allUnitChips.size} ks)</span>
                        </td>
                        <td class="summary-cell summary-cell-active">
                            <span class="summary-label">Aktivní čipy</span>
                            <span class="summary-val">(${resolved.activeChips.size} ks)</span>
                        </td>
                        <td class="summary-cell summary-cell-deactivated">
                            <span class="summary-label">Deaktivované čipy</span>
                            <span class="summary-val">(${resolved.deactivatedChips.size} ks)</span>
                        </td>
                    </tr>
                </table>
            </div>
            """.trimIndent()
        } else {
            ""
        }

        // Section 6: Tabulka: Aktivní čipy jednotky (aktivni == true)
        val activeRowsHtml = if (resolved.activeChips.isEmpty()) {
            """<tr><td colspan="6" style="text-align:center;color:#64748B;">Žádné aktivní čipy jednotky</td></tr>"""
        } else {
            resolved.activeChips.joinToString("\n") { chip ->
                val sysIdStr = if (chip.systemId > 0L) "#${chip.systemId}" else "—"
                val designation = chip.puvodniOznaceni.ifBlank { "—" }
                val validity = formatValidityRange(chip)
                val note = chip.poznamka.ifBlank { "—" }
                val affected = isChipAffected(chip, resolved.affectedNormalizedSet)
                val actionBadgeHtml = if (affected) {
                    if (isPredani) {
                        """ <span class="chip-status chip-action-handover">Předávaný</span>"""
                    } else {
                        """ <span class="chip-status chip-action-removal">Odebíraný</span>"""
                    }
                } else {
                    ""
                }
                val rowClass = if (affected) "row-highlighted-active" else ""
                """
                <tr class="$rowClass">
                    <td class="mono" style="text-align:center;">${escapeHtml(sysIdStr)}</td>
                    <td class="mono"><strong>${escapeHtml(chip.kartaCislo)}</strong></td>
                    <td>${escapeHtml(designation)}</td>
                    <td>${escapeHtml(validity)}</td>
                    <td><span class="chip-status chip-status-active">Aktivní</span>$actionBadgeHtml</td>
                    <td>${escapeHtml(note)}</td>
                </tr>
                """.trimIndent()
            }
        }

        val aktivniCipyHtml = if (template.isPrintSectionEnabled("aktivniCipy")) {
            """
            <div class="section">
                <div class="section-title">Aktivní čipy jednotky (${resolved.activeChips.size} ks)</div>
                <table class="data-table chips-table">
                    <thead>
                        <tr>
                            <th style="width:10%;text-align:center;">ID sys.</th>
                            <th style="width:20%;">Číslo čipu (Wiegand)</th>
                            <th style="width:18%;">Označení</th>
                            <th style="width:17%;">Platnost</th>
                            <th style="width:19%;">Stav / úkon</th>
                            <th style="width:16%;">Poznámka</th>
                        </tr>
                    </thead>
                    <tbody>
                        $activeRowsHtml
                    </tbody>
                </table>
            </div>
            """.trimIndent()
        } else {
            ""
        }

        // Section 7: Tabulka: Deaktivované čipy jednotky (aktivni == false)
        val deactivatedRowsHtml = if (resolved.deactivatedChips.isEmpty()) {
            """<tr><td colspan="6" style="text-align:center;color:#64748B;">Žádné deaktivované čipy jednotky</td></tr>"""
        } else {
            resolved.deactivatedChips.joinToString("\n") { chip ->
                val sysIdStr = if (chip.systemId > 0L) "#${chip.systemId}" else "—"
                val designation = chip.puvodniOznaceni.ifBlank { "deaktivován" }
                val validity = formatValidityRange(chip)
                val note = chip.poznamka.ifBlank { "—" }
                val affected = isChipAffected(chip, resolved.affectedNormalizedSet)
                val actionBadgeHtml = if (affected) {
                    if (!isPredani) {
                        """ <span class="chip-status chip-action-removal">Odebrán</span> <span class="chip-status chip-action-removal">Odebíraný</span>"""
                    } else {
                        """ <span class="chip-status chip-action-handover">Předán</span>"""
                    }
                } else {
                    ""
                }
                val rowClass = if (affected) "row-highlighted-deactivated" else ""
                """
                <tr class="$rowClass">
                    <td class="mono" style="text-align:center;">${escapeHtml(sysIdStr)}</td>
                    <td class="mono"><strong>${escapeHtml(chip.kartaCislo)}</strong></td>
                    <td>${escapeHtml(designation)}</td>
                    <td>${escapeHtml(validity)}</td>
                    <td><span class="chip-status chip-status-deactivated">Deaktivován (DEAKTIVOVÁN)</span>$actionBadgeHtml</td>
                    <td>${escapeHtml(note)}</td>
                </tr>
                """.trimIndent()
            }
        }

        val deaktivovaneCipyHtml = if (template.isPrintSectionEnabled("deaktivovaneCipy")) {
            """
            <div class="section">
                <div class="section-title">Deaktivované čipy jednotky (${resolved.deactivatedChips.size} ks)</div>
                <table class="data-table chips-table">
                    <thead>
                        <tr>
                            <th style="width:10%;text-align:center;">ID sys.</th>
                            <th style="width:20%;">Číslo čipu (Wiegand)</th>
                            <th style="width:18%;">Označení</th>
                            <th style="width:17%;">Platnost</th>
                            <th style="width:19%;">Stav / úkon</th>
                            <th style="width:16%;">Poznámka</th>
                        </tr>
                    </thead>
                    <tbody>
                        $deactivatedRowsHtml
                    </tbody>
                </table>
            </div>
            """.trimIndent()
        } else {
            ""
        }

        // Section 8: Poznámka k předání / odebrání čipu (poznamka)
        val noteContentHtml = if (record.poznamka.isNotBlank()) {
            escapeHtml(record.poznamka).replace("\n", "<br/>")
        } else {
            """<div class="handwritten-note-line">&nbsp;</div>"""
        }

        val poznamkaHtml = if (template.isPrintSectionEnabled("poznamka")) {
            """
            <div class="section avoid-break">
                <div class="section-title">Poznámka k předání / odebrání čipu</div>
                <div class="box">$noteContentHtml</div>
            </div>
            """.trimIndent()
        } else {
            ""
        }

        // Section 9: Prohlášení a podpisy (podpisy)
        val podpisyHtml = if (template.isPrintSectionEnabled("podpisy")) {
            """
            <div class="declaration-signatures-block">
                <div class="section">
                    <div class="section-title">Prohlášení</div>
                    <div class="box">${escapeHtml(formattedDeclaration).replace("\n", "<br/>")}</div>
                </div>
                <div class="signatures">
                    <div class="sig-col">
                        <div class="sig-caption">Dne <strong>${escapeHtml(dateOnlyStr)}</strong> v <strong>${escapeHtml(timeOnlyStr)}</strong> hod.</div>
                        <div class="sig-box">Podpis zástupce domu / správce (Předal / Správce)</div>
                    </div>
                    <div class="sig-col">
                        <div class="sig-caption">Potvrzuji převzetí / odevzdání:</div>
                        <div class="sig-box">Podpis vlastníka / uživatele bytu ($uzivatelDisplay · $prostorDisplay)</div>
                    </div>
                </div>
            </div>
            """.trimIndent()
        } else {
            ""
        }

        // Render sections respecting the configured order while grouping the 2-column identification grid once
        val orderedKeys = template.orderedPrintSectionKeys()
        var idGridEmitted = false
        val bodyRowsHtml = buildString {
            for (sectionKey in orderedKeys) {
                val sectionHtml = when (sectionKey) {
                    "dum", "prostor", "uzivatel", "datumACas" -> {
                        if (!idGridEmitted) {
                            idGridEmitted = true
                            identificationGridHtml
                        } else {
                            ""
                        }
                    }
                    "typUkonu" -> typUkonuHtml
                    "dotceneCipy" -> dotceneCipyAndSummaryHtml
                    "aktivniCipy" -> aktivniCipyHtml
                    "deaktivovaneCipy" -> deaktivovaneCipyHtml
                    "poznamka" -> poznamkaHtml
                    "podpisy" -> podpisyHtml
                    else -> ""
                }
                if (sectionHtml.isNotBlank()) {
                    appendLine(
                        """
                        <tr>
                            <td class="layout-cell">
                                $sectionHtml
                            </td>
                        </tr>
                        """.trimIndent()
                    )
                }
            }
        }

        return """
        <!DOCTYPE html>
        <html lang="cs">
        <head>
            <meta charset="UTF-8" />
            <meta name="viewport" content="width=device-width, initial-scale=1.0" />
            <style>
                @page {
                    size: A4 portrait;
                    margin: 12mm;
                    @top-right {
                        content: "Strana " counter(page) " / " counter(pages);
                        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                        font-size: 8.5pt;
                        color: #64748B;
                    }
                    @bottom-right {
                        content: "Strana " counter(page) " / " counter(pages);
                        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                        font-size: 8.5pt;
                        color: #64748B;
                    }
                }
                * { box-sizing: border-box; }
                html, body {
                    margin: 0;
                    padding: 0;
                    background: #FFFFFF;
                    color: #0F172A;
                    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                    font-size: 11px;
                    line-height: 1.35;
                    -webkit-print-color-adjust: exact;
                    print-color-adjust: exact;
                }
                body {
                    padding: 12px;
                }
                .page-container {
                    max-width: 780px;
                    margin: 0 auto;
                }
                table.print-layout {
                    width: 100%;
                    border-collapse: collapse;
                    border: none;
                }
                table.print-layout > thead {
                    display: table-header-group;
                }
                table.print-layout > tfoot {
                    display: table-footer-group;
                }
                .layout-header-cell,
                .layout-cell,
                .layout-footer-cell {
                    border: none;
                    padding: 0;
                    background: transparent;
                    text-align: left;
                    vertical-align: top;
                    font-weight: normal;
                }
                .repeat-header {
                    border: 1.5px solid $primary;
                    border-bottom: 2.5px solid $primary;
                    border-radius: 8px 8px 0 0;
                    background: #F8FAFC;
                    padding: 10px 14px 8px 14px;
                    margin-bottom: 8px;
                }
                .header-top-row {
                    display: flex;
                    justify-content: space-between;
                    align-items: flex-start;
                    gap: 12px;
                }
                .header-brand-col {
                    flex: 1;
                }
                .logo-wrap { margin-bottom: 4px; }
                .logo-wrap img {
                    max-height: 52px;
                    object-fit: contain;
                }
                .bds-logo-badge {
                    display: inline-block;
                    background: $primary;
                    color: #FFFFFF;
                    font-weight: 800;
                    font-size: 13px;
                    letter-spacing: 1px;
                    padding: 4px 10px;
                    border-radius: 6px;
                }
                .portal-eyebrow {
                    font-size: 9.5px;
                    font-weight: 800;
                    letter-spacing: 0.7px;
                    color: $primary;
                    text-transform: uppercase;
                    margin-bottom: 2px;
                }
                .doc-title {
                    font-size: 16px;
                    font-weight: 800;
                    color: $primary;
                    margin: 0;
                    line-height: 1.2;
                }
                .org-subtitle {
                    font-size: 10.5px;
                    font-weight: 600;
                    color: #334155;
                    margin-top: 2px;
                }
                .issued-box {
                    border: 1px solid $primary;
                    border-radius: 6px;
                    background: #FFFFFF;
                    padding: 5px 10px;
                    text-align: right;
                    white-space: nowrap;
                }
                .issued-box-label {
                    font-size: 9px;
                    font-weight: 700;
                    text-transform: uppercase;
                    color: #64748B;
                }
                .issued-box-value {
                    font-size: 10.5px;
                    font-weight: 800;
                    color: $primary;
                }
                .header-meta-strip {
                    margin-top: 7px;
                    padding-top: 6px;
                    border-top: 1px solid #CBD5E1;
                    display: flex;
                    flex-wrap: wrap;
                    justify-content: space-between;
                    align-items: center;
                    gap: 6px 12px;
                    font-size: 10px;
                    color: #334155;
                }
                .header-id-summary {
                    font-weight: 700;
                    color: #0F172A;
                }
                .header-strip-pillars {
                    display: flex;
                    flex-wrap: wrap;
                    gap: 8px;
                    font-size: 10px;
                    color: #334155;
                }
                .section {
                    margin-bottom: 8px;
                }
                .section-title {
                    font-size: 10px;
                    font-weight: 800;
                    text-transform: uppercase;
                    letter-spacing: 0.45px;
                    color: $primary;
                    margin-bottom: 4px;
                }
                .action-checkbox-row {
                    display: flex;
                    flex-wrap: wrap;
                    gap: 18px;
                    border: 1px solid #CBD5E1;
                    background: #F8FAFC;
                    border-radius: 6px;
                    padding: 6px 10px;
                }
                .chk-item {
                    display: flex;
                    align-items: center;
                    gap: 6px;
                    font-size: 11px;
                }
                .chk-box {
                    font-family: monospace;
                    font-weight: 800;
                    color: #64748B;
                }
                .chk-checked {
                    color: #047857;
                }
                .chk-checked-danger {
                    color: #B91C1C;
                }
                .chk-active-text {
                    font-weight: 700;
                    color: #0F172A;
                }
                .affected-chips-box {
                    border: 1.5px solid $primary;
                    background: #F8FAFC;
                    border-radius: 6px;
                    padding: 7px 10px;
                    display: flex;
                    flex-wrap: wrap;
                    gap: 6px;
                    margin-bottom: 6px;
                }
                .affected-pill {
                    display: inline-block;
                    padding: 2px 8px;
                    border-radius: 5px;
                    font-size: 10.5px;
                    font-weight: 700;
                }
                .affected-pill-green {
                    background: #ECFDF5;
                    color: #047857;
                    border: 1px solid #A7F3D0;
                }
                .affected-pill-red {
                    background: #FEF2F2;
                    color: #B91C1C;
                    border: 1px solid #FECACA;
                }
                table.summary-counts-table {
                    width: 100%;
                    border-collapse: collapse;
                }
                table.summary-counts-table td.summary-cell {
                    width: 33.33%;
                    border: 1px solid #CBD5E1;
                    background: #F8FAFC;
                    padding: 5px 8px;
                    text-align: center;
                    font-size: 10.5px;
                }
                table.summary-counts-table td.summary-cell-active {
                    background: #F0FDF4;
                    color: #047857;
                }
                table.summary-counts-table td.summary-cell-deactivated {
                    background: #FEF2F2;
                    color: #B91C1C;
                }
                .summary-label {
                    font-weight: 600;
                }
                .summary-val {
                    font-weight: 800;
                    margin-left: 4px;
                }
                table.data-table {
                    width: 100%;
                    border-collapse: collapse;
                }
                table.data-table th,
                table.data-table td {
                    border: 1px solid #CBD5E1;
                    padding: 4px 6px;
                    text-align: left;
                    vertical-align: top;
                    font-size: 10.5px;
                }
                table.data-table th {
                    background: #F1F5F9;
                    color: $primary;
                    font-size: 10px;
                    font-weight: 700;
                }
                table.data-table tr {
                    break-inside: avoid;
                    page-break-inside: avoid;
                }
                table.chips-table thead {
                    display: table-header-group;
                }
                .row-highlighted-active {
                    background: #F0FDF4;
                }
                .row-highlighted-deactivated {
                    background: #FFF1F2;
                }
                .meta-label {
                    width: 21%;
                    color: #475569;
                    font-weight: 600;
                    background: #F8FAFC;
                }
                .meta-val {
                    width: 29%;
                }
                .mono { font-family: monospace; }
                .chip-status {
                    display: inline-block;
                    font-size: 9px;
                    font-weight: 700;
                    padding: 1px 5px;
                    border-radius: 4px;
                }
                .chip-status-active {
                    background: #ECFDF5;
                    color: #047857;
                }
                .chip-status-deactivated {
                    background: #FEF2F2;
                    color: #B91C1C;
                }
                .chip-action-handover {
                    background: #047857;
                    color: #FFFFFF;
                }
                .chip-action-removal {
                    background: #B91C1C;
                    color: #FFFFFF;
                }
                .box {
                    border: 1px solid #CBD5E1;
                    border-left: 3.5px solid $primary;
                    border-radius: 5px;
                    padding: 7px 10px;
                    background: #F8FAFC;
                    font-size: 10.5px;
                    line-height: 1.35;
                }
                .handwritten-note-line {
                    border-bottom: 1px dashed #94A3B8;
                    height: 18px;
                }
                .avoid-break {
                    break-inside: avoid;
                    page-break-inside: avoid;
                }
                .declaration-signatures-block {
                    break-inside: avoid;
                    page-break-inside: avoid;
                    padding-top: 2px;
                }
                .signatures {
                    display: flex;
                    gap: 24px;
                    margin-top: 14px;
                    margin-bottom: 6px;
                    break-inside: avoid;
                    page-break-inside: avoid;
                }
                .sig-col {
                    flex: 1;
                    display: flex;
                    flex-direction: column;
                    justify-content: space-between;
                }
                .sig-caption {
                    font-size: 10px;
                    color: #334155;
                    margin-bottom: 24px;
                }
                .sig-box {
                    border-top: 1.5px solid #475569;
                    padding-top: 4px;
                    font-size: 10px;
                    color: #475569;
                    text-align: center;
                }
                .repeat-footer {
                    margin-top: 6px;
                    padding: 5px 10px;
                    border-top: 1px solid #CBD5E1;
                    background: #F8FAFC;
                    font-size: 9.5px;
                    color: #64748B;
                    display: flex;
                    justify-content: space-between;
                    align-items: center;
                }
                @media print {
                    body {
                        padding: 0;
                        font-size: 10.5px;
                    }
                    .page-container {
                        max-width: none;
                        width: 100%;
                    }
                    .repeat-header {
                        padding: 8px 12px 7px 12px;
                        margin-bottom: 6px;
                    }
                    .logo-wrap img {
                        max-height: 44px;
                    }
                }
            </style>
        </head>
        <body>
            <div class="page-container">
                <table class="print-layout">
                    <thead>
                        <tr>
                            <th class="layout-header-cell">
                                <div class="repeat-header">
                                    <div class="header-top-row">
                                        <div class="header-brand-col" style="text-align:$alignCss;">
                                            $logoOrBadgeHtml
                                            <div class="portal-eyebrow">BDS PORTÁL · EVIDENCE PŘÍSTUPOVÝCH ČIPŮ</div>
                                            <h1 class="doc-title" style="text-align:$alignCss;">$protocolTitle</h1>
                                            $orgSubtitleHtml
                                        </div>
                                        <div class="issued-box">
                                            <div class="issued-box-label">Datum vystavení</div>
                                            <div class="issued-box-value">${escapeHtml(issuedDateTimeHod)}</div>
                                        </div>
                                    </div>
                                    <div class="header-meta-strip">
                                        <span class="header-id-summary">Vchod č.p. $cpDisplay • $prostorDisplay • $uzivatelDisplay</span>
                                        <div class="header-strip-pillars">
                                            <span><strong>Vchod (č.p.):</strong> $cpDisplay</span>
                                            <span>|</span>
                                            <span><strong>Prostor:</strong> $prostorDisplay</span>
                                            <span>|</span>
                                            <span><strong>Uživatel:</strong> $uzivatelDisplay</span>
                                            <span>|</span>
                                            <span><strong>Vystaveno:</strong> ${escapeHtml(dateStr)}</span>
                                        </div>
                                    </div>
                                </div>
                            </th>
                        </tr>
                    </thead>
                    <tfoot>
                        <tr>
                            <td class="layout-footer-cell">
                                <div class="repeat-footer">
                                    <span>BDS PORTÁL · ${escapeHtml(record.odeslanoZ)} • accent: $accent</span>
                                    <span>$prostorDisplay (č.p. $cpDisplay) • ${escapeHtml(dateStr)}</span>
                                </div>
                            </td>
                        </tr>
                    </tfoot>
                    <tbody>
                        $bodyRowsHtml
                    </tbody>
                </table>
            </div>
        </body>
        </html>
        """.trimIndent()
    }

    private fun isSafeDataImageUri(url: String): Boolean {
        val low = url.lowercase()
        return low.startsWith("data:image/png;base64,") ||
            low.startsWith("data:image/jpeg;base64,") ||
            low.startsWith("data:image/jpg;base64,") ||
            low.startsWith("data:image/webp;base64,") ||
            low.startsWith("data:image/gif;base64,") ||
            low.startsWith("data:image/svg+xml;base64,")
    }

    fun escapeHtml(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}
