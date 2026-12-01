package com.example

import com.example.actions.DocumentExportHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class DocumentExportHelperTest {

    @Test
    fun buildDocxBytes_producesValidOoxmlArchiveWithTextAndOptionalImage() {
        val fakePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val docxBytes = DocumentExportHelper.buildDocxBytes(
            title = "অফিসিয়াল ছুটির আবেদনপত্র",
            bodyText = "বরাবর,\nব্যবস্থাপক মহোদয়\nবিষয়: জরুরি ছুটির আবেদন।\nধন্যবাদ & শুভেচ্ছা <Boss>",
            pngImageBytes = fakePng,
            imageWidthPx = 800,
            imageHeightPx = 600
        )

        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(docxBytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("_rels/.rels"))
        assertTrue(entries.containsKey("word/document.xml"))
        assertTrue(entries.containsKey("word/_rels/document.xml.rels"))
        assertTrue(entries.containsKey("word/styles.xml"))
        assertTrue(entries.containsKey("word/media/image1.png"))

        val documentXml = entries.getValue("word/document.xml").toString(Charsets.UTF_8)
        assertTrue(documentXml.contains("অফিসিয়াল ছুটির আবেদনপত্র"))
        assertTrue(documentXml.contains("ব্যবস্থাপক মহোদয়"))
        assertTrue(documentXml.contains("&amp;"))
        assertTrue(documentXml.contains("&lt;Boss&gt;"))
        assertTrue(documentXml.contains("w:drawing"))
    }

    @Test
    fun buildXlsxBytes_producesValidSpreadsheetWithHeadersAndNumericCells() {
        val rows = listOf(
            listOf("ক্রমিক", "বিবরণ", "পরিমাণ"),
            listOf("1", "অফিস কাগজ", "450"),
            listOf("2", "কলম ও ফাইল", "320.5")
        )
        val xlsxBytes = DocumentExportHelper.buildXlsxBytes("মাসিক খরচ", rows)

        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(xlsxBytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/styles.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"))

        val sheetXml = entries.getValue("xl/worksheets/sheet1.xml").toString(Charsets.UTF_8)
        assertTrue(sheetXml.contains("ক্রমিক"))
        assertTrue(sheetXml.contains("অফিস কাগজ"))
        assertTrue(sheetXml.contains("<v>450</v>"))
        assertTrue(sheetXml.contains("<v>320.5</v>"))
    }

    @Test
    fun parseTextToRows_splitsPipeSeparatedAndColonSeparatedLinesCleanly() {
        val rows = DocumentExportHelper.parseTextToRows(
            title = "হিসাব",
            bodyText = """
                ক্রমিক | বিবরণ | মূল্য
                1 | বাসা ভাড়া | 15000
                2 | বিদ্যুৎ বিল | 1850
            """.trimIndent()
        )
        assertEquals(3, rows.size)
        assertEquals(listOf("ক্রমিক", "বিবরণ", "মূল্য"), rows[0])
        assertEquals(listOf("1", "বাসা ভাড়া", "15000"), rows[1])
        assertEquals(listOf("2", "বিদ্যুৎ বিল", "1850"), rows[2])
    }

    @Test
    fun extractDocxText_extractsParagraphsFromGeneratedDocx() {
        val docxBytes = DocumentExportHelper.buildDocxBytes(
            title = "অফিস নোটিশ",
            bodyText = "আগামীকাল সকাল ১০টায় মিটিং অনুষ্ঠিত হবে।\nসকলকে উপস্থিত থাকতে বলা হলো।"
        )
        val extracted = DocumentExportHelper.extractDocxText(docxBytes)
        assertTrue(extracted.contains("অফিস নোটিশ"))
        assertTrue(extracted.contains("আগামীকাল সকাল ১০টায় মিটিং অনুষ্ঠিত হবে।"))
        assertTrue(extracted.contains("সকলকে উপস্থিত থাকতে বলা হলো।"))
    }

    @Test
    fun extractXlsxRowsText_extractsCellsFromGeneratedXlsx() {
        val rows = listOf(
            listOf("তারিখ", "বিবরণ", "টাকা"),
            listOf("01-12-2026", "ইন্টারনেট বিল", "1200"),
            listOf("02-12-2026", "কাগজ ও প্রিন্ট", "550")
        )
        val xlsxBytes = DocumentExportHelper.buildXlsxBytes("খরচের হিসাব", rows)
        val extracted = DocumentExportHelper.extractXlsxRowsText(xlsxBytes)
        assertTrue(extracted.contains("তারিখ | বিবরণ | টাকা"))
        assertTrue(extracted.contains("01-12-2026 | ইন্টারনেট বিল | 1200"))
        assertTrue(extracted.contains("02-12-2026 | কাগজ ও প্রিন্ট | 550"))
    }
}
