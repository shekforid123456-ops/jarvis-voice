package com.example.actions

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import org.w3c.dom.Element
import org.w3c.dom.Node

enum class DocumentExportFormat(
    val extension: String,
    val mimeType: String,
    val displayBn: String,
    val displayEn: String
) {
    PDF(
        extension = "pdf",
        mimeType = "application/pdf",
        displayBn = "PDF ডকুমেন্ট",
        displayEn = "PDF Document"
    ),
    WORD(
        extension = "docx",
        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        displayBn = "Microsoft Word (.docx)",
        displayEn = "Microsoft Word (.docx)"
    ),
    EXCEL(
        extension = "xlsx",
        mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        displayBn = "Microsoft Excel (.xlsx)",
        displayEn = "Microsoft Excel (.xlsx)"
    )
}

data class ExportedDocumentResult(
    val format: DocumentExportFormat,
    val fileName: String,
    val internalFilePath: String,
    val publicSaved: Boolean
)

sealed class AttachedDocumentPayload {
    abstract val fileName: String

    data class Image(
        val bitmap: Bitmap,
        override val fileName: String
    ) : AttachedDocumentPayload()

    data class Pdf(
        val bytes: ByteArray,
        override val fileName: String
    ) : AttachedDocumentPayload()

    data class ExtractedText(
        val text: String,
        override val fileName: String,
        val mimeType: String
    ) : AttachedDocumentPayload()
}

data class DocxDesignOptions(
    val pageBgHex: String = "FAF7EE",
    val accentHex: String = "1E3A8A",
    val bannerFillHex: String = "E8EFFB",
    val borderStyle: String = "double",
    val fontFamily: String = "Times New Roman",
    val bodyItalic: Boolean = false
) {
    fun normalized(): DocxDesignOptions {
        val bg = sanitizeLightBgHex(pageBgHex, "FAF7EE")
        val accent = sanitizeDarkAccentHex(accentHex, "1E3A8A")
        val banner = sanitizeLightBgHex(bannerFillHex, deriveBannerTint(accent))
        val border = when (borderStyle.trim().lowercase(Locale.US)) {
            "single" -> "single"
            "none" -> "none"
            else -> "double"
        }
        val cleanFont = sanitizeFontFamily(fontFamily)
        return DocxDesignOptions(bg, accent, banner, border, cleanFont, bodyItalic)
    }

    companion object {
        fun forDocumentTheme(
            theme: String?,
            bgHex: String? = null,
            accentHex: String? = null,
            fontFamily: String? = null,
            bodyItalic: Boolean = false
        ): DocxDesignOptions {
            val normalizedTheme = theme?.trim()?.uppercase(Locale.US).orEmpty()
            val defaultBg = when (normalizedTheme) {
                "CERTIFICATE" -> "FCF7EA"
                "OFFICIAL_LETTER" -> "F8FAFC"
                "INVOICE_TABLE" -> "F8FAFC"
                "FORM" -> "F9FAFB"
                else -> "FAF8F3"
            }
            val defaultAccent = when (normalizedTheme) {
                "CERTIFICATE" -> "1E3A8A"
                "OFFICIAL_LETTER" -> "0F766E"
                "INVOICE_TABLE" -> "0E7490"
                "FORM" -> "334155"
                else -> "1E3A8A"
            }
            val defaultBorder = when (normalizedTheme) {
                "CERTIFICATE", "OFFICIAL_LETTER" -> "double"
                else -> "single"
            }
            val defaultFont = when (normalizedTheme) {
                "CERTIFICATE" -> "Georgia"
                "OFFICIAL_LETTER" -> "Times New Roman"
                "INVOICE_TABLE", "FORM" -> "Arial"
                else -> "Calibri"
            }
            val cleanBg = sanitizeLightBgHex(bgHex, defaultBg)
            val cleanAccent = sanitizeDarkAccentHex(accentHex, defaultAccent)
            val resolvedFont = sanitizeFontFamily(fontFamily?.takeIf { it.isNotBlank() } ?: defaultFont)
            return DocxDesignOptions(
                pageBgHex = cleanBg,
                accentHex = cleanAccent,
                bannerFillHex = deriveBannerTint(cleanAccent),
                borderStyle = defaultBorder,
                fontFamily = resolvedFont,
                bodyItalic = bodyItalic
            )
        }

        fun sanitizeFontFamily(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return "Calibri"
            val lower = trimmed.lowercase(Locale.US)
            return when {
                lower.contains("nikosh") -> "Nikosh"
                lower.contains("kalpurush") -> "Kalpurush"
                lower.contains("solaiman") -> "SolaimanLipi"
                lower.contains("sutonny") || lower.contains("bijoy") -> "SutonnyMJ"
                lower.contains("siyam") -> "Siyam Rupali"
                lower.contains("adorsho") -> "AdorshoLipi"
                lower.contains("noto serif") -> "Noto Serif Bengali"
                lower.contains("hind") -> "Hind Siliguri"
                lower.contains("noto") || lower.contains("bengali") -> "Noto Sans Bengali"
                lower.contains("playfair") -> "Playfair Display"
                lower.contains("eb garamond") || lower == "garamond" -> "EB Garamond"
                lower.contains("times") || lower.contains("tinos") -> "Times New Roman"
                lower.contains("georgia") -> "Georgia"
                lower.contains("palatino") || lower.contains("book") -> "Palatino Linotype"
                lower.contains("serif") && !lower.contains("sans") -> "Times New Roman"
                lower.contains("courier") || lower.contains("mono") || lower.contains("consolas") -> "Courier New"
                lower.contains("arial") || lower.contains("arimo") || lower.contains("helvetica") -> "Arial"
                lower.contains("verdana") || lower.contains("tahoma") -> "Verdana"
                lower.contains("cambria") -> "Cambria"
                trimmed.matches(Regex("^[A-Za-z0-9\\s-]{2,40}$")) -> trimmed
                else -> "Calibri"
            }
        }

        private fun parseHexRgb(raw: String?): Triple<Int, Int, Int>? {
            val cleaned = raw?.trim()?.removePrefix("#")?.uppercase(Locale.US).orEmpty()
            if (!cleaned.matches(Regex("^[0-9A-F]{6}$"))) return null
            val r = cleaned.substring(0, 2).toInt(16)
            val g = cleaned.substring(2, 4).toInt(16)
            val b = cleaned.substring(4, 6).toInt(16)
            return Triple(r, g, b)
        }

        private fun sanitizeLightBgHex(raw: String?, fallback: String): String {
            val rgb = parseHexRgb(raw) ?: return fallback
            val lum = (0.299 * rgb.first + 0.587 * rgb.second + 0.114 * rgb.third)
            if (lum >= 225.0) {
                return "%02X%02X%02X".format(rgb.first, rgb.second, rgb.third)
            }
            val blend = 0.88
            val lr = (rgb.first * (1.0 - blend) + 255.0 * blend).toInt().coerceIn(228, 253)
            val lg = (rgb.second * (1.0 - blend) + 255.0 * blend).toInt().coerceIn(228, 253)
            val lb = (rgb.third * (1.0 - blend) + 255.0 * blend).toInt().coerceIn(228, 253)
            return "%02X%02X%02X".format(lr, lg, lb)
        }

        private fun sanitizeDarkAccentHex(raw: String?, fallback: String): String {
            val rgb = parseHexRgb(raw) ?: return fallback
            val lum = (0.299 * rgb.first + 0.587 * rgb.second + 0.114 * rgb.third)
            return if (lum <= 155.0) {
                "%02X%02X%02X".format(rgb.first, rgb.second, rgb.third)
            } else {
                fallback
            }
        }

        private fun deriveBannerTint(accentHex: String): String {
            val rgb = parseHexRgb(accentHex) ?: return "E8EFFB"
            val blend = 0.86
            val lr = (rgb.first * (1.0 - blend) + 255.0 * blend).toInt().coerceIn(218, 248)
            val lg = (rgb.second * (1.0 - blend) + 255.0 * blend).toInt().coerceIn(218, 248)
            val lb = (rgb.third * (1.0 - blend) + 255.0 * blend).toInt().coerceIn(218, 248)
            return "%02X%02X%02X".format(lr, lg, lb)
        }
    }
}

object DocumentExportHelper {

    private const val TAG = "DocumentExportHelper"
    private const val MAX_INLINE_PDF_BYTES = 12 * 1024 * 1024
    private const val MAX_EXTRACTED_CHARS = 28_000

    fun saveEditedImageToInternal(context: Context, bitmap: Bitmap): String {
        val dir = File(context.filesDir, "edited_docs").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val outFile = File(dir, "jarvis_paper_$stamp.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        return outFile.absolutePath
    }

    fun saveImageToGallery(context: Context, imagePath: String): Boolean {
        val source = File(imagePath)
        if (!source.exists()) return false
        return runCatching {
            val fileName = "Jarvis_Paper_${SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())}.png"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/JarvisVoice")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                resolver.openOutputStream(uri)?.use { out ->
                    source.inputStream().use { input -> input.copyTo(out) }
                } ?: return false
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val targetDir = File(pictures, "JarvisVoice").apply { mkdirs() }
                val targetFile = File(targetDir, fileName)
                source.copyTo(targetFile, overwrite = true)
                true
            }
        }.getOrDefault(false)
    }

    fun exportDocument(
        context: Context,
        format: DocumentExportFormat,
        title: String,
        bodyText: String,
        tableRows: List<List<String>> = emptyList(),
        imagePath: String? = null,
        designOptions: DocxDesignOptions = DocxDesignOptions()
    ): ExportedDocumentResult {
        val cleanTitle = title.trim().ifBlank { "Jarvis Document" }
        val safeBase = sanitizeFileName(cleanTitle).ifBlank { "Jarvis_Document" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val fileName = "${safeBase}_$stamp.${format.extension}"

        val outDir = File(context.filesDir, "exported_docs").apply { mkdirs() }
        val outFile = File(outDir, fileName)

        val fileBytes: ByteArray = when (format) {
            DocumentExportFormat.PDF -> buildPdfBytes(context, cleanTitle, bodyText, imagePath, designOptions)
            DocumentExportFormat.WORD -> {
                var pngBytes: ByteArray? = null
                var imgW = 520
                var imgH = 360
                if (!imagePath.isNullOrBlank() && File(imagePath).exists()) {
                    val bmp = BitmapFactory.decodeFile(imagePath)
                    if (bmp != null) {
                        imgW = bmp.width.coerceAtLeast(1)
                        imgH = bmp.height.coerceAtLeast(1)
                        val baos = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.PNG, 95, baos)
                        pngBytes = baos.toByteArray()
                        bmp.recycle()
                    }
                }
                buildDocxBytes(
                    title = cleanTitle,
                    bodyText = bodyText,
                    pngImageBytes = pngBytes,
                    imageWidthPx = imgW,
                    imageHeightPx = imgH,
                    tableRows = tableRows,
                    designOptions = designOptions
                )
            }
            DocumentExportFormat.EXCEL -> {
                val rows = tableRows.ifEmpty { parseTextToRows(cleanTitle, bodyText) }
                buildXlsxBytes(cleanTitle, rows)
            }
        }

        FileOutputStream(outFile).use { it.write(fileBytes) }
        val publicSaved = saveBytesToDownloads(context, fileName, format.mimeType, fileBytes)

        return ExportedDocumentResult(
            format = format,
            fileName = fileName,
            internalFilePath = outFile.absolutePath,
            publicSaved = publicSaved
        )
    }

    private fun saveBytesToDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/JarvisVoice")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                } ?: return false
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    fun openDocumentFile(context: Context, internalFilePath: String, mimeType: String): Boolean {
        val file = File(internalFilePath)
        if (!file.exists()) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val pm = context.packageManager
            val specificIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (pm.queryIntentActivities(specificIntent, 0).isNotEmpty()) {
                context.startActivity(Intent.createChooser(specificIntent, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            }
            val genericIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (pm.queryIntentActivities(genericIntent, 0).isNotEmpty()) {
                context.startActivity(Intent.createChooser(genericIntent, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            }
            false
        }.getOrDefault(false)
    }

    fun shareFile(context: Context, internalFilePath: String, mimeType: String): Boolean {
        val file = File(internalFilePath)
        if (!file.exists()) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    private fun buildPdfBytes(
        context: Context,
        title: String,
        bodyText: String,
        imagePath: String?,
        designOptions: DocxDesignOptions = DocxDesignOptions()
    ): ByteArray {
        val design = designOptions.normalized()
        val pageWidth = 595
        val pageHeight = 842
        val marginH = 44
        val marginV = 46
        val contentWidth = pageWidth - marginH * 2

        val bgColorInt = runCatching { Color.parseColor("#${design.pageBgHex}") }.getOrElse { Color.WHITE }
        val accentColorInt = runCatching { Color.parseColor("#${design.accentHex}") }.getOrElse { Color.parseColor("#1E3A8A") }
        val bannerBgInt = runCatching { Color.parseColor("#${design.bannerFillHex}") }.getOrElse { Color.parseColor("#E8EFFB") }

        val document = PdfDocument()
        var pageNumber = 1
        var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
        var page = document.startPage(pageInfo)
        var canvas = page.canvas
        var cursorY = marginV.toFloat()

        fun drawPageChrome(targetCanvas: Canvas) {
            val bgPaint = Paint().apply {
                color = bgColorInt
                style = Paint.Style.FILL
            }
            targetCanvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), bgPaint)
            if (design.borderStyle != "none") {
                val borderPaint = Paint().apply {
                    color = accentColorInt
                    style = Paint.Style.STROKE
                    strokeWidth = 1.6f
                }
                targetCanvas.drawRect(22f, 22f, pageWidth - 22f, pageHeight - 22f, borderPaint)
                if (design.borderStyle == "double") {
                    borderPaint.strokeWidth = 0.8f
                    targetCanvas.drawRect(26f, 26f, pageWidth - 26f, pageHeight - 26f, borderPaint)
                }
            }
        }

        drawPageChrome(canvas)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColorInt
            textSize = 17f
            typeface = DocumentFontCatalog.resolvePdfTypeface(context, design.fontFamily, bold = true, sampleText = title)
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 9.5f
            typeface = DocumentFontCatalog.resolvePdfTypeface(context, design.fontFamily)
        }
        val dividerPaint = Paint().apply {
            color = accentColorInt
            alpha = 110
            strokeWidth = 1.2f
        }

        val rawLines = bodyText.replace("\r\n", "\n").lines()
        val firstNonBlank = rawLines.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val skipRedundantTitle = firstNonBlank.startsWith("[BANNER]") ||
            firstNonBlank.startsWith("[CENTER]") ||
            firstNonBlank.startsWith("# ") ||
            firstNonBlank.equals(title.trim(), ignoreCase = true)

        if (!skipRedundantTitle && title.isNotBlank()) {
            val titleLayout = StaticLayout.Builder.obtain(title, 0, title.length, titlePaint, contentWidth - 20)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .build()
            val bannerH = titleLayout.height + 20f
            val bannerPaint = Paint().apply { color = bannerBgInt; style = Paint.Style.FILL }
            val bannerBorder = Paint().apply { color = accentColorInt; style = Paint.Style.STROKE; strokeWidth = 1.2f }
            canvas.drawRect(marginH.toFloat(), cursorY, (pageWidth - marginH).toFloat(), cursorY + bannerH, bannerPaint)
            canvas.drawRect(marginH.toFloat(), cursorY, (pageWidth - marginH).toFloat(), cursorY + bannerH, bannerBorder)
            canvas.save()
            canvas.translate(marginH + 10f, cursorY + 10f)
            titleLayout.draw(canvas)
            canvas.restore()
            cursorY += bannerH + 10f
        }

        val timestamp = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        canvas.drawText("Jarvis Voice • $timestamp", marginH.toFloat(), cursorY + 9f, subtitlePaint)
        cursorY += 16f
        canvas.drawLine(marginH.toFloat(), cursorY, (pageWidth - marginH).toFloat(), cursorY, dividerPaint)
        cursorY += 14f

        fun newPage() {
            document.finishPage(page)
            pageNumber++
            pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            page = document.startPage(pageInfo)
            canvas = page.canvas
            drawPageChrome(canvas)
            cursorY = marginV.toFloat()
        }

        if (!imagePath.isNullOrBlank() && File(imagePath).exists()) {
            val bmp = BitmapFactory.decodeFile(imagePath)
            if (bmp != null) {
                val maxImgHeight = 290f
                val scale = minOf(contentWidth.toFloat() / bmp.width.coerceAtLeast(1), maxImgHeight / bmp.height.coerceAtLeast(1))
                val drawW = (bmp.width * scale).toInt().coerceAtLeast(1)
                val drawH = (bmp.height * scale).toInt().coerceAtLeast(1)
                if (cursorY + drawH > pageHeight - marginV) {
                    newPage()
                }
                val destRect = Rect(marginH, cursorY.toInt(), marginH + drawW, cursorY.toInt() + drawH)
                canvas.drawBitmap(bmp, null, destRect, null)
                bmp.recycle()
                cursorY += drawH + 16f
            }
        }

        for (rawLine in rawLines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                cursorY += 8f
                if (cursorY > pageHeight - marginV) newPage()
                continue
            }
            if (trimmed == "---" || trimmed == "===") {
                if (cursorY + 12f > pageHeight - marginV) newPage()
                canvas.drawLine(marginH.toFloat(), cursorY + 4f, (pageWidth - marginH).toFloat(), cursorY + 4f, dividerPaint)
                cursorY += 12f
                continue
            }

            if (trimmed.startsWith("[SPLIT]")) {
                val splitParts = trimmed.removePrefix("[SPLIT]").trim().split("||", limit = 2)
                val left = splitParts.getOrNull(0)?.trim().orEmpty()
                val right = splitParts.getOrNull(1)?.trim().orEmpty()
                val halfW = (contentWidth / 2) - 6
                val splitPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1E293B")
                    textSize = 10.5f
                    typeface = DocumentFontCatalog.resolvePdfTypeface(context, design.fontFamily, sampleText = left + right)
                }
                val lLayout = StaticLayout.Builder.obtain(left, 0, left.length, splitPaint, halfW).build()
                val rLayout = StaticLayout.Builder.obtain(right, 0, right.length, splitPaint, halfW)
                    .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
                    .build()
                val blockH = maxOf(lLayout.height, rLayout.height).toFloat()
                if (cursorY + blockH > pageHeight - marginV) newPage()
                canvas.save()
                canvas.translate(marginH.toFloat(), cursorY)
                lLayout.draw(canvas)
                canvas.restore()
                canvas.save()
                canvas.translate((marginH + halfW + 12).toFloat(), cursorY)
                rLayout.draw(canvas)
                canvas.restore()
                cursorY += blockH + 6f
                continue
            }

            val isBanner = trimmed.startsWith("[BANNER]")
            val isCenter = trimmed.startsWith("[CENTER]")
            val isRight = trimmed.startsWith("[RIGHT]")
            val isItalic = trimmed.startsWith("[ITALIC]") || design.bodyItalic
            val isHeading = trimmed.startsWith("## ") || trimmed.startsWith("# ")
            val displayLine = trimmed
                .removePrefix("[BANNER]")
                .removePrefix("[CENTER]")
                .removePrefix("[RIGHT]")
                .removePrefix("[ITALIC]")
                .removePrefix("## ")
                .removePrefix("# ")
                .replace("||", "  |  ")
                .trim()

            if (displayLine.isEmpty()) continue

            val linePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isBanner || isCenter || isHeading) accentColorInt else Color.parseColor("#0F172A")
                textSize = when {
                    isBanner -> 14.5f
                    isCenter -> 13f
                    isHeading -> 12.8f
                    else -> 11.4f
                }
                typeface = DocumentFontCatalog.resolvePdfTypeface(
                    context = context,
                    fontFamily = design.fontFamily,
                    bold = (isBanner || isCenter || isHeading || isRight),
                    italic = isItalic,
                    sampleText = displayLine
                )
            }
            val align = when {
                isBanner || isCenter -> Layout.Alignment.ALIGN_CENTER
                isRight -> Layout.Alignment.ALIGN_OPPOSITE
                else -> Layout.Alignment.ALIGN_NORMAL
            }
            val layoutWidth = if (isBanner) contentWidth - 16 else contentWidth
            val lineLayout = StaticLayout.Builder.obtain(displayLine, 0, displayLine.length, linePaint, layoutWidth)
                .setAlignment(align)
                .setLineSpacing(2.5f, 1.12f)
                .build()

            if (isBanner) {
                val boxH = lineLayout.height + 16f
                if (cursorY + boxH > pageHeight - marginV) newPage()
                val bannerPaint = Paint().apply { color = bannerBgInt; style = Paint.Style.FILL }
                val bannerBorder = Paint().apply { color = accentColorInt; style = Paint.Style.STROKE; strokeWidth = 1.2f }
                canvas.drawRect(marginH.toFloat(), cursorY, (pageWidth - marginH).toFloat(), cursorY + boxH, bannerPaint)
                canvas.drawRect(marginH.toFloat(), cursorY, (pageWidth - marginH).toFloat(), cursorY + boxH, bannerBorder)
                canvas.save()
                canvas.translate(marginH + 8f, cursorY + 8f)
                lineLayout.draw(canvas)
                canvas.restore()
                cursorY += boxH + 8f
            } else {
                for (lineIdx in 0 until lineLayout.lineCount) {
                    val top = lineLayout.getLineTop(lineIdx)
                    val bottom = lineLayout.getLineBottom(lineIdx)
                    val lineH = (bottom - top).toFloat()
                    if (cursorY + lineH > pageHeight - marginV) {
                        newPage()
                    }
                    val start = lineLayout.getLineStart(lineIdx)
                    val end = lineLayout.getLineEnd(lineIdx)
                    val sub = displayLine.substring(start, end).trimEnd('\n')
                    val baseline = (lineLayout.getLineBaseline(lineIdx) - top).toFloat()
                    val x = when (align) {
                        Layout.Alignment.ALIGN_CENTER -> marginH + ((contentWidth - linePaint.measureText(sub)) / 2f).coerceAtLeast(0f)
                        Layout.Alignment.ALIGN_OPPOSITE -> (pageWidth - marginH - linePaint.measureText(sub)).coerceAtLeast(marginH.toFloat())
                        else -> marginH.toFloat()
                    }
                    canvas.drawText(sub, x, cursorY + baseline, linePaint)
                    cursorY += lineH
                }
                cursorY += 4f
            }
        }

        document.finishPage(page)
        val out = ByteArrayOutputStream()
        document.writeTo(out)
        document.close()
        return out.toByteArray()
    }

    fun buildDocxBytes(
        title: String,
        bodyText: String,
        pngImageBytes: ByteArray? = null,
        imageWidthPx: Int = 520,
        imageHeightPx: Int = 360,
        tableRows: List<List<String>> = emptyList(),
        designOptions: DocxDesignOptions = DocxDesignOptions()
    ): ByteArray {
        val design = designOptions.normalized()
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            val hasImage = pngImageBytes != null && pngImageBytes.isNotEmpty()

            val contentTypes = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
                append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
                append("""<Default Extension="xml" ContentType="application/xml"/>""")
                if (hasImage) {
                    append("""<Default Extension="png" ContentType="image/png"/>""")
                }
                append("""<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.main+xml"/>""")
                append("""<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""")
                append("""<Override PartName="/word/settings.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.settings+xml"/>""")
                append("""<Override PartName="/word/fontTable.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.fontTable+xml"/>""")
                append("""<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""")
                append("""<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>""")
                append("""</Types>""")
            }
            writeZipEntry(zip, "[Content_Types].xml", contentTypes.toByteArray(Charsets.UTF_8))

            val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>""" +
                """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>""" +
                """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>""" +
                """</Relationships>"""
            writeZipEntry(zip, "_rels/.rels", rootRels.toByteArray(Charsets.UTF_8))

            val isoTimestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
            val corePropsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">""" +
                """<dc:title>${escapeXml(title.trim().ifBlank { "Document" })}</dc:title>""" +
                """<dc:creator>Jarvis Voice</dc:creator>""" +
                """<cp:lastModifiedBy>Jarvis Voice</cp:lastModifiedBy>""" +
                """<dcterms:created xsi:type="dcterms:W3CDTF">$isoTimestamp</dcterms:created>""" +
                """<dcterms:modified xsi:type="dcterms:W3CDTF">$isoTimestamp</dcterms:modified>""" +
                """</cp:coreProperties>"""
            writeZipEntry(zip, "docProps/core.xml", corePropsXml.toByteArray(Charsets.UTF_8))

            val appPropsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties">""" +
                """<Application>Jarvis Voice</Application>""" +
                """</Properties>"""
            writeZipEntry(zip, "docProps/app.xml", appPropsXml.toByteArray(Charsets.UTF_8))

            val docRels = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
                append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
                append("""<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/settings" Target="settings.xml"/>""")
                append("""<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/fontTable" Target="fontTable.xml"/>""")
                if (hasImage) {
                    append("""<Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/image1.png"/>""")
                }
                append("""</Relationships>""")
            }
            writeZipEntry(zip, "word/_rels/document.xml.rels", docRels.toByteArray(Charsets.UTF_8))

            val settingsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<w:settings xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
                """<w:displayBackgroundShape/>""" +
                """<w:defaultTabStop w:val="720"/>""" +
                """</w:settings>"""
            writeZipEntry(zip, "word/settings.xml", settingsXml.toByteArray(Charsets.UTF_8))

            val escapedFont = escapeXml(design.fontFamily)
            val csFontName = DocumentFontCatalog.resolveCsFontForWord(design.fontFamily)
            val escapedCsFont = escapeXml(csFontName)
            val registeredFonts = (listOf(design.fontFamily, csFontName) + DocumentFontCatalog.supportedWordFontNames)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            val fontTableXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<w:fonts xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""")
                registeredFonts.forEach { fName ->
                    val familyAttr = when {
                        fName.contains("Serif", ignoreCase = true) ||
                            fName.contains("Times", ignoreCase = true) ||
                            fName.contains("Georgia", ignoreCase = true) ||
                            fName.contains("Garamond", ignoreCase = true) ||
                            fName.contains("Palatino", ignoreCase = true) ||
                            fName.contains("Playfair", ignoreCase = true) -> "roman"
                        fName.contains("Courier", ignoreCase = true) -> "modern"
                        else -> "swiss"
                    }
                    append("""<w:font w:name="${escapeXml(fName)}"><w:charset w:val="00"/><w:family w:val="$familyAttr"/><w:pitch w:val="variable"/></w:font>""")
                }
                append("""</w:fonts>""")
            }
            writeZipEntry(zip, "word/fontTable.xml", fontTableXml.toByteArray(Charsets.UTF_8))

            val rFontsXml = """<w:rFonts w:ascii="$escapedFont" w:hAnsi="$escapedFont" w:cs="$escapedCsFont"/>"""
            val bodyItalicXml = if (design.bodyItalic) "<w:i/><w:iCs/>" else ""

            val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
                """<w:docDefaults><w:rPrDefault><w:rPr>$rFontsXml<w:color w:val="1E293B"/><w:sz w:val="22"/><w:szCs w:val="22"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after="100" w:line="276" w:lineRule="auto"/></w:pPr></w:pPrDefault></w:docDefaults>""" +
                """<w:style w:type="paragraph" w:default="1" w:styleId="Normal">""" +
                """<w:name w:val="Normal"/>""" +
                """<w:qFormat/>""" +
                """<w:rPr>$rFontsXml<w:color w:val="1E293B"/><w:sz w:val="22"/><w:szCs w:val="22"/></w:rPr>""" +
                """</w:style>""" +
                """<w:style w:type="paragraph" w:styleId="Title">""" +
                """<w:name w:val="Title"/>""" +
                """<w:basedOn w:val="Normal"/>""" +
                """<w:qFormat/>""" +
                """<w:rPr>$rFontsXml<w:b/><w:color w:val="${design.accentHex}"/><w:sz w:val="30"/><w:szCs w:val="30"/></w:rPr>""" +
                """</w:style>""" +
                """<w:style w:type="paragraph" w:styleId="Heading2">""" +
                """<w:name w:val="heading 2"/>""" +
                """<w:basedOn w:val="Normal"/>""" +
                """<w:qFormat/>""" +
                """<w:rPr>$rFontsXml<w:b/><w:color w:val="${design.accentHex}"/><w:sz w:val="25"/><w:szCs w:val="25"/></w:rPr>""" +
                """</w:style>""" +
                """</w:styles>"""
            writeZipEntry(zip, "word/styles.xml", stylesXml.toByteArray(Charsets.UTF_8))

            if (hasImage && pngImageBytes != null) {
                writeZipEntry(zip, "word/media/image1.png", pngImageBytes)
            }

            val maxEmuW = 5400000L
            val ratio = imageHeightPx.toDouble() / imageWidthPx.coerceAtLeast(1).toDouble()
            val emuW = minOf(maxEmuW, imageWidthPx.coerceAtLeast(1) * 9525L)
            val emuH = (emuW * ratio).toLong().coerceAtLeast(914400L)

            val lines = bodyText.replace("\r\n", "\n").lines()
            val firstNonBlank = lines.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            val cleanTitle = title.trim()
            val skipRedundantTitle = firstNonBlank.startsWith("[BANNER]") ||
                firstNonBlank.startsWith("[CENTER]") ||
                firstNonBlank.startsWith("# ") ||
                firstNonBlank.equals(cleanTitle, ignoreCase = true)

            val pShd = """<w:shd w:val="clear" w:color="auto" w:fill="${design.pageBgHex}"/>"""

            val documentXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """)
                append("""xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """)
                append("""xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """)
                append("""xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """)
                append("""xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">""")
                append("""<w:background w:color="${design.pageBgHex}"/>""")
                append("""<w:body>""")

                if (!skipRedundantTitle && cleanTitle.isNotBlank()) {
                    appendDocxBannerBox(this, cleanTitle, design)
                }

                if (hasImage) {
                    append(
                        """<w:p><w:pPr>$pShd<w:spacing w:after="120"/></w:pPr><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0">
                        |<wp:extent cx="$emuW" cy="$emuH"/>
                        |<wp:docPr id="1" name="Document Image"/>
                        |<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
                        |<pic:pic>
                        |<pic:nvPicPr><pic:cNvPr id="1" name="image1.png"/><pic:cNvPicPr/></pic:nvPicPr>
                        |<pic:blipFill><a:blip r:embed="rId4"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>
                        |<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$emuW" cy="$emuH"/></a:xfrm>
                        |<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>
                        |</pic:pic></a:graphicData></a:graphic>
                        |</wp:inline></w:drawing></w:r></w:p>""".trimMargin().replace("\n", "")
                    )
                }

                var i = 0
                var emittedInlineTable = false
                while (i < lines.size) {
                    val trimmed = lines[i].trim()
                    if (trimmed.contains("|") &&
                        !trimmed.startsWith("[SPLIT]") &&
                        !trimmed.contains("||") &&
                        trimmed.split("|").size >= 2
                    ) {
                        val tableBlock = mutableListOf<List<String>>()
                        while (i < lines.size) {
                            val rowLine = lines[i].trim()
                            if (!rowLine.contains("|") || rowLine.startsWith("[SPLIT]") || rowLine.contains("||")) break
                            val cells = rowLine.split("|")
                                .map { it.trim() }
                                .let { list ->
                                    if (list.size > 2 && list.first().isEmpty() && list.last().isEmpty()) {
                                        list.subList(1, list.lastIndex)
                                    } else list
                                }
                            val isMarkdownSep = cells.all { it.matches(Regex("^[-:]+$")) }
                            if (!isMarkdownSep && cells.any { it.isNotEmpty() }) {
                                tableBlock.add(cells)
                            }
                            i++
                        }
                        if (tableBlock.isNotEmpty()) {
                            appendDocxTable(this, tableBlock, design)
                            emittedInlineTable = true
                        }
                        continue
                    }

                    when {
                        trimmed.isEmpty() -> {
                            append("""<w:p><w:pPr>$pShd<w:spacing w:after="60"/></w:pPr></w:p>""")
                        }
                        trimmed.startsWith("[BANNER]") -> {
                            val bannerText = trimmed.removePrefix("[BANNER]").trim()
                            if (bannerText.isNotEmpty()) {
                                appendDocxBannerBox(this, bannerText, design)
                            }
                        }
                        trimmed.startsWith("[SPLIT]") -> {
                            val splitPayload = trimmed.removePrefix("[SPLIT]").trim()
                            val parts = splitPayload.split("||", limit = 2)
                            val leftText = parts.getOrNull(0)?.trim().orEmpty()
                            val rightText = parts.getOrNull(1)?.trim().orEmpty()
                            appendDocxSplitRow(this, leftText, rightText, design)
                        }
                        trimmed.startsWith("[CENTER]") -> {
                            val headerText = trimmed.removePrefix("[CENTER]").trim()
                            append("""<w:p><w:pPr>$pShd<w:spacing w:before="60" w:after="80"/><w:jc w:val="center"/></w:pPr>""")
                            append("""<w:r><w:rPr>$rFontsXml<w:b/><w:color w:val="${design.accentHex}"/><w:sz w:val="26"/><w:szCs w:val="26"/></w:rPr>""")
                            append("""<w:t xml:space="preserve">${escapeXml(headerText)}</w:t></w:r></w:p>""")
                        }
                        trimmed.startsWith("[RIGHT]") -> {
                            val rightText = trimmed.removePrefix("[RIGHT]").trim()
                            append("""<w:p><w:pPr>$pShd<w:spacing w:before="80" w:after="60"/><w:jc w:val="right"/></w:pPr>""")
                            append("""<w:r><w:rPr>$rFontsXml<w:b/><w:color w:val="1E293B"/></w:rPr>""")
                            append("""<w:t xml:space="preserve">${escapeXml(rightText)}</w:t></w:r></w:p>""")
                        }
                        trimmed.startsWith("[ITALIC]") -> {
                            val italicText = trimmed.removePrefix("[ITALIC]").trim()
                            append("""<w:p><w:pPr>$pShd<w:spacing w:after="90" w:line="280" w:lineRule="auto"/></w:pPr>""")
                            append("""<w:r><w:rPr>$rFontsXml<w:i/><w:iCs/><w:color w:val="0F172A"/></w:rPr>""")
                            append("""<w:t xml:space="preserve">${escapeXml(italicText)}</w:t></w:r></w:p>""")
                        }
                        trimmed.startsWith("## ") || trimmed.startsWith("# ") -> {
                            val headingText = trimmed.removePrefix("## ").removePrefix("# ").trim()
                            append("""<w:p><w:pPr><w:pStyle w:val="Heading2"/><w:pBdr><w:bottom w:val="single" w:sz="6" w:space="3" w:color="${design.accentHex}"/></w:pBdr>$pShd<w:spacing w:before="140" w:after="80"/></w:pPr>""")
                            append("""<w:r><w:rPr>$rFontsXml<w:b/><w:color w:val="${design.accentHex}"/><w:sz w:val="25"/><w:szCs w:val="25"/></w:rPr>""")
                            append("""<w:t xml:space="preserve">${escapeXml(headingText)}</w:t></w:r></w:p>""")
                        }
                        trimmed == "---" || trimmed == "===" -> {
                            append("""<w:p><w:pPr><w:pBdr><w:bottom w:val="single" w:sz="8" w:space="4" w:color="${design.accentHex}"/></w:pBdr>$pShd<w:spacing w:after="100"/></w:pPr></w:p>""")
                        }
                        else -> {
                            append("""<w:p><w:pPr>$pShd<w:spacing w:after="90" w:line="280" w:lineRule="auto"/></w:pPr>""")
                            val colonIdx = trimmed.indexOf(':')
                            val hasBoldLabel = colonIdx in 2..38 &&
                                !trimmed.startsWith("http", ignoreCase = true) &&
                                colonIdx < trimmed.lastIndex
                            if (hasBoldLabel) {
                                val labelPart = trimmed.substring(0, colonIdx + 1)
                                val valuePart = trimmed.substring(colonIdx + 1)
                                append("""<w:r><w:rPr>$rFontsXml<w:b/><w:color w:val="${design.accentHex}"/></w:rPr><w:t xml:space="preserve">${escapeXml(labelPart)}</w:t></w:r>""")
                                append("""<w:r><w:rPr>$rFontsXml$bodyItalicXml<w:color w:val="0F172A"/></w:rPr><w:t xml:space="preserve">${escapeXml(valuePart)}</w:t></w:r>""")
                            } else {
                                append("""<w:r><w:rPr>$rFontsXml$bodyItalicXml<w:color w:val="0F172A"/></w:rPr><w:t xml:space="preserve">${escapeXml(trimmed)}</w:t></w:r>""")
                            }
                            append("""</w:p>""")
                        }
                    }
                    i++
                }

                if (!emittedInlineTable && tableRows.size >= 2) {
                    append("""<w:p><w:pPr>$pShd<w:spacing w:before="120" w:after="60"/></w:pPr></w:p>""")
                    appendDocxTable(this, tableRows, design)
                }

                val pageBorderXml = if (design.borderStyle != "none") {
                    val bVal = if (design.borderStyle == "double") "double" else "single"
                    val bSz = if (design.borderStyle == "double") "12" else "10"
                    """<w:pgBorders w:offsetFrom="page">
                    |<w:top w:val="$bVal" w:sz="$bSz" w:space="18" w:color="${design.accentHex}"/>
                    |<w:left w:val="$bVal" w:sz="$bSz" w:space="18" w:color="${design.accentHex}"/>
                    |<w:bottom w:val="$bVal" w:sz="$bSz" w:space="18" w:color="${design.accentHex}"/>
                    |<w:right w:val="$bVal" w:sz="$bSz" w:space="18" w:color="${design.accentHex}"/>
                    |</w:pgBorders>""".trimMargin().replace("\n", "")
                } else ""

                append("""<w:p><w:pPr>$pShd<w:spacing w:before="0" w:after="20"/></w:pPr></w:p>""")
                append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1080" w:right="1080" w:bottom="1080" w:left="1080"/>$pageBorderXml</w:sectPr>""")
                append("""</w:body></w:document>""")
            }
            writeZipEntry(zip, "word/document.xml", documentXml.toByteArray(Charsets.UTF_8))
        }
        return baos.toByteArray()
    }

    private fun appendDocxBannerBox(
        sb: StringBuilder,
        text: String,
        design: DocxDesignOptions
    ) {
        val escapedFont = escapeXml(design.fontFamily)
        val escapedCsFont = escapeXml(DocumentFontCatalog.resolveCsFontForWord(design.fontFamily))
        val rFontsXml = """<w:rFonts w:ascii="$escapedFont" w:hAnsi="$escapedFont" w:cs="$escapedCsFont"/>"""
        sb.append(
            """<w:tbl><w:tblPr>
            |<w:tblW w:w="9740" w:type="dxa"/>
            |<w:tblBorders>
            |<w:top w:val="single" w:sz="16" w:space="0" w:color="${design.accentHex}"/>
            |<w:left w:val="single" w:sz="6" w:space="0" w:color="${design.accentHex}"/>
            |<w:bottom w:val="single" w:sz="12" w:space="0" w:color="${design.accentHex}"/>
            |<w:right w:val="single" w:sz="6" w:space="0" w:color="${design.accentHex}"/>
            |</w:tblBorders></w:tblPr>
            |<w:tblGrid><w:gridCol w:w="9740"/></w:tblGrid>
            |<w:tr><w:tc><w:tcPr><w:tcW w:w="9740" w:type="dxa"/>
            |<w:shd w:val="clear" w:color="auto" w:fill="${design.bannerFillHex}"/>
            |<w:tcMar><w:top w:w="130" w:type="dxa"/><w:left w:w="180" w:type="dxa"/><w:bottom w:w="130" w:type="dxa"/><w:right w:w="180" w:type="dxa"/></w:tcMar>
            |</w:tcPr>
            |<w:p><w:pPr><w:spacing w:before="20" w:after="20"/><w:jc w:val="center"/></w:pPr>
            |<w:r><w:rPr>$rFontsXml<w:b/><w:color w:val="${design.accentHex}"/><w:sz w:val="28"/><w:szCs w:val="28"/></w:rPr>
            |<w:t xml:space="preserve">${escapeXml(text)}</w:t></w:r></w:p>
            |</w:tc></w:tr></w:tbl>
            |<w:p><w:pPr><w:shd w:val="clear" w:color="auto" w:fill="${design.pageBgHex}"/><w:spacing w:after="80"/></w:pPr></w:p>""".trimMargin().replace("\n", "")
        )
    }

    private fun appendDocxSplitRow(
        sb: StringBuilder,
        leftText: String,
        rightText: String,
        design: DocxDesignOptions
    ) {
        val escapedFont = escapeXml(design.fontFamily)
        val escapedCsFont = escapeXml(DocumentFontCatalog.resolveCsFontForWord(design.fontFamily))
        val rFontsXml = """<w:rFonts w:ascii="$escapedFont" w:hAnsi="$escapedFont" w:cs="$escapedCsFont"/>"""
        sb.append(
            """<w:tbl><w:tblPr>
            |<w:tblW w:w="9740" w:type="dxa"/>
            |<w:tblBorders>
            |<w:top w:val="none" w:sz="0" w:space="0" w:color="auto"/>
            |<w:left w:val="none" w:sz="0" w:space="0" w:color="auto"/>
            |<w:bottom w:val="none" w:sz="0" w:space="0" w:color="auto"/>
            |<w:right w:val="none" w:sz="0" w:space="0" w:color="auto"/>
            |<w:insideH w:val="none" w:sz="0" w:space="0" w:color="auto"/>
            |<w:insideV w:val="none" w:sz="0" w:space="0" w:color="auto"/>
            |</w:tblBorders></w:tblPr>
            |<w:tblGrid><w:gridCol w:w="4870"/><w:gridCol w:w="4870"/></w:tblGrid>
            |<w:tr>
            |<w:tc><w:tcPr><w:tcW w:w="4870" w:type="dxa"/><w:shd w:val="clear" w:color="auto" w:fill="${design.pageBgHex}"/></w:tcPr>
            |<w:p><w:pPr><w:spacing w:before="30" w:after="40"/><w:jc w:val="left"/></w:pPr>
            |<w:r><w:rPr>$rFontsXml<w:color w:val="1E293B"/><w:sz w:val="20"/><w:szCs w:val="20"/></w:rPr>
            |<w:t xml:space="preserve">${escapeXml(leftText)}</w:t></w:r></w:p></w:tc>
            |<w:tc><w:tcPr><w:tcW w:w="4870" w:type="dxa"/><w:shd w:val="clear" w:color="auto" w:fill="${design.pageBgHex}"/></w:tcPr>
            |<w:p><w:pPr><w:spacing w:before="30" w:after="40"/><w:jc w:val="right"/></w:pPr>
            |<w:r><w:rPr>$rFontsXml<w:color w:val="1E293B"/><w:sz w:val="20"/><w:szCs w:val="20"/></w:rPr>
            |<w:t xml:space="preserve">${escapeXml(rightText)}</w:t></w:r></w:p></w:tc>
            |</w:tr></w:tbl>
            |<w:p><w:pPr><w:shd w:val="clear" w:color="auto" w:fill="${design.pageBgHex}"/><w:spacing w:before="0" w:after="20"/></w:pPr></w:p>""".trimMargin().replace("\n", "")
        )
    }

    private fun appendDocxTable(
        sb: StringBuilder,
        rows: List<List<String>>,
        design: DocxDesignOptions = DocxDesignOptions()
    ) {
        val escapedFont = escapeXml(design.fontFamily)
        val escapedCsFont = escapeXml(DocumentFontCatalog.resolveCsFontForWord(design.fontFamily))
        val rFontsXml = """<w:rFonts w:ascii="$escapedFont" w:hAnsi="$escapedFont" w:cs="$escapedCsFont"/>"""
        val colCount = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: return
        val totalTableTwips = 9740
        val colWidthTwips = (totalTableTwips / colCount).coerceAtLeast(900)
        sb.append(
            """<w:tbl><w:tblPr>
            |<w:tblW w:w="$totalTableTwips" w:type="dxa"/>
            |<w:tblBorders>
            |<w:top w:val="single" w:sz="8" w:space="0" w:color="${design.accentHex}"/>
            |<w:left w:val="single" w:sz="8" w:space="0" w:color="${design.accentHex}"/>
            |<w:bottom w:val="single" w:sz="8" w:space="0" w:color="${design.accentHex}"/>
            |<w:right w:val="single" w:sz="8" w:space="0" w:color="${design.accentHex}"/>
            |<w:insideH w:val="single" w:sz="4" w:space="0" w:color="CBD5E1"/>
            |<w:insideV w:val="single" w:sz="4" w:space="0" w:color="CBD5E1"/>
            |</w:tblBorders></w:tblPr>""".trimMargin().replace("\n", "")
        )
        sb.append("<w:tblGrid>")
        repeat(colCount) {
            sb.append("""<w:gridCol w:w="$colWidthTwips"/>""")
        }
        sb.append("</w:tblGrid>")
        rows.forEachIndexed { rowIdx, rawRow ->
            sb.append("<w:tr>")
            for (c in 0 until colCount) {
                val cellText = rawRow.getOrNull(c)?.trim().orEmpty()
                val cellFill = if (rowIdx == 0) design.bannerFillHex else design.pageBgHex
                sb.append("""<w:tc><w:tcPr><w:tcW w:w="$colWidthTwips" w:type="dxa"/><w:shd w:val="clear" w:color="auto" w:fill="$cellFill"/>""")
                sb.append("""<w:tcMar><w:top w:w="70" w:type="dxa"/><w:left w:w="100" w:type="dxa"/><w:bottom w:w="70" w:type="dxa"/><w:right w:w="100" w:type="dxa"/></w:tcMar>""")
                sb.append("</w:tcPr><w:p><w:pPr><w:spacing w:before=\"30\" w:after=\"30\"/></w:pPr><w:r>")
                if (rowIdx == 0) sb.append("""<w:rPr>$rFontsXml<w:b/><w:color w:val="${design.accentHex}"/></w:rPr>""")
                else sb.append("""<w:rPr>$rFontsXml<w:color w:val="0F172A"/></w:rPr>""")
                sb.append("""<w:t xml:space="preserve">${escapeXml(cellText)}</w:t></w:r></w:p></w:tc>""")
            }
            sb.append("</w:tr>")
        }
        sb.append("""</w:tbl><w:p><w:pPr><w:shd w:val="clear" w:color="auto" w:fill="${design.pageBgHex}"/><w:spacing w:before="0" w:after="40"/></w:pPr></w:p>""")
    }

    fun buildXlsxBytes(sheetTitle: String, rows: List<List<String>>): ByteArray {
        val safeRows = if (rows.isEmpty()) listOf(listOf(sheetTitle)) else rows
        val cleanSheetName = sheetTitle
            .replace(Regex("[\\\\/*?:\\[\\]]"), " ")
            .trim()
            .take(28)
            .ifBlank { "JarvisSheet" }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                |<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                |<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                |<Default Extension="xml" ContentType="application/xml"/>
                |<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                |<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                |<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
                |</Types>""".trimMargin()
            writeZipEntry(zip, "[Content_Types].xml", contentTypes.toByteArray(Charsets.UTF_8))

            val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                |<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                |</Relationships>""".trimMargin()
            writeZipEntry(zip, "_rels/.rels", rootRels.toByteArray(Charsets.UTF_8))

            val workbookRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                |<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                |<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
                |</Relationships>""".trimMargin()
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", workbookRels.toByteArray(Charsets.UTF_8))

            val workbookXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                |<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                |<sheets><sheet name="${escapeXml(cleanSheetName)}" sheetId="1" r:id="rId1"/></sheets>
                |</workbook>""".trimMargin()
            writeZipEntry(zip, "xl/workbook.xml", workbookXml.toByteArray(Charsets.UTF_8))

            val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                |<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                |<fonts count="2">
                |<font><sz val="11"/><name val="Calibri"/></font>
                |<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
                |</fonts>
                |<fills count="3">
                |<fill><patternFill patternType="none"/></fill>
                |<fill><patternFill patternType="gray125"/></fill>
                |<fill><patternFill patternType="solid"><fgColor rgb="FF0E7490"/></patternFill></fill>
                |</fills>
                |<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
                |<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
                |<cellXfs count="2">
                |<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                |<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
                |</cellXfs>
                |</styleSheet>""".trimMargin()
            writeZipEntry(zip, "xl/styles.xml", stylesXml.toByteArray(Charsets.UTF_8))

            val maxCols = safeRows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
            val sheetXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
                append("""<cols>""")
                for (c in 1..maxCols) {
                    append("""<col min="$c" max="$c" width="24" customWidth="1"/>""")
                }
                append("""</cols>""")
                append("""<sheetData>""")
                safeRows.forEachIndexed { rowIdx, row ->
                    val excelRowNum = rowIdx + 1
                    append("""<row r="$excelRowNum">""")
                    row.forEachIndexed { colIdx, rawVal ->
                        val cellRef = "${excelColName(colIdx)}$excelRowNum"
                        val trimmed = rawVal.trim()
                        val numericVal = if (rowIdx > 0 && trimmed.matches(Regex("^-?\\d+(\\.\\d+)?$"))) {
                            trimmed.toDoubleOrNull()
                        } else null
                        if (numericVal != null) {
                            append("""<c r="$cellRef"><v>$trimmed</v></c>""")
                        } else {
                            val styleAttr = if (rowIdx == 0) """ s="1"""" else ""
                            append("""<c r="$cellRef" t="inlineStr"$styleAttr><is><t xml:space="preserve">${escapeXml(trimmed)}</t></is></c>""")
                        }
                    }
                    append("""</row>""")
                }
                append("""</sheetData></worksheet>""")
            }
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", sheetXml.toByteArray(Charsets.UTF_8))
        }
        return baos.toByteArray()
    }

    fun parseTextToRows(title: String, bodyText: String): List<List<String>> {
        val lines = bodyText.replace("\r\n", "\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (lines.isEmpty()) {
            return listOf(listOf("Item", "Value"), listOf(title, ""))
        }

        val parsed = mutableListOf<List<String>>()
        for (line in lines) {
            val cols = when {
                line.contains("|") -> line.split("|").map { it.trim() }.filterIndexed { idx, s ->
                    s.isNotEmpty() || (idx > 0 && idx < line.split("|").lastIndex)
                }
                line.contains("\t") -> line.split("\t").map { it.trim() }
                line.contains(":") -> line.split(":", limit = 2).map { it.trim() }
                line.contains(" - ") -> line.split(" - ", limit = 2).map { it.trim() }
                else -> listOf(line)
            }
            if (cols.isNotEmpty()) {
                parsed.add(cols)
            }
        }

        val maxCols = parsed.maxOfOrNull { it.size } ?: 1
        if (maxCols <= 1) {
            val rows = mutableListOf(listOf("#", "বিবরণ (Details)"))
            parsed.forEachIndexed { idx, r ->
                rows.add(listOf((idx + 1).toString(), r.firstOrNull().orEmpty()))
            }
            return rows
        }

        val hasHeaderAlready = parsed.firstOrNull()?.any { cell ->
            val low = cell.lowercase(Locale.US)
            low.contains("name") || low.contains("item") || low.contains("amount") ||
                low.contains("ক্রমিক") || low.contains("নাম") || low.contains("বিবরণ") ||
                low.contains("পরিমাণ") || low.contains("মূল্য") || low.contains("তারিখ")
        } == true

        return if (hasHeaderAlready) {
            parsed
        } else {
            val defaultHeader = (1..maxCols).map { c ->
                when (c) {
                    1 -> "বিষয় (Item)"
                    2 -> "বিবরণ / মান (Value)"
                    else -> "কলাম $c"
                }
            }
            listOf(defaultHeader) + parsed
        }
    }

    private fun excelColName(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A'.code + (n % 26)).toChar())
            n = n / 26 - 1
        }
        return sb.toString()
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, data: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(data)
        zip.closeEntry()
    }

    private fun escapeXml(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val code = ch.code
            val validXmlChar = code == 0x9 || code == 0xA || code == 0xD || (code >= 0x20 && code <= 0xD7FF) || (code in 0xE000..0xFFFD)
            if (!validXmlChar) continue
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[^a-zA-Z0-9\\u0980-\\u09FF._ -]"), "_")
            .trim()
            .replace(Regex("\\s+"), "_")
            .take(36)
    }

    fun resolveAttachmentInfo(context: Context, uriString: String): Pair<String, String> {
        return runCatching {
            val uri = Uri.parse(uriString)
            var displayName = ""
            if (uri.scheme == "content") {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) displayName = cursor.getString(idx).orEmpty().trim()
                    }
                }
            }
            if (displayName.isBlank()) {
                displayName = uri.lastPathSegment?.substringAfterLast('/')?.trim().orEmpty()
                    .ifBlank { "attached_file" }
            }

            val detectedMime = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.US)
            val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
            val effectiveMime = when {
                detectedMime.isNotBlank() && detectedMime != "application/octet-stream" -> detectedMime
                ext == "pdf" -> "application/pdf"
                ext == "docx" -> DocumentExportFormat.WORD.mimeType
                ext == "xlsx" -> DocumentExportFormat.EXCEL.mimeType
                ext in setOf("png", "jpg", "jpeg", "webp", "bmp", "gif", "heic") -> "image/$ext"
                ext == "csv" -> "text/csv"
                ext in setOf("txt", "md", "json", "xml", "html", "htm", "log", "tsv") -> "text/plain"
                else -> detectedMime.ifBlank { "application/octet-stream" }
            }
            displayName to effectiveMime
        }.getOrElse { "attached_file" to "application/octet-stream" }
    }

    fun loadAttachmentPayload(context: Context, uriString: String?): AttachedDocumentPayload? {
        if (uriString.isNullOrBlank()) return null
        val (fileName, mimeType) = resolveAttachmentInfo(context, uriString)
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        val uri = Uri.parse(uriString)

        if (mimeType.startsWith("image/") || ext in setOf("png", "jpg", "jpeg", "webp", "bmp", "gif", "heic")) {
            val bmp = decodeScaledBitmapFromUri(context, uri) ?: return null
            return AttachedDocumentPayload.Image(bitmap = bmp, fileName = fileName)
        }

        if (mimeType == "application/pdf" || ext == "pdf") {
            val bytes = readUriBytesCapped(context, uri, MAX_INLINE_PDF_BYTES + 1)
            if (bytes != null && bytes.size <= MAX_INLINE_PDF_BYTES && bytes.isNotEmpty()) {
                return AttachedDocumentPayload.Pdf(bytes = bytes, fileName = fileName)
            }
            val renderedBmp = renderOversizedPdfPreviewBitmap(context, uri)
            if (renderedBmp != null) {
                return AttachedDocumentPayload.Image(bitmap = renderedBmp, fileName = fileName)
            }
            return null
        }

        if (mimeType == DocumentExportFormat.WORD.mimeType || ext == "docx") {
            val bytes = readUriBytesCapped(context, uri, 20 * 1024 * 1024) ?: return null
            val text = extractDocxText(bytes).take(MAX_EXTRACTED_CHARS)
            if (text.isNotBlank()) {
                return AttachedDocumentPayload.ExtractedText(
                    text = text,
                    fileName = fileName,
                    mimeType = mimeType
                )
            }
        }

        if (mimeType == DocumentExportFormat.EXCEL.mimeType || ext == "xlsx") {
            val bytes = readUriBytesCapped(context, uri, 20 * 1024 * 1024) ?: return null
            val text = extractXlsxRowsText(bytes).take(MAX_EXTRACTED_CHARS)
            if (text.isNotBlank()) {
                return AttachedDocumentPayload.ExtractedText(
                    text = text,
                    fileName = fileName,
                    mimeType = mimeType
                )
            }
        }

        // General text / CSV / JSON / HTML / XML / arbitrary files
        val bytes = readUriBytesCapped(context, uri, 2 * 1024 * 1024) ?: return null
        if (bytes.isEmpty()) return null
        val text = decodeBestEffortText(bytes).take(MAX_EXTRACTED_CHARS)
        return if (text.isNotBlank()) {
            AttachedDocumentPayload.ExtractedText(
                text = text,
                fileName = fileName,
                mimeType = mimeType
            )
        } else {
            null
        }
    }

    private fun decodeScaledBitmapFromUri(context: Context, uri: Uri): Bitmap? {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val origW = boundsOpts.outWidth
            val origH = boundsOpts.outHeight
            if (origW <= 0 || origH <= 0) return null
            val totalPixels = origW.toLong() * origH.toLong()
            var sampleSize = 1
            // Keep crisp OCR legibility on stitched long screenshots (e.g. 1080x6000) while bounding memory
            while ((totalPixels / (sampleSize.toLong() * sampleSize.toLong())) > 4_400_000L &&
                minOf(origW, origH) / (sampleSize * 2) >= 720
            ) {
                sampleSize *= 2
            }
            while (maxOf(origW, origH) / sampleSize > 5600) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to decode attached image URI", err)
        }.getOrNull()
    }

    fun renderPdfBytesToBitmaps(context: Context, pdfBytes: ByteArray, maxPages: Int = 6): List<Bitmap> {
        if (pdfBytes.isEmpty()) return emptyList()
        val tempFile = File(context.cacheDir, "jarvis_pdf_render_${System.currentTimeMillis()}.pdf")
        return try {
            FileOutputStream(tempFile).use { it.write(pdfBytes) }
            val pfd = android.os.ParcelFileDescriptor.open(tempFile, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            val result = mutableListOf<Bitmap>()
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val count = renderer.pageCount.coerceAtMost(maxPages)
                    for (i in 0 until count) {
                        renderer.openPage(i).use { page ->
                            val targetW = 1240
                            val targetH = ((page.height.toFloat() / page.width.coerceAtLeast(1)) * targetW)
                                .toInt()
                                .coerceIn(300, 2000)
                            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            result.add(bmp)
                        }
                    }
                }
            }
            result
        } catch (e: Exception) {
            Log.w(TAG, "Failed rendering PDF bytes to bitmaps", e)
            emptyList()
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun renderOversizedPdfPreviewBitmap(context: Context, uri: Uri): Bitmap? {
        return runCatching {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val pageCount = renderer.pageCount.coerceAtMost(5)
                    if (pageCount <= 0) return null
                    val pageBitmaps = mutableListOf<Bitmap>()
                    try {
                        for (i in 0 until pageCount) {
                            renderer.openPage(i).use { page ->
                                val targetW = 1150
                                val targetH = ((page.height.toFloat() / page.width.coerceAtLeast(1)) * targetW)
                                    .toInt()
                                    .coerceIn(240, 1800)
                                val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                pageBitmaps.add(bmp)
                            }
                        }
                        if (pageBitmaps.size == 1) {
                            return pageBitmaps.removeAt(0)
                        }
                        val totalH = pageBitmaps.sumOf { it.height }
                        val maxW = pageBitmaps.maxOf { it.width }
                        val combined = Bitmap.createBitmap(maxW, totalH, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(combined)
                        canvas.drawColor(Color.WHITE)
                        var y = 0f
                        pageBitmaps.forEach { bmp ->
                            canvas.drawBitmap(bmp, 0f, y, null)
                            y += bmp.height
                        }
                        combined
                    } finally {
                        pageBitmaps.forEach { runCatching { it.recycle() } }
                    }
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to render oversized PDF pages", err)
        }.getOrNull()
    }

    private fun readUriBytesCapped(context: Context, uri: Uri, maxBytes: Int): ByteArray? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(8192)
                val out = ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > maxBytes) {
                        val remaining = maxBytes - (total - read)
                        if (remaining > 0) out.write(buffer, 0, remaining)
                        break
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed reading attachment bytes", err)
        }.getOrNull()
    }

    private fun decodeBestEffortText(bytes: ByteArray): String {
        val sampleLen = minOf(bytes.size, 2048)
        var nullCount = 0
        for (i in 0 until sampleLen) {
            if (bytes[i].toInt() == 0) nullCount++
        }
        val raw = bytes.toString(Charsets.UTF_8)
        return if (nullCount > sampleLen / 10) {
            // Binary legacy document: extract clean readable Bengali/Latin segments
            Regex("[\\u0980-\\u09FFa-zA-Z0-9.,:;!?()\\-/\\s]{4,}")
                .findAll(raw)
                .map { it.value.trim() }
                .filter { it.length >= 4 }
                .take(400)
                .joinToString("\n")
        } else {
            raw.trim()
        }
    }

    fun extractDocxText(docxBytes: ByteArray): String {
        return runCatching {
            var documentXml: ByteArray? = null
            ZipInputStream(ByteArrayInputStream(docxBytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name.equals("word/document.xml", ignoreCase = true)) {
                        documentXml = zip.readBytes()
                        break
                    }
                    entry = zip.nextEntry
                }
            }
            val xml = documentXml ?: return ""
            val doc = newSafeDocumentBuilder().parse(ByteArrayInputStream(xml))
            val body = doc.getElementsByTagName("w:body").item(0) ?: return ""
            val lines = mutableListOf<String>()

            fun paragraphText(pElem: Element): String {
                val tNodes = pElem.getElementsByTagName("w:t")
                val sb = StringBuilder()
                for (k in 0 until tNodes.length) {
                    sb.append(tNodes.item(k).textContent.orEmpty())
                }
                return sb.toString().trim()
            }

            val bodyChildren = body.childNodes
            for (i in 0 until bodyChildren.length) {
                val child = bodyChildren.item(i) as? Element ?: continue
                when (child.nodeName) {
                    "w:p" -> {
                        val txt = paragraphText(child)
                        if (txt.isNotEmpty()) lines.add(txt)
                    }
                    "w:tbl" -> {
                        val trNodes = child.getElementsByTagName("w:tr")
                        for (r in 0 until trNodes.length) {
                            val tr = trNodes.item(r) as? Element ?: continue
                            val tcList = tr.childNodes
                            val cells = mutableListOf<String>()
                            for (c in 0 until tcList.length) {
                                val tc = tcList.item(c) as? Element ?: continue
                                if (tc.nodeName != "w:tc") continue
                                val pNodes = tc.getElementsByTagName("w:p")
                                val cellText = buildString {
                                    for (pIdx in 0 until pNodes.length) {
                                        val p = pNodes.item(pIdx) as? Element ?: continue
                                        val pt = paragraphText(p)
                                        if (pt.isNotEmpty()) {
                                            if (isNotEmpty()) append(' ')
                                            append(pt)
                                        }
                                    }
                                }
                                cells.add(cellText)
                            }
                            if (cells.any { it.isNotEmpty() }) {
                                if (cells.size == 1) lines.add(cells.first())
                                else lines.add(cells.joinToString(" | "))
                            }
                        }
                    }
                }
            }
            lines.joinToString("\n")
        }.getOrElse { "" }
    }

    fun extractXlsxRowsText(xlsxBytes: ByteArray): String {
        return runCatching {
            var sharedStringsXml: ByteArray? = null
            val worksheetEntries = mutableListOf<Pair<String, ByteArray>>()
            ZipInputStream(ByteArrayInputStream(xlsxBytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val lower = entry.name.lowercase(Locale.US)
                    if (lower == "xl/sharedstrings.xml") {
                        sharedStringsXml = zip.readBytes()
                    } else if (lower.startsWith("xl/worksheets/sheet") && lower.endsWith(".xml")) {
                        worksheetEntries.add(entry.name to zip.readBytes())
                    }
                    entry = zip.nextEntry
                }
            }

            val sharedStrings = mutableListOf<String>()
            sharedStringsXml?.let { sBytes ->
                val sDoc = newSafeDocumentBuilder().parse(ByteArrayInputStream(sBytes))
                val siNodes = sDoc.getElementsByTagName("si")
                for (i in 0 until siNodes.length) {
                    val siElem = siNodes.item(i) as? Element ?: continue
                    val tNodes = siElem.getElementsByTagName("t")
                    val cellText = StringBuilder()
                    for (j in 0 until tNodes.length) {
                        cellText.append(tNodes.item(j).textContent.orEmpty())
                    }
                    sharedStrings.add(cellText.toString())
                }
            }

            worksheetEntries.sortBy { it.first }
            val lines = mutableListOf<String>()
            val db = newSafeDocumentBuilder()
            worksheetEntries.take(4).forEach { (_, sheetBytes) ->
                val doc = db.parse(ByteArrayInputStream(sheetBytes))
                val rowNodes = doc.getElementsByTagName("row")
                for (r in 0 until rowNodes.length) {
                    val rowElem = rowNodes.item(r) as? Element ?: continue
                    val cellNodes = rowElem.childNodes
                    val rowValues = mutableListOf<String>()
                    for (c in 0 until cellNodes.length) {
                        val node = cellNodes.item(c)
                        if (node.nodeType != Node.ELEMENT_NODE || node.nodeName != "c") continue
                        val cellElem = node as Element
                        val cellType = cellElem.getAttribute("t")
                        val rawValue = when (cellType) {
                            "s" -> {
                                val vIdx = cellElem.getElementsByTagName("v").item(0)?.textContent?.trim()?.toIntOrNull()
                                if (vIdx != null && vIdx in sharedStrings.indices) sharedStrings[vIdx] else ""
                            }
                            "inlineStr" -> {
                                val tNodes = cellElem.getElementsByTagName("t")
                                buildString {
                                    for (k in 0 until tNodes.length) {
                                        append(tNodes.item(k).textContent.orEmpty())
                                    }
                                }
                            }
                            else -> cellElem.getElementsByTagName("v").item(0)?.textContent.orEmpty()
                        }.trim()
                        if (rawValue.isNotEmpty()) {
                            rowValues.add(rawValue)
                        }
                    }
                    if (rowValues.isNotEmpty()) {
                        lines.add(rowValues.joinToString(" | "))
                    }
                }
            }
            lines.joinToString("\n")
        }.getOrElse { "" }
    }

    private fun newSafeDocumentBuilder() = DocumentBuilderFactory.newInstance().apply {
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        isXIncludeAware = false
        isExpandEntityReferences = false
    }.newDocumentBuilder()
}
