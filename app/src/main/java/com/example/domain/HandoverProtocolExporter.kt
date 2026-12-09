package com.example.domain

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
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
        chipsById: Map<String, CipDocument>
    ): Result<Uri> = runCatching {
        val pdfFile = createPdfFile(context, record, template, chipsById)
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
        chipsById: Map<String, CipDocument>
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
            logoBitmap = logoBitmap,
            totalPages = 1
        )

        val document = PdfDocument()
        renderProtocolPdf(
            document = document,
            record = record,
            template = template,
            chipsById = chipsById,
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
        logoBitmap: Bitmap?,
        totalPages: Int
    ): Int {
        val primaryColor = parseAndroidColor(template.vzhled.primarniBarva, Color.rgb(15, 41, 74))
        val accentColor = parseAndroidColor(template.vzhled.akcentBarva, Color.rgb(29, 78, 216))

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
        val tableHeaderBgPaint = Paint().apply {
            color = Color.rgb(241, 245, 249)
            style = Paint.Style.FILL
        }
        val borderPaint = Paint().apply {
            color = primaryColor
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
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
        val accentPaint = Paint().apply {
            color = accentColor
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val titlePaint = Paint().apply {
            color = primaryColor
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val sectionPaint = Paint().apply {
            color = primaryColor
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val bodyPaint = TextPaint().apply {
            color = Color.rgb(15, 23, 42)
            textSize = 9.5f
            isAntiAlias = true
        }
        val boldBodyPaint = TextPaint().apply {
            color = Color.rgb(15, 23, 42)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val mutedPaint = TextPaint().apply {
            color = Color.rgb(71, 85, 105)
            textSize = 8.5f
            isAntiAlias = true
        }
        val activeStatusPaint = TextPaint().apply {
            color = Color.rgb(4, 120, 87)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val deactivatedStatusPaint = TextPaint().apply {
            color = Color.rgb(185, 28, 28)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }

        val dateStr = HandoverProtocolFormatter.formatTimestamp(record.sentAtMillis)
        val actionLabel = HandoverActionType.fromRaw(record.typUkonu).labelCs
        val docTitle = record.nazevProtokolu.ifBlank { template.nazev }
        val cpDisplay = record.cp.ifBlank { "—" }
        val prostorDisplay = record.prostor.ifBlank { "—" }
        val uzivatelDisplay = record.uzivatel.ifBlank { "—" }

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

            // Estimate header height first for background/border
            val logoTargetHeight = if (logoBitmap != null && logoBitmap.width > 0 && logoBitmap.height > 0) {
                val targetWidth = template.vzhled.logoSirkaPx.coerceIn(48, 180).toFloat()
                val ratio = logoBitmap.height.toFloat() / logoBitmap.width.toFloat()
                (targetWidth * ratio).coerceAtMost(38f)
            } else {
                0f
            }
            val orgHeight = if (template.hlavickaOrganizace.isNotBlank()) 13f else 0f
            val headerHeight = 8f +
                (if (logoTargetHeight > 0f) logoTargetHeight + 5f else 0f) +
                orgHeight +
                18f + // doc title
                18f   // identification summary strip

            if (c != null) {
                c.drawRect(margin, headerStartY, pageWidth - margin, headerStartY + headerHeight, headerBgPaint)
                c.drawRect(margin, headerStartY, pageWidth - margin, headerStartY + headerHeight, borderPaint)

                // Page number in top-right of repeating header
                val pageText = "Strana $pageNumber / $totalPages"
                c.drawText(
                    pageText,
                    pageWidth - margin - 8f - mutedPaint.measureText(pageText),
                    headerStartY + 13f,
                    mutedPaint
                )

                if (logoBitmap != null && logoTargetHeight > 0f) {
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
                    hy += logoTargetHeight + 5f
                }

                if (template.hlavickaOrganizace.isNotBlank()) {
                    val orgText = template.hlavickaOrganizace.uppercase()
                    val xPos = if (template.vzhled.isLogoCentered) {
                        (pageWidth - accentPaint.measureText(orgText)) / 2f
                    } else {
                        margin + 10f
                    }
                    c.drawText(orgText, xPos.coerceAtLeast(margin + 10f), hy + 8f, accentPaint)
                    hy += 13f
                }

                val titleX = if (template.vzhled.isLogoCentered) {
                    (pageWidth - titlePaint.measureText(docTitle)) / 2f
                } else {
                    margin + 10f
                }
                c.drawText(docTitle, titleX.coerceAtLeast(margin + 10f), hy + 12f, titlePaint)
                hy += 18f

                // Identification summary strip inside repeating header
                c.drawLine(margin + 8f, hy, pageWidth - margin - 8f, hy, dividerPaint)
                val rightSummary = "$actionLabel • $dateStr"
                val rightWidth = mutedPaint.measureText(rightSummary)
                val maxSummaryWidth = (pageWidth - margin * 2 - 28f - rightWidth).coerceAtLeast(100f)
                val idSummary = TextUtils.ellipsize(
                    "Vchod č.p. $cpDisplay • $prostorDisplay • $uzivatelDisplay",
                    boldBodyPaint,
                    maxSummaryWidth,
                    TextUtils.TruncateAt.END
                ).toString()
                c.drawText(idSummary, margin + 10f, hy + 12f, boldBodyPaint)
                c.drawText(
                    rightSummary,
                    pageWidth - margin - 10f - rightWidth,
                    hy + 12f,
                    mutedPaint
                )

                c.drawLine(
                    margin,
                    headerStartY + headerHeight,
                    pageWidth - margin,
                    headerStartY + headerHeight,
                    headerLinePaint
                )

                // Footer on every page
                c.drawLine(margin, footerTopY, pageWidth - margin, footerTopY, dividerPaint)
                c.drawText("BDS INFO čip • bds-portal-b2278 • ${record.odeslanoZ}", margin, footerTopY + 11f, mutedPaint)
                val footerRight = "$prostorDisplay (č.p. $cpDisplay) • Strana $pageNumber / $totalPages"
                c.drawText(
                    footerRight,
                    pageWidth - margin - mutedPaint.measureText(footerRight),
                    footerTopY + 11f,
                    mutedPaint
                )
            }

            return headerStartY + headerHeight + 12f
        }

        fun drawChipsHeader(yStart: Float): Float {
            val rowH = 16f
            canvas?.let { c ->
                c.drawRect(margin, yStart, pageWidth - margin, yStart + rowH, tableHeaderBgPaint)
                c.drawRect(margin, yStart, pageWidth - margin, yStart + rowH, dividerPaint)
                c.drawText("#", margin + 8f, yStart + 11.5f, sectionPaint)
                c.drawText("Číslo čipu", margin + 32f, yStart + 11.5f, sectionPaint)
                c.drawText("Označení / kategorie", margin + 170f, yStart + 11.5f, sectionPaint)
                c.drawText("Stav", pageWidth - margin - 82f, yStart + 11.5f, sectionPaint)
            }
            return yStart + rowH
        }

        var y = startNextPage()

        // 1. Compact 2-column identification section
        canvas?.drawText("IDENTIFIKAČNÍ ÚDAJE", margin, y + 9f, sectionPaint)
        y += 13f
        val metaPairs = listOf(
            Triple("Vchod (č.p.):", cpDisplay, "ID bytu:" to record.bytId.ifBlank { "—" }),
            Triple("Prostor / byt:", prostorDisplay, "Uživatel:" to uzivatelDisplay),
            Triple("E-mail:", record.emailPrijemce.ifBlank { "—" }, "Odesláno z:" to record.odeslanoZ)
        )
        val halfWidth = (pageWidth - margin * 2) / 2f
        val maxCellValueWidth = (halfWidth - 74f).coerceAtLeast(60f)
        metaPairs.forEach { (leftLabel, leftVal, rightPair) ->
            val rowH = 14f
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
                c.drawText(safeLeftVal, margin + 68f, y + 10.5f, boldBodyPaint)
                c.drawText(rightPair.first, margin + halfWidth + 5f, y + 10.5f, mutedPaint)
                c.drawText(safeRightVal, margin + halfWidth + 68f, y + 10.5f, boldBodyPaint)
            }
            y += rowH
        }
        y += 10f

        // 2. Chips table (all chips, paginated cleanly with repeating headers)
        canvas?.drawText("PŘEDANÉ / VRÁCENÉ ČIPY (${record.predaneCipy.size})", margin, y + 9f, sectionPaint)
        y += 13f
        y = drawChipsHeader(y)

        if (record.predaneCipy.isEmpty()) {
            val rowH = 16f
            canvas?.let { c ->
                c.drawRect(margin, y, pageWidth - margin, y + rowH, dividerPaint)
                c.drawText("Nebyly vybrány žádné čipy.", margin + 8f, y + 11.5f, mutedPaint)
            }
            y += rowH
        } else {
            record.predaneCipy.forEachIndexed { idx, chipId ->
                val rowH = 15.5f
                if (y + rowH > maxContentY) {
                    y = startNextPage()
                    canvas?.drawText("PŘEDANÉ / VRÁCENÉ ČIPY (pokračování)", margin, y + 9f, sectionPaint)
                    y += 13f
                    y = drawChipsHeader(y)
                }
                val chip = chipsById[chipId]
                val designation = chip?.puvodniOznaceni?.ifBlank { "—" } ?: "—"
                val category = chip?.resolvedKategorie?.labelCs ?: "—"
                val statusLabel = when {
                    chip == null -> "Nový / externí"
                    chip.aktivni -> "AKTIVNÍ"
                    else -> "DEAKTIVOVÁN"
                }
                val statusPaint = when {
                    chip == null -> mutedPaint
                    chip.aktivni -> activeStatusPaint
                    else -> deactivatedStatusPaint
                }
                canvas?.let { c ->
                    c.drawRect(margin, y, pageWidth - margin, y + rowH, dividerPaint)
                    c.drawText("${idx + 1}", margin + 8f, y + 11f, mutedPaint)
                    c.drawText(chipId, margin + 32f, y + 11f, boldBodyPaint)
                    val maxDescWidth = (pageWidth - margin - 88f) - (margin + 170f)
                    val descText = TextUtils.ellipsize(
                        "$designation ($category)",
                        bodyPaint,
                        maxDescWidth,
                        TextUtils.TruncateAt.END
                    ).toString()
                    c.drawText(descText, margin + 170f, y + 11f, bodyPaint)
                    c.drawText(statusLabel, pageWidth - margin - 82f, y + 11f, statusPaint)
                }
                y += rowH
            }
        }
        y += 10f

        // 3. Optional Note (avoid break inside)
        if (record.poznamka.isNotBlank()) {
            val noteLayout = buildWrappedLayout(record.poznamka, contentWidth - 16, bodyPaint)
            val noteBoxH = noteLayout.height + 12f
            val totalNoteH = 13f + noteBoxH + 10f
            if (y + totalNoteH > maxContentY) {
                y = startNextPage()
            }
            canvas?.drawText("POZNÁMKA", margin, y + 9f, sectionPaint)
            y += 13f
            canvas?.let { c ->
                c.drawRect(margin, y, pageWidth - margin, y + noteBoxH, headerBgPaint)
                c.drawRect(margin, y, pageWidth - margin, y + noteBoxH, dividerPaint)
                c.drawRect(margin, y, margin + 3f, y + noteBoxH, accentBarPaint)
                c.save()
                c.translate(margin + 10f, y + 6f)
                noteLayout.draw(c)
                c.restore()
            }
            y += noteBoxH + 10f
        }

        // 4. Atomic Declaration + Signatures block (always kept together on same page!)
        val declLayout = buildWrappedLayout(template.textProhlaseni, contentWidth - 16, bodyPaint)
        val declBoxH = declLayout.height + 12f
        val signaturesBlockH = 34f + 16f
        val atomicBlockH = 13f + declBoxH + signaturesBlockH

        if (y + atomicBlockH > maxContentY) {
            y = startNextPage()
        }

        canvas?.drawText("PROHLÁŠENÍ", margin, y + 9f, sectionPaint)
        y += 13f
        canvas?.let { c ->
            c.drawRect(margin, y, pageWidth - margin, y + declBoxH, headerBgPaint)
            c.drawRect(margin, y, pageWidth - margin, y + declBoxH, dividerPaint)
            c.drawRect(margin, y, margin + 3f, y + declBoxH, accentBarPaint)
            c.save()
            c.translate(margin + 10f, y + 6f)
            declLayout.draw(c)
            c.restore()
        }
        y += declBoxH + 34f

        val sigLineWidth = 195f
        canvas?.let { c ->
            c.drawLine(margin, y, margin + sigLineWidth, y, dividerPaint)
            c.drawText("Předal / Správce", margin + 52f, y + 12f, mutedPaint)

            val rightSigStart = pageWidth - margin - sigLineWidth
            c.drawLine(rightSigStart, y, pageWidth - margin, y, dividerPaint)
            val receiverText = TextUtils.ellipsize(
                "Převzal / Uživatel ($uzivatelDisplay)",
                mutedPaint,
                sigLineWidth,
                TextUtils.TruncateAt.END
            ).toString()
            val rx = rightSigStart + ((sigLineWidth - mutedPaint.measureText(receiverText)) / 2f).coerceAtLeast(0f)
            c.drawText(receiverText, rx, y + 12f, mutedPaint)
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
        .setLineSpacing(1.5f, 1.12f)
        .build()

    private fun parseAndroidColor(hex: String, fallback: Int): Int =
        runCatching { Color.parseColor(hex) }.getOrDefault(fallback)
}
