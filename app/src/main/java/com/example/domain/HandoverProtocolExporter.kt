package com.example.domain

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.Base64
import android.webkit.WebView
import androidx.core.content.FileProvider
import com.example.data.firebase.CipDocument
import com.example.data.firebase.HandoverActionType
import com.example.data.firebase.PredavaciFormularTemplate
import com.example.data.firebase.PredavaciProtokolRecord
import java.io.File
import java.io.FileOutputStream

object HandoverProtocolExporter {

    fun decodeLogoBitmap(rawLogoBase64: String): Bitmap? {
        val trimmed = rawLogoBase64.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("data:image/svg", ignoreCase = true)) return null
        val base64Part = trimmed.substringAfter("base64,", missingDelimiterValue = trimmed)
            .replace("\n", "")
            .replace("\r", "")
            .trim()
        if (base64Part.isEmpty()) return null
        return runCatching {
            val bytes = Base64.decode(base64Part, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    fun launchEmailClient(
        context: Context,
        to: String,
        cc: String,
        subject: String,
        body: String
    ): Result<Unit> {
        val mailtoString = HandoverProtocolFormatter.buildMailtoUriString(
            to = to,
            cc = cc,
            subject = subject,
            body = body
        )
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse(mailtoString)
        }
        return runCatching {
            context.startActivity(intent)
        }
    }

    fun printOrSavePdfWithWebView(
        context: Context,
        webView: WebView,
        jobName: String
    ): Result<Unit> = runCatching {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: throw IllegalStateException("Služba tisku není v systému dostupná.")
        val adapter = webView.createPrintDocumentAdapter(jobName)
        printManager.print(
            jobName,
            adapter,
            PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .build()
        )
    }

    fun generateAndSharePdf(
        context: Context,
        record: PredavaciProtokolRecord,
        template: PredavaciFormularTemplate,
        chipsById: Map<String, CipDocument>,
        allCipy: Collection<CipDocument> = chipsById.values
    ): Result<Uri> = runCatching {
        val pdfFile = createPdfFile(context, record, template, chipsById, allCipy)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_SUBJECT,
                HandoverProtocolFormatter.buildEmailSubject(template, record)
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(shareIntent, "Sdílet nebo uložit protokol (PDF)")
        )
        uri
    }

    fun createPdfFile(
        context: Context,
        record: PredavaciProtokolRecord,
        template: PredavaciFormularTemplate,
        chipsById: Map<String, CipDocument>,
        allCipy: Collection<CipDocument> = chipsById.values
    ): File {
        val dir = File(context.cacheDir, "protocols").apply { mkdirs() }
        pruneOldProtocolPdfs(dir)
        val safeByt = record.bytId.ifBlank { "protokol" }
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val fileName = "BDS_protokol_${safeByt}_${System.currentTimeMillis()}.pdf"
        val outFile = File(dir, fileName)

        val logoBitmap = decodeLogoBitmap(template.vzhled.logoBase64)
        val totalPages = renderProtocolPdf(
            document = null,
            record = record,
            template = template,
            chipsById = chipsById,
            allCipy = allCipy,
            logoBitmap = logoBitmap,
            totalPages = 1
        )

        val document = PdfDocument()
        renderProtocolPdf(
            document = document,
            record = record,
            template = template,
            chipsById = chipsById,
            allCipy = allCipy,
            logoBitmap = logoBitmap,
            totalPages = totalPages
        )
        FileOutputStream(outFile).use { fos ->
            document.writeTo(fos)
        }
        document.close()
        return outFile
    }

    private fun renderProtocolPdf(
        document: PdfDocument?,
        record: PredavaciProtokolRecord,
        template: PredavaciFormularTemplate,
        chipsById: Map<String, CipDocument>,
        allCipy: Collection<CipDocument>,
        logoBitmap: Bitmap?,
        totalPages: Int
    ): Int {
        val primaryColor = parseAndroidColor(template.vzhled.primarniBarva, Color.rgb(15, 61, 110))
        val accentColor = parseAndroidColor(template.vzhled.akcentBarva, Color.rgb(147, 197, 253))

        val pageWidth = 595 // A4 portrait at 72 DPI
        val pageHeight = 842
        val margin = 34f // 12 mm at 72 DPI
        val contentWidth = (pageWidth - margin * 2).toInt()
        val footerTopY = pageHeight - margin - 14f
        val maxContentY = footerTopY - 8f

        val headerBgPaint = Paint().apply {
            color = Color.rgb(248, 250, 252)
            style = Paint.Style.FILL
        }
        val whiteFillPaint = Paint().apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val activeRowBgPaint = Paint().apply {
            color = Color.rgb(240, 253, 244)
            style = Paint.Style.FILL
        }
        val deactivatedRowBgPaint = Paint().apply {
            color = Color.rgb(255, 241, 242)
            style = Paint.Style.FILL
        }
        val tableHeaderBgPaint = Paint().apply {
            color = Color.rgb(241, 245, 249)
            style = Paint.Style.FILL
        }
        val primaryFillPaint = Paint().apply {
            color = primaryColor
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val borderPaint = Paint().apply {
            color = primaryColor
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
            isAntiAlias = true
        }
        val headerLinePaint = Paint().apply {
            color = primaryColor
            strokeWidth = 2f
        }
        val dividerPaint = Paint().apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
        }
        val accentBarPaint = Paint().apply {
            color = primaryColor
            style = Paint.Style.FILL
        }
        val badgeTextPaint = Paint().apply {
            color = Color.WHITE
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val eyebrowPaint = Paint().apply {
            color = primaryColor
            textSize = 7.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val titlePaint = Paint().apply {
            color = primaryColor
            textSize = 13.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val subtitlePaint = Paint().apply {
            color = Color.rgb(51, 65, 85)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val sectionPaint = Paint().apply {
            color = primaryColor
            textSize = 9f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val bodyPaint = TextPaint().apply {
            color = Color.rgb(15, 23, 42)
            textSize = 8.8f
            isAntiAlias = true
        }
        val boldBodyPaint = TextPaint().apply {
            color = Color.rgb(15, 23, 42)
            textSize = 8.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val mutedPaint = TextPaint().apply {
            color = Color.rgb(71, 85, 105)
            textSize = 8f
            isAntiAlias = true
        }
        val activeStatusPaint = TextPaint().apply {
            color = Color.rgb(4, 120, 87)
            textSize = 8.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val deactivatedStatusPaint = TextPaint().apply {
            color = Color.rgb(185, 28, 28)
            textSize = 8.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }

        val dateOnlyStr = HandoverProtocolFormatter.formatDateOnly(record.sentAtMillis)
        val timeOnlyStr = HandoverProtocolFormatter.formatTimeOnly(record.sentAtMillis)
        val dateStr = "$dateOnlyStr $timeOnlyStr"
        val issuedDateTimeHod = "$dateOnlyStr · $timeOnlyStr hod."

        val cleanUzivatel = PredavaciProtokolRecord.deduplicateUserName(record.uzivatel)
        val actionType = HandoverActionType.fromRaw(record.typUkonu)
        val isPredani = actionType == HandoverActionType.PREDANI
        val docTitle = record.nazevProtokolu.ifBlank { template.nazev }
        val cpDisplay = record.cp.ifBlank { "—" }
        val prostorDisplay = record.prostor.ifBlank { "—" }
        val uzivatelDisplay = cleanUzivatel.ifBlank { "—" }
        val dumDisplay = template.formatDumLabel(record.cp)
        val prostorWithBytDisplay = HandoverProtocolFormatter.formatProstorWithBytId(record.prostor, record.bytId)
        val uzivatelWithEmailDisplay = if (record.emailPrijemce.isNotBlank()) {
            "$uzivatelDisplay (${record.emailPrijemce.trim()})"
        } else {
            uzivatelDisplay
        }

        val resolved = HandoverProtocolFormatter.resolveUnitChips(record, chipsById, allCipy)
        val formattedDeclaration = template.formatDeclarationText(
            prostor = prostorWithBytDisplay,
            dum = dumDisplay,
            uzivatel = cleanUzivatel,
            cp = record.cp
        )

        var pageNumber = 0
        var currentPage: PdfDocument.Page? = null
        var canvas: android.graphics.Canvas? = null

        fun startNextPage(): Float {
            if (currentPage != null && document != null) {
                document.finishPage(currentPage)
            }
            pageNumber++
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            currentPage = document?.startPage(pageInfo)
            canvas = currentPage?.canvas

            val c = canvas
            val headerStartY = margin
            var hy = headerStartY + 8f

            val logoTargetHeight = if (logoBitmap != null && logoBitmap.width > 0 && logoBitmap.height > 0) {
                val targetWidth = template.vzhled.logoSirkaPx.coerceIn(32, 160).toFloat()
                val ratio = logoBitmap.height.toFloat() / logoBitmap.width.toFloat()
                (targetWidth * ratio).coerceAtMost(34f)
            } else {
                16f // height for BDS badge
            }
            val orgHeight = if (template.hlavickaOrganizace.isNotBlank()) 12f else 0f
            val headerHeight = 8f +
                logoTargetHeight + 4f +
                11f + // eyebrow BDS PORTÁL · EVIDENCE PŘÍSTUPOVÝCH ČIPŮ
                16f + // main doc title
                orgHeight +
                18f   // compact identification strip

            if (c != null) {
                c.drawRect(margin, headerStartY, pageWidth - margin, headerStartY + headerHeight, headerBgPaint)
                c.drawRect(margin, headerStartY, pageWidth - margin, headerStartY + headerHeight, borderPaint)

                // Top-right "Datum vystavení" box + Page number
                val pageText = "Strana $pageNumber / $totalPages"
                c.drawText(
                    pageText,
                    pageWidth - margin - 8f - mutedPaint.measureText(pageText),
                    headerStartY + 11f,
                    mutedPaint
                )

                val issuedBoxW = 132f
                val issuedBoxH = 26f
                val issuedBoxLeft = pageWidth - margin - 8f - issuedBoxW
                val issuedBoxTop = headerStartY + 15f
                c.drawRoundRect(
                    RectF(issuedBoxLeft, issuedBoxTop, issuedBoxLeft + issuedBoxW, issuedBoxTop + issuedBoxH),
                    4f,
                    4f,
                    whiteFillPaint
                )
                c.drawRoundRect(
                    RectF(issuedBoxLeft, issuedBoxTop, issuedBoxLeft + issuedBoxW, issuedBoxTop + issuedBoxH),
                    4f,
                    4f,
                    borderPaint
                )
                c.drawText("DATUM VYSTAVENÍ", issuedBoxLeft + 6f, issuedBoxTop + 10f, mutedPaint)
                c.drawText(issuedDateTimeHod, issuedBoxLeft + 6f, issuedBoxTop + 21f, sectionPaint)

                // Logo or BDS badge
                if (logoBitmap != null && logoBitmap.width > 0 && logoBitmap.height > 0) {
                    val ratio = logoBitmap.height.toFloat() / logoBitmap.width.toFloat()
                    val scaledWidth = logoTargetHeight / ratio
                    val logoLeft = if (template.vzhled.isLogoCentered) {
                        (pageWidth - scaledWidth) / 2f
                    } else {
                        margin + 10f
                    }
                    val destRect = Rect(
                        logoLeft.toInt(),
                        hy.toInt(),
                        (logoLeft + scaledWidth).toInt(),
                        (hy + logoTargetHeight).toInt()
                    )
                    c.drawBitmap(logoBitmap, null, destRect, null)
                } else {
                    val badgeW = 36f
                    val badgeLeft = if (template.vzhled.isLogoCentered) {
                        (pageWidth - badgeW) / 2f
                    } else {
                        margin + 10f
                    }
                    c.drawRoundRect(
                        RectF(badgeLeft, hy, badgeLeft + badgeW, hy + 15f),
                        3f,
                        3f,
                        primaryFillPaint
                    )
                    c.drawText("BDS", badgeLeft + 7f, hy + 11f, badgeTextPaint)
                }
                hy += logoTargetHeight + 4f

                val eyebrowText = "BDS PORTÁL · EVIDENCE PŘÍSTUPOVÝCH ČIPŮ"
                val eyebrowX = if (template.vzhled.isLogoCentered) {
                    (pageWidth - eyebrowPaint.measureText(eyebrowText)) / 2f
                } else {
                    margin + 10f
                }
                c.drawText(eyebrowText, eyebrowX.coerceAtLeast(margin + 10f), hy + 8f, eyebrowPaint)
                hy += 11f

                val titleX = if (template.vzhled.isLogoCentered) {
                    (pageWidth - titlePaint.measureText(docTitle)) / 2f
                } else {
                    margin + 10f
                }
                c.drawText(docTitle, titleX.coerceAtLeast(margin + 10f), hy + 12f, titlePaint)
                hy += 16f

                if (template.hlavickaOrganizace.isNotBlank()) {
                    val orgText = template.hlavickaOrganizace
                    val xPos = if (template.vzhled.isLogoCentered) {
                        (pageWidth - subtitlePaint.measureText(orgText)) / 2f
                    } else {
                        margin + 10f
                    }
                    c.drawText(orgText, xPos.coerceAtLeast(margin + 10f), hy + 9f, subtitlePaint)
                    hy += 12f
                }

                // Compact identification strip inside repeating header
                c.drawLine(margin + 8f, hy, pageWidth - margin - 8f, hy, dividerPaint)
                val stripSummary =
                    "Vchod (č.p.): $cpDisplay  |  Prostor: $prostorDisplay  |  Uživatel: $uzivatelDisplay  |  Vystaveno: $dateStr"
                val safeStrip = TextUtils.ellipsize(
                    stripSummary,
                    boldBodyPaint,
                    pageWidth - margin * 2 - 20f,
                    TextUtils.TruncateAt.END
                ).toString()
                c.drawText(safeStrip, margin + 10f, hy + 12f, boldBodyPaint)

                c.drawLine(
                    margin,
                    headerStartY + headerHeight,
                    pageWidth - margin,
                    headerStartY + headerHeight,
                    headerLinePaint
                )

                // Footer on every page
                c.drawLine(margin, footerTopY, pageWidth - margin, footerTopY, dividerPaint)
                c.drawText(
                    "BDS PORTÁL · ${record.odeslanoZ} (bds-portal-b2278)",
                    margin,
                    footerTopY + 11f,
                    mutedPaint
                )
                val footerRight = "$prostorDisplay (č.p. $cpDisplay) • Strana $pageNumber / $totalPages"
                c.drawText(
                    footerRight,
                    pageWidth - margin - mutedPaint.measureText(footerRight),
                    footerTopY + 11f,
                    mutedPaint
                )
            }

            return headerStartY + headerHeight + 10f
        }

        // Column X offsets for 6-column unit chip tables (total width = 527pt from margin=34 to 561)
        val colSysIdX = margin + 4f       // width ~45
        val colCardX = margin + 52f       // width ~100
        val colOznaceniX = margin + 154f  // width ~92
        val colPlatnostX = margin + 248f  // width ~86
        val colStavX = margin + 336f      // width ~105
        val colPoznamkaX = margin + 443f  // width ~80

        fun drawUnitChipsHeader(yStart: Float): Float {
            val rowH = 15f
            canvas?.let { c ->
                c.drawRect(margin, yStart, pageWidth - margin, yStart + rowH, tableHeaderBgPaint)
                c.drawRect(margin, yStart, pageWidth - margin, yStart + rowH, dividerPaint)
                c.drawText("ID sys.", colSysIdX, yStart + 10.5f, sectionPaint)
                c.drawText("Číslo čipu (Wiegand)", colCardX, yStart + 10.5f, sectionPaint)
                c.drawText("Označení", colOznaceniX, yStart + 10.5f, sectionPaint)
                c.drawText("Platnost", colPlatnostX, yStart + 10.5f, sectionPaint)
                c.drawText("Stav / úkon", colStavX, yStart + 10.5f, sectionPaint)
                c.drawText("Poznámka", colPoznamkaX, yStart + 10.5f, sectionPaint)
            }
            return yStart + rowH
        }

        fun drawUnitChipsTableSection(
            sectionTitle: String,
            chips: List<CipDocument>,
            isActiveTable: Boolean,
            currentY: Float
        ): Float {
            var y = currentY
            if (y + 32f > maxContentY) {
                y = startNextPage()
            }
            canvas?.drawText(sectionTitle, margin, y + 9f, sectionPaint)
            y += 12f
            y = drawUnitChipsHeader(y)

            if (chips.isEmpty()) {
                val rowH = 15f
                canvas?.let { c ->
                    c.drawRect(margin, y, pageWidth - margin, y + rowH, dividerPaint)
                    val emptyMsg = if (isActiveTable) {
                        "Žádné aktivní čipy jednotky."
                    } else {
                        "Žádné deaktivované čipy jednotky."
                    }
                    c.drawText(emptyMsg, margin + 8f, y + 10.5f, mutedPaint)
                }
                y += rowH
            } else {
                chips.forEach { chip ->
                    val rowH = 15f
                    if (y + rowH > maxContentY) {
                        y = startNextPage()
                        canvas?.drawText("$sectionTitle (pokračování)", margin, y + 9f, sectionPaint)
                        y += 12f
                        y = drawUnitChipsHeader(y)
                    }
                    val affected = HandoverProtocolFormatter.isChipAffected(chip, resolved.affectedNormalizedSet)
                    val sysIdStr = if (chip.systemId > 0L) "#${chip.systemId}" else "—"
                    val designation = chip.puvodniOznaceni.ifBlank { if (isActiveTable) "—" else "deaktivován" }
                    val validity = HandoverProtocolFormatter.formatValidityRange(chip)
                    val note = chip.poznamka.ifBlank { "—" }

                    val statusText = if (isActiveTable) {
                        when {
                            affected && isPredani -> "Aktivní • Předávaný"
                            affected && !isPredani -> "Aktivní • Odebíraný"
                            else -> "Aktivní"
                        }
                    } else {
                        when {
                            affected && !isPredani -> "Deaktivován • Odebrán"
                            affected && isPredani -> "Deaktivován • Předán"
                            else -> "Deaktivován"
                        }
                    }
                    val statusPaint = when {
                        affected && isPredani -> activeStatusPaint
                        affected && !isPredani -> deactivatedStatusPaint
                        isActiveTable -> activeStatusPaint
                        else -> deactivatedStatusPaint
                    }

                    canvas?.let { c ->
                        if (affected) {
                            c.drawRect(
                                margin,
                                y,
                                pageWidth - margin,
                                y + rowH,
                                if (isActiveTable) activeRowBgPaint else deactivatedRowBgPaint
                            )
                        }
                        c.drawRect(margin, y, pageWidth - margin, y + rowH, dividerPaint)
                        c.drawText(sysIdStr, colSysIdX, y + 10.5f, mutedPaint)
                        c.drawText(chip.kartaCislo, colCardX, y + 10.5f, boldBodyPaint)
                        val safeOznaceni = TextUtils.ellipsize(designation, bodyPaint, 88f, TextUtils.TruncateAt.END).toString()
                        c.drawText(safeOznaceni, colOznaceniX, y + 10.5f, bodyPaint)
                        val safeValidity = TextUtils.ellipsize(validity, bodyPaint, 82f, TextUtils.TruncateAt.END).toString()
                        c.drawText(safeValidity, colPlatnostX, y + 10.5f, bodyPaint)
                        val safeStatus = TextUtils.ellipsize(statusText, statusPaint, 102f, TextUtils.TruncateAt.END).toString()
                        c.drawText(safeStatus, colStavX, y + 10.5f, statusPaint)
                        val safeNote = TextUtils.ellipsize(note, mutedPaint, 78f, TextUtils.TruncateAt.END).toString()
                        c.drawText(safeNote, colPoznamkaX, y + 10.5f, mutedPaint)
                    }
                    y += rowH
                }
            }
            return y + 8f
        }

        var y = startNextPage()

        val orderedKeys = template.orderedPrintSectionKeys()
        var idGridRendered = false

        for (sectionKey in orderedKeys) {
            when (sectionKey) {
                "dum", "prostor", "uzivatel", "datumACas" -> {
                    if (!idGridRendered) {
                        idGridRendered = true
                        if (y + 45f > maxContentY) y = startNextPage()
                        canvas?.drawText("IDENTIFIKAČNÍ ÚDAJE JEDNOTKY", margin, y + 9f, sectionPaint)
                        y += 12f
                        val metaPairs = listOf(
                            Triple(
                                "Pro dům / vchod:",
                                dumDisplay,
                                "Číslo bytu / jednotky:" to prostorWithBytDisplay
                            ),
                            Triple(
                                "Jméno vlastníka / uživatele:",
                                uzivatelWithEmailDisplay,
                                "Datum a čas vystavení:" to issuedDateTimeHod
                            )
                        )
                        val halfWidth = (pageWidth - margin * 2) / 2f
                        val labelOffset = 112f
                        val maxCellValueWidth = (halfWidth - labelOffset - 6f).coerceAtLeast(60f)
                        metaPairs.forEach { (leftLabel, leftVal, rightPair) ->
                            val rowH = 15f
                            canvas?.let { c ->
                                c.drawRect(margin, y, margin + halfWidth, y + rowH, dividerPaint)
                                c.drawRect(margin + halfWidth, y, pageWidth - margin, y + rowH, dividerPaint)
                                val safeLeftVal = TextUtils.ellipsize(
                                    leftVal,
                                    boldBodyPaint,
                                    maxCellValueWidth,
                                    TextUtils.TruncateAt.END
                                ).toString()
                                val safeRightVal = TextUtils.ellipsize(
                                    rightPair.second,
                                    boldBodyPaint,
                                    maxCellValueWidth,
                                    TextUtils.TruncateAt.END
                                ).toString()
                                c.drawText(leftLabel, margin + 5f, y + 10.5f, mutedPaint)
                                c.drawText(safeLeftVal, margin + labelOffset, y + 10.5f, boldBodyPaint)
                                c.drawText(rightPair.first, margin + halfWidth + 5f, y + 10.5f, mutedPaint)
                                c.drawText(safeRightVal, margin + halfWidth + labelOffset, y + 10.5f, boldBodyPaint)
                            }
                            y += rowH
                        }
                        y += 8f
                    }
                }

                "typUkonu" -> {
                    if (y + 32f > maxContentY) y = startNextPage()
                    canvas?.drawText("PŘEDMĚT ÚKONU", margin, y + 9f, sectionPaint)
                    y += 12f
                    val rowH = 18f
                    canvas?.let { c ->
                        c.drawRect(margin, y, pageWidth - margin, y + rowH, headerBgPaint)
                        c.drawRect(margin, y, pageWidth - margin, y + rowH, dividerPaint)
                        val predaniMark = if (isPredani) "[✓] Předání čipu" else "[ ] Předání čipu"
                        val vraceniMark = if (!isPredani) {
                            "[✓] Odebrání / deaktivace čipu"
                        } else {
                            "[ ] Odebrání / deaktivace čipu"
                        }
                        c.drawText(
                            predaniMark,
                            margin + 10f,
                            y + 12f,
                            if (isPredani) activeStatusPaint else mutedPaint
                        )
                        c.drawText(
                            vraceniMark,
                            margin + 180f,
                            y + 12f,
                            if (!isPredani) deactivatedStatusPaint else mutedPaint
                        )
                    }
                    y += rowH + 8f
                }

                "dotceneCipy" -> {
                    val prefix = if (isPredani) "Předávaný" else "Odebíraný"
                    val affectedText = if (resolved.affectedChipCodes.isEmpty()) {
                        "Nebyly vybrány žádné čipy"
                    } else {
                        resolved.affectedChipCodes.joinToString("   •   ") { "$prefix: $it" }
                    }
                    val affectedLayout = buildWrappedLayout(
                        affectedText,
                        contentWidth - 20,
                        if (isPredani) activeStatusPaint else deactivatedStatusPaint
                    )
                    val boxH = affectedLayout.height + 12f
                    val summaryRowH = 16f
                    if (y + 12f + boxH + summaryRowH + 12f > maxContentY) {
                        y = startNextPage()
                    }
                    canvas?.drawText(
                        "DOTČENÉ ČIPY V TOMTO ÚKONU (${resolved.affectedChipCodes.size} KS)",
                        margin,
                        y + 9f,
                        sectionPaint
                    )
                    y += 12f
                    canvas?.let { c ->
                        c.drawRect(margin, y, pageWidth - margin, y + boxH, headerBgPaint)
                        c.drawRect(margin, y, pageWidth - margin, y + boxH, borderPaint)
                        c.save()
                        c.translate(margin + 10f, y + 6f)
                        affectedLayout.draw(c)
                        c.restore()
                    }
                    y += boxH + 4f

                    // 3-column summary counts
                    val thirdW = (pageWidth - margin * 2) / 3f
                    canvas?.let { c ->
                        c.drawRect(margin, y, margin + thirdW, y + summaryRowH, headerBgPaint)
                        c.drawRect(margin, y, margin + thirdW, y + summaryRowH, dividerPaint)
                        c.drawText(
                            "Celkem čipů jednotky (${resolved.allUnitChips.size} ks)",
                            margin + 8f,
                            y + 11f,
                            boldBodyPaint
                        )

                        c.drawRect(margin + thirdW, y, margin + thirdW * 2, y + summaryRowH, activeRowBgPaint)
                        c.drawRect(margin + thirdW, y, margin + thirdW * 2, y + summaryRowH, dividerPaint)
                        c.drawText(
                            "Aktivní čipy (${resolved.activeChips.size} ks)",
                            margin + thirdW + 8f,
                            y + 11f,
                            activeStatusPaint
                        )

                        c.drawRect(margin + thirdW * 2, y, pageWidth - margin, y + summaryRowH, deactivatedRowBgPaint)
                        c.drawRect(margin + thirdW * 2, y, pageWidth - margin, y + summaryRowH, dividerPaint)
                        c.drawText(
                            "Deaktivované čipy (${resolved.deactivatedChips.size} ks)",
                            margin + thirdW * 2 + 8f,
                            y + 11f,
                            deactivatedStatusPaint
                        )
                    }
                    y += summaryRowH + 8f
                }

                "aktivniCipy" -> {
                    y = drawUnitChipsTableSection(
                        sectionTitle = "AKTIVNÍ ČIPY JEDNOTKY (${resolved.activeChips.size} KS)",
                        chips = resolved.activeChips,
                        isActiveTable = true,
                        currentY = y
                    )
                }

                "deaktivovaneCipy" -> {
                    y = drawUnitChipsTableSection(
                        sectionTitle = "DEAKTIVOVANÉ ČIPY JEDNOTKY (${resolved.deactivatedChips.size} KS)",
                        chips = resolved.deactivatedChips,
                        isActiveTable = false,
                        currentY = y
                    )
                }

                "poznamka" -> {
                    val hasNote = record.poznamka.isNotBlank()
                    val noteLayout = if (hasNote) {
                        buildWrappedLayout(record.poznamka, contentWidth - 16, bodyPaint)
                    } else {
                        null
                    }
                    val noteBoxH = if (noteLayout != null) noteLayout.height + 12f else 22f
                    val totalNoteH = 12f + noteBoxH + 8f
                    if (y + totalNoteH > maxContentY) {
                        y = startNextPage()
                    }
                    canvas?.drawText("POZNÁMKA K PŘEDÁNÍ / ODEBRÁNÍ ČIPU", margin, y + 9f, sectionPaint)
                    y += 12f
                    canvas?.let { c ->
                        c.drawRect(margin, y, pageWidth - margin, y + noteBoxH, headerBgPaint)
                        c.drawRect(margin, y, pageWidth - margin, y + noteBoxH, dividerPaint)
                        c.drawRect(margin, y, margin + 3f, y + noteBoxH, accentBarPaint)
                        if (noteLayout != null) {
                            c.save()
                            c.translate(margin + 10f, y + 6f)
                            noteLayout.draw(c)
                            c.restore()
                        } else {
                            c.drawLine(
                                margin + 10f,
                                y + noteBoxH - 6f,
                                pageWidth - margin - 10f,
                                y + noteBoxH - 6f,
                                dividerPaint
                            )
                        }
                    }
                    y += noteBoxH + 8f
                }

                "podpisy" -> {
                    val declLayout = buildWrappedLayout(formattedDeclaration, contentWidth - 16, bodyPaint)
                    val declBoxH = declLayout.height + 12f
                    val signaturesBlockH = 44f + 16f
                    val atomicBlockH = 12f + declBoxH + signaturesBlockH

                    if (y + atomicBlockH > maxContentY) {
                        y = startNextPage()
                    }

                    canvas?.drawText("PROHLÁŠENÍ A PODPISY", margin, y + 9f, sectionPaint)
                    y += 12f
                    canvas?.let { c ->
                        c.drawRect(margin, y, pageWidth - margin, y + declBoxH, headerBgPaint)
                        c.drawRect(margin, y, pageWidth - margin, y + declBoxH, dividerPaint)
                        c.drawRect(margin, y, margin + 3f, y + declBoxH, accentBarPaint)
                        c.save()
                        c.translate(margin + 10f, y + 6f)
                        declLayout.draw(c)
                        c.restore()
                    }
                    y += declBoxH + 14f

                    val sigLineWidth = 225f
                    val rightSigStart = pageWidth - margin - sigLineWidth
                    canvas?.let { c ->
                        c.drawText(
                            "Dne $dateOnlyStr v $timeOnlyStr hod.",
                            margin,
                            y + 8f,
                            bodyPaint
                        )
                        c.drawText(
                            "Potvrzuji převzetí / odevzdání:",
                            rightSigStart,
                            y + 8f,
                            bodyPaint
                        )
                    }
                    y += 28f

                    canvas?.let { c ->
                        c.drawLine(margin, y, margin + sigLineWidth, y, dividerPaint)
                        val leftLabel = "Podpis zástupce domu / správce"
                        val lx = margin + ((sigLineWidth - mutedPaint.measureText(leftLabel)) / 2f).coerceAtLeast(0f)
                        c.drawText(leftLabel, lx, y + 11f, mutedPaint)

                        c.drawLine(rightSigStart, y, pageWidth - margin, y, dividerPaint)
                        val receiverText = TextUtils.ellipsize(
                            "Podpis vlastníka / uživatele bytu ($uzivatelDisplay · $prostorDisplay)",
                            mutedPaint,
                            sigLineWidth,
                            TextUtils.TruncateAt.END
                        ).toString()
                        val rx = rightSigStart + ((sigLineWidth - mutedPaint.measureText(receiverText)) / 2f).coerceAtLeast(0f)
                        c.drawText(receiverText, rx, y + 11f, mutedPaint)
                    }
                    y += 18f
                }
            }
        }

        if (currentPage != null && document != null) {
            document.finishPage(currentPage)
        }
        return pageNumber
    }

    private fun pruneOldProtocolPdfs(dir: File, maxAgeMs: Long = 24L * 60L * 60L * 1000L) {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        dir.listFiles { file ->
            file.isFile &&
                file.name.startsWith("BDS_protokol_") &&
                file.name.endsWith(".pdf") &&
                file.lastModified() < cutoff
        }?.forEach { staleFile ->
            runCatching { staleFile.delete() }
        }
    }

    private fun buildWrappedLayout(
        text: String,
        width: Int,
        paint: TextPaint
    ): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(40))
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(1.4f, 1.1f)
        .build()

    private fun parseAndroidColor(hex: String, fallback: Int): Int =
        runCatching { Color.parseColor(hex) }.getOrDefault(fallback)
}
