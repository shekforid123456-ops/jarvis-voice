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
        imagePath: String? = null
    ): ExportedDocumentResult {
        val cleanTitle = title.trim().ifBlank { "Jarvis Document" }
        val safeBase = sanitizeFileName(cleanTitle).ifBlank { "Jarvis_Document" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val fileName = "${safeBase}_$stamp.${format.extension}"

        val outDir = File(context.filesDir, "exported_docs").apply { mkdirs() }
        val outFile = File(outDir, fileName)

        val fileBytes: ByteArray = when (format) {
            DocumentExportFormat.PDF -> buildPdfBytes(cleanTitle, bodyText, imagePath)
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
                    imageHeightPx = imgH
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
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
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

    private fun buildPdfBytes(title: String, bodyText: String, imagePath: String?): ByteArray {
        val pageWidth = 595
        val pageHeight = 842
        val marginH = 44
        val marginV = 48
        val contentWidth = pageWidth - marginH * 2

        val document = PdfDocument()
        var pageNumber = 1
        var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
        var page = document.startPage(pageInfo)
        var canvas = page.canvas
        var cursorY = marginV.toFloat()

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 10f
        }
        val dividerPaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1.2f
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 12f
        }

        val titleLayout = StaticLayout.Builder.obtain(title, 0, title.length, titlePaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        canvas.save()
        canvas.translate(marginH.toFloat(), cursorY)
        titleLayout.draw(canvas)
        canvas.restore()
        cursorY += titleLayout.height + 6f

        val timestamp = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        canvas.drawText("Prepared by Jarvis Voice • $timestamp", marginH.toFloat(), cursorY + 10f, subtitlePaint)
        cursorY += 20f
        canvas.drawLine(marginH.toFloat(), cursorY, (pageWidth - marginH).toFloat(), cursorY, dividerPaint)
        cursorY += 18f

        fun newPage() {
            document.finishPage(page)
            pageNumber++
            pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            page = document.startPage(pageInfo)
            canvas = page.canvas
            cursorY = marginV.toFloat()
        }

        if (!imagePath.isNullOrBlank() && File(imagePath).exists()) {
            val bmp = BitmapFactory.decodeFile(imagePath)
            if (bmp != null) {
                val maxImgHeight = 320f
                val scale = minOf(contentWidth.toFloat() / bmp.width.coerceAtLeast(1), maxImgHeight / bmp.height.coerceAtLeast(1))
                val drawW = (bmp.width * scale).toInt().coerceAtLeast(1)
                val drawH = (bmp.height * scale).toInt().coerceAtLeast(1)
                if (cursorY + drawH > pageHeight - marginV) {
                    newPage()
                }
                val destRect = Rect(marginH, cursorY.toInt(), marginH + drawW, cursorY.toInt() + drawH)
                canvas.drawBitmap(bmp, null, destRect, null)
                bmp.recycle()
                cursorY += drawH + 18f
            }
        }

        val cleanBody = bodyText.replace("\r\n", "\n").trim()
        if (cleanBody.isNotEmpty()) {
            val bodyLayout = StaticLayout.Builder.obtain(cleanBody, 0, cleanBody.length, bodyPaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(4f, 1.15f)
                .build()

            for (lineIndex in 0 until bodyLayout.lineCount) {
                val lineTop = bodyLayout.getLineTop(lineIndex)
                val lineBottom = bodyLayout.getLineBottom(lineIndex)
                val lineHeight = (lineBottom - lineTop).toFloat()
                if (cursorY + lineHeight > pageHeight - marginV) {
                    newPage()
                }
                val start = bodyLayout.getLineStart(lineIndex)
                val end = bodyLayout.getLineEnd(lineIndex)
                val lineText = cleanBody.substring(start, end).trimEnd('\n')
                val baselineOffset = (bodyLayout.getLineBaseline(lineIndex) - lineTop).toFloat()
                canvas.drawText(lineText, marginH.toFloat(), cursorY + baselineOffset, bodyPaint)
                cursorY += lineHeight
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
        imageHeightPx: Int = 360
    ): ByteArray {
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
                append("""<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""")
                append("""<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""")
                append("""</Types>""")
            }
            writeZipEntry(zip, "[Content_Types].xml", contentTypes.toByteArray(Charsets.UTF_8))

            val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                |<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
                |</Relationships>""".trimMargin()
            writeZipEntry(zip, "_rels/.rels", rootRels.toByteArray(Charsets.UTF_8))

            val docRels = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
                append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
                if (hasImage) {
                    append("""<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/image1.png"/>""")
                }
                append("""</Relationships>""")
            }
            writeZipEntry(zip, "word/_rels/document.xml.rels", docRels.toByteArray(Charsets.UTF_8))

            val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                |<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                |<w:style w:type="paragraph" w:default="1" w:styleId="Normal">
                |<w:name w:val="Normal"/>
                |<w:rPr><w:sz w:val="24"/><w:szCs w:val="24"/></w:rPr>
                |</w:style>
                |<w:style w:type="paragraph" w:styleId="Title">
                |<w:name w:val="Title"/>
                |<w:rPr><w:b/><w:sz w:val="34"/><w:szCs w:val="34"/><w:color w:val="0F172A"/></w:rPr>
                |</w:style>
                |</w:styles>""".trimMargin()
            writeZipEntry(zip, "word/styles.xml", stylesXml.toByteArray(Charsets.UTF_8))

            if (hasImage && pngImageBytes != null) {
                writeZipEntry(zip, "word/media/image1.png", pngImageBytes)
            }

            val maxEmuW = 5400000L
            val ratio = imageHeightPx.toDouble() / imageWidthPx.coerceAtLeast(1).toDouble()
            val emuW = minOf(maxEmuW, imageWidthPx.coerceAtLeast(1) * 9525L)
            val emuH = (emuW * ratio).toLong().coerceAtLeast(914400L)

            val paragraphs = bodyText.replace("\r\n", "\n").lines()
            val documentXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """)
                append("""xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """)
                append("""xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """)
                append("""xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """)
                append("""xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">""")
                append("""<w:body>""")

                // Title paragraph
                append("""<w:p><w:pPr><w:pStyle w:val="Title"/><w:spacing w:after="160"/></w:pPr>""")
                append("""<w:r><w:rPr><w:b/><w:sz w:val="32"/><w:szCs w:val="32"/></w:rPr>""")
                append("""<w:t xml:space="preserve">${escapeXml(title)}</w:t></w:r></w:p>""")

                if (hasImage) {
                    append(
                        """<w:p><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0">
                        |<wp:extent cx="$emuW" cy="$emuH"/>
                        |<wp:docPr id="1" name="Document Image"/>
                        |<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
                        |<pic:pic>
                        |<pic:nvPicPr><pic:cNvPr id="0" name="image1.png"/><pic:cNvPicPr/></pic:nvPicPr>
                        |<pic:blipFill><a:blip r:embed="rId2"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>
                        |<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$emuW" cy="$emuH"/></a:xfrm>
                        |<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>
                        |</pic:pic></a:graphicData></a:graphic>
                        |</wp:inline></w:drawing></w:r></w:p>""".trimMargin().replace("\n", "")
                    )
                }

                paragraphs.forEach { line ->
                    val trimmed = line.trimEnd()
                    append("""<w:p><w:pPr><w:spacing w:after="100" w:line="276" w:lineRule="auto"/></w:pPr>""")
                    if (trimmed.isNotEmpty()) {
                        append("""<w:r><w:t xml:space="preserve">${escapeXml(trimmed)}</w:t></w:r>""")
                    }
                    append("""</w:p>""")
                }

                append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1080" w:right="1080" w:bottom="1080" w:left="1080"/></w:sectPr>""")
                append("""</w:body></w:document>""")
            }
            writeZipEntry(zip, "word/document.xml", documentXml.toByteArray(Charsets.UTF_8))
        }
        return baos.toByteArray()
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
            val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            if (maxDim <= 0) return null
            var sampleSize = 1
            while (maxDim / sampleSize > 1600) {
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

    private fun renderOversizedPdfPreviewBitmap(context: Context, uri: Uri): Bitmap? {
        return runCatching {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val pageCount = renderer.pageCount.coerceAtMost(3)
                    if (pageCount <= 0) return null
                    val pageBitmaps = mutableListOf<Bitmap>()
                    try {
                        for (i in 0 until pageCount) {
                            renderer.openPage(i).use { page ->
                                val targetW = 1100
                                val targetH = ((page.height.toFloat() / page.width.coerceAtLeast(1)) * targetW)
                                    .toInt()
                                    .coerceIn(200, 1800)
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
            val paragraphs = doc.getElementsByTagName("w:p")
            val sb = StringBuilder()
            for (i in 0 until paragraphs.length) {
                val pNode = paragraphs.item(i) as? Element ?: continue
                val textNodes = pNode.getElementsByTagName("w:t")
                val line = StringBuilder()
                for (j in 0 until textNodes.length) {
                    line.append(textNodes.item(j).textContent.orEmpty())
                }
                val trimmed = line.toString().trim()
                if (trimmed.isNotEmpty()) {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(trimmed)
                }
            }
            sb.toString()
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
