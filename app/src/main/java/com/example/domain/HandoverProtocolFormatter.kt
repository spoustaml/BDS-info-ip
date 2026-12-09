package com.example.domain

import android.net.Uri
import com.example.data.firebase.CipDocument
import com.example.data.firebase.HandoverActionType
import com.example.data.firebase.PredavaciFormularTemplate
import com.example.data.firebase.PredavaciProtokolRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object HandoverProtocolFormatter {

    fun formatTimestamp(millis: Long): String {
        val target = if (millis > 0L) millis else System.currentTimeMillis()
        val sdf = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.forLanguageTag("cs-CZ"))
        return sdf.format(Date(target))
    }

    fun buildEmailSubject(
        template: PredavaciFormularTemplate,
        record: PredavaciProtokolRecord
    ): String = template.formatEmailSubject(
        prostor = record.prostor,
        uzivatel = record.uzivatel,
        cp = record.cp
    )

    fun buildEmailBodyText(
        record: PredavaciProtokolRecord,
        template: PredavaciFormularTemplate,
        chipsById: Map<String, CipDocument>
    ): String {
        val actionLabel = HandoverActionType.fromRaw(record.typUkonu).labelCs
        val dateStr = formatTimestamp(record.sentAtMillis)
        return buildString {
            if (template.hlavickaOrganizace.isNotBlank()) {
                appendLine(template.hlavickaOrganizace)
            }
            appendLine(record.nazevProtokolu.ifBlank { template.nazev })
            appendLine("========================================")
            appendLine("Typ úkonu: $actionLabel")
            appendLine("Datum a čas: $dateStr")
            if (record.bytId.isNotBlank()) appendLine("ID bytu: ${record.bytId}")
            appendLine("Číslo popisné (vchod): ${record.cp.ifBlank { "—" }}")
            appendLine("Prostor / byt: ${record.prostor.ifBlank { "—" }}")
            appendLine("Uživatel / nájemce: ${record.uzivatel.ifBlank { "—" }}")
            if (record.emailPrijemce.isNotBlank()) {
                appendLine("E-mail příjemce: ${record.emailPrijemce}")
            }
            appendLine()
            appendLine("Přehled čipů (${record.predaneCipy.size}):")
            if (record.predaneCipy.isEmpty()) {
                appendLine(" - (žádné čipy nevybrány)")
            } else {
                record.predaneCipy.forEachIndexed { idx, chipId ->
                    val chip = chipsById[chipId]
                    val notePart = chip?.puvodniOznaceni?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                    val statusPart = chip?.let { if (it.aktivni) " [AKTIVNÍ]" else " [DEAKTIVOVÁN]" }.orEmpty()
                    appendLine(" ${idx + 1}. Čip $chipId$notePart$statusPart")
                }
            }
            if (record.poznamka.isNotBlank()) {
                appendLine()
                appendLine("Poznámka:")
                appendLine(record.poznamka)
            }
            if (template.textProhlaseni.isNotBlank()) {
                appendLine()
                appendLine("Prohlášení:")
                appendLine(template.textProhlaseni)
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
        chipsById: Map<String, CipDocument>
    ): String {
        val vzhled = template.vzhled
        val primary = escapeHtml(vzhled.primarniBarva)
        val accent = escapeHtml(vzhled.akcentBarva)
        val alignCss = if (vzhled.isLogoCentered) "center" else "left"
        val logoDataUrl = normalizeLogoDataUrl(vzhled.logoBase64)
        val actionLabel = HandoverActionType.fromRaw(record.typUkonu).labelCs
        val dateStr = formatTimestamp(record.sentAtMillis)
        val protocolTitle = escapeHtml(record.nazevProtokolu.ifBlank { template.nazev })
        val cpDisplay = escapeHtml(record.cp.ifBlank { "—" })
        val prostorDisplay = escapeHtml(record.prostor.ifBlank { "—" })
        val uzivatelDisplay = escapeHtml(record.uzivatel.ifBlank { "—" })

        val chipRowsHtml = if (record.predaneCipy.isEmpty()) {
            """<tr><td colspan="4" style="text-align:center;color:#64748B;">Nebyly vybrány žádné čipy</td></tr>"""
        } else {
            record.predaneCipy.mapIndexed { index, chipId ->
                val chip = chipsById[chipId]
                val statusText = when {
                    chip == null -> "Nový / externí"
                    chip.aktivni -> "AKTIVNÍ"
                    else -> "DEAKTIVOVÁN"
                }
                val statusClass = when {
                    chip == null -> "chip-status-neutral"
                    chip.aktivni -> "chip-status-active"
                    else -> "chip-status-deactivated"
                }
                val designation = chip?.puvodniOznaceni?.ifBlank { "—" } ?: "—"
                val category = chip?.resolvedKategorie?.labelCs ?: "—"
                """
                <tr>
                    <td style="text-align:center;">${index + 1}</td>
                    <td class="mono"><strong>${escapeHtml(chipId)}</strong></td>
                    <td>${escapeHtml(designation)} (${escapeHtml(category)})</td>
                    <td><span class="chip-status $statusClass">${escapeHtml(statusText)}</span></td>
                </tr>
                """.trimIndent()
            }.joinToString("\n")
        }

        val logoBlockHtml = if (logoDataUrl.isNotEmpty() && isSafeDataImageUri(logoDataUrl)) {
            """
            <div class="logo-wrap" style="text-align:$alignCss;">
                <img src="$logoDataUrl" style="width:${vzhled.logoSirkaPx}px;max-width:100%;height:auto;" alt="Logo organizace" />
            </div>
            """.trimIndent()
        } else {
            ""
        }

        val orgHtml = if (template.hlavickaOrganizace.isNotBlank()) {
            """<div class="org-title" style="text-align:$alignCss;">${escapeHtml(template.hlavickaOrganizace)}</div>"""
        } else {
            ""
        }

        val noteSectionHtml = if (record.poznamka.isNotBlank()) {
            """
            <tr>
                <td class="layout-cell">
                    <div class="section avoid-break">
                        <div class="section-title">Poznámka</div>
                        <div class="box">${escapeHtml(record.poznamka).replace("\n", "<br/>")}</div>
                    </div>
                </td>
            </tr>
            """.trimIndent()
        } else {
            ""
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
                    font-size: 11.5px;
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
                .logo-wrap { margin-bottom: 5px; }
                .logo-wrap img {
                    max-height: 46px;
                    object-fit: contain;
                }
                .org-title {
                    font-size: 10.5px;
                    font-weight: 700;
                    letter-spacing: 0.4px;
                    color: $accent;
                    text-transform: uppercase;
                    margin-bottom: 2px;
                }
                .doc-title {
                    font-size: 16.5px;
                    font-weight: 800;
                    color: $primary;
                    margin: 0;
                    line-height: 1.2;
                }
                .header-meta-strip {
                    margin-top: 6px;
                    padding-top: 6px;
                    border-top: 1px solid #CBD5E1;
                    display: flex;
                    flex-wrap: wrap;
                    justify-content: space-between;
                    align-items: center;
                    gap: 6px 12px;
                    font-size: 10.5px;
                    color: #334155;
                }
                .header-id-summary {
                    font-weight: 600;
                    color: #0F172A;
                }
                .badge-row {
                    display: flex;
                    flex-wrap: wrap;
                    align-items: center;
                    gap: 5px;
                }
                .badge {
                    display: inline-block;
                    padding: 2px 8px;
                    border-radius: 999px;
                    font-size: 10px;
                    font-weight: 700;
                    background: $primary;
                    color: #FFFFFF;
                }
                .badge-outline {
                    display: inline-block;
                    padding: 1.5px 7px;
                    border-radius: 999px;
                    font-size: 10px;
                    font-weight: 600;
                    border: 1px solid $accent;
                    color: $accent;
                    background: #FFFFFF;
                }
                .section {
                    margin-bottom: 8px;
                }
                .section-title {
                    font-size: 10.5px;
                    font-weight: 800;
                    text-transform: uppercase;
                    letter-spacing: 0.45px;
                    color: $primary;
                    margin-bottom: 4px;
                }
                table.data-table {
                    width: 100%;
                    border-collapse: collapse;
                }
                table.data-table th,
                table.data-table td {
                    border: 1px solid #CBD5E1;
                    padding: 4px 7px;
                    text-align: left;
                    vertical-align: top;
                    font-size: 11px;
                }
                table.data-table th {
                    background: #F1F5F9;
                    color: $primary;
                    font-size: 10.5px;
                    font-weight: 700;
                }
                table.data-table tr {
                    break-inside: avoid;
                    page-break-inside: avoid;
                }
                table.chips-table thead {
                    display: table-header-group;
                }
                .meta-label {
                    width: 19%;
                    color: #475569;
                    font-weight: 600;
                    background: #F8FAFC;
                }
                .meta-val {
                    width: 31%;
                }
                .mono { font-family: monospace; }
                .chip-status {
                    display: inline-block;
                    font-size: 9.5px;
                    font-weight: 700;
                    padding: 1px 6px;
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
                .chip-status-neutral {
                    background: #F1F5F9;
                    color: #475569;
                }
                .box {
                    border: 1px solid #CBD5E1;
                    border-left: 3.5px solid $primary;
                    border-radius: 5px;
                    padding: 7px 10px;
                    background: #F8FAFC;
                    font-size: 11px;
                    line-height: 1.35;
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
                    margin-top: 26px;
                    margin-bottom: 6px;
                    break-inside: avoid;
                    page-break-inside: avoid;
                }
                .sig-box {
                    flex: 1;
                    border-top: 1.5px solid #475569;
                    padding-top: 4px;
                    font-size: 10.5px;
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
                .page-number-placeholder::after {
                    content: "Strana " counter(page) " / " counter(pages);
                }
                @media print {
                    body {
                        padding: 0;
                        font-size: 11px;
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
                        max-height: 40px;
                    }
                    .signatures {
                        margin-top: 24px;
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
                                    $logoBlockHtml
                                    $orgHtml
                                    <h1 class="doc-title" style="text-align:$alignCss;">$protocolTitle</h1>
                                    <div class="header-meta-strip">
                                        <span class="header-id-summary">Vchod č.p. $cpDisplay • $prostorDisplay • $uzivatelDisplay</span>
                                        <div class="badge-row">
                                            <span class="badge">${escapeHtml(actionLabel)}</span>
                                            <span class="badge-outline">${escapeHtml(dateStr)}</span>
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
                                    <span>BDS INFO čip • bds-portal-b2278 • ${escapeHtml(record.odeslanoZ)}</span>
                                    <span>$prostorDisplay (č.p. $cpDisplay) • ${escapeHtml(dateStr)}</span>
                                </div>
                            </td>
                        </tr>
                    </tfoot>
                    <tbody>
                        <tr>
                            <td class="layout-cell">
                                <div class="section avoid-break">
                                    <div class="section-title">Identifikační údaje</div>
                                    <table class="data-table">
                                        <tr>
                                            <td class="meta-label">Vchod (č.p.)</td>
                                            <td class="meta-val">$cpDisplay</td>
                                            <td class="meta-label">ID bytu (bytId)</td>
                                            <td class="meta-val mono">${escapeHtml(record.bytId.ifBlank { "—" })}</td>
                                        </tr>
                                        <tr>
                                            <td class="meta-label">Prostor / byt</td>
                                            <td class="meta-val"><strong>$prostorDisplay</strong></td>
                                            <td class="meta-label">Uživatel / nájemce</td>
                                            <td class="meta-val"><strong>$uzivatelDisplay</strong></td>
                                        </tr>
                                        <tr>
                                            <td class="meta-label">E-mail příjemce</td>
                                            <td class="meta-val">${escapeHtml(record.emailPrijemce.ifBlank { "—" })}</td>
                                            <td class="meta-label">Odesláno z</td>
                                            <td class="meta-val">${escapeHtml(record.odeslanoZ)}</td>
                                        </tr>
                                    </table>
                                </div>
                            </td>
                        </tr>
                        <tr>
                            <td class="layout-cell">
                                <div class="section">
                                    <div class="section-title">Přehled předaných / vrácených čipů (${record.predaneCipy.size})</div>
                                    <table class="data-table chips-table">
                                        <thead>
                                            <tr>
                                                <th style="width:7%;text-align:center;">#</th>
                                                <th style="width:28%;">Číslo čipu (kartaCislo)</th>
                                                <th style="width:43%;">Označení / kategorie</th>
                                                <th style="width:22%;">Stav</th>
                                            </tr>
                                        </thead>
                                        <tbody>
                                            $chipRowsHtml
                                        </tbody>
                                    </table>
                                </div>
                            </td>
                        </tr>
                        $noteSectionHtml
                        <tr>
                            <td class="layout-cell">
                                <div class="declaration-signatures-block">
                                    <div class="section">
                                        <div class="section-title">Prohlášení</div>
                                        <div class="box">${escapeHtml(template.textProhlaseni).replace("\n", "<br/>")}</div>
                                    </div>
                                    <div class="signatures">
                                        <div class="sig-box">Předal / Správce</div>
                                        <div class="sig-box">Převzal / Uživatel ($uzivatelDisplay)</div>
                                    </div>
                                </div>
                            </td>
                        </tr>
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
