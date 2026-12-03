package com.example

import com.example.actions.DocumentExportHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertTrue(entries.containsKey("docProps/core.xml"))
        assertTrue(entries.containsKey("docProps/app.xml"))
        assertTrue(entries.containsKey("word/document.xml"))
        assertTrue(entries.containsKey("word/_rels/document.xml.rels"))
        assertTrue(entries.containsKey("word/styles.xml"))
        assertTrue(entries.containsKey("word/settings.xml"))
        assertTrue(entries.containsKey("word/fontTable.xml"))
        assertTrue(entries.containsKey("word/media/image1.png"))

        val dbf = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder()
        entries.filterKeys { it.endsWith(".xml") || it.endsWith(".rels") }.forEach { (name, bytes) ->
            dbf.parse(ByteArrayInputStream(bytes)).also { parsed ->
                assertTrue("Expected root element in $name", parsed.documentElement != null)
            }
        }

        val documentXml = entries.getValue("word/document.xml").toString(Charsets.UTF_8)
        assertTrue(documentXml.contains("অফিসিয়াল ছুটির আবেদনপত্র"))
        assertTrue(documentXml.contains("ব্যবস্থাপক মহোদয়"))
        assertTrue(documentXml.contains("&amp;"))
        assertTrue(documentXml.contains("&lt;Boss&gt;"))
        assertTrue(documentXml.contains("w:drawing"))
        assertTrue(documentXml.contains("""r:embed="rId4""""))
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

    @Test
    fun buildDocxBytes_appliesDesignBackgroundBordersCustomFontItalicAndStrictOoxmlOrder() {
        val design = com.example.actions.DocxDesignOptions.forDocumentTheme(
            theme = "CERTIFICATE",
            bgHex = "FCF7EA",
            accentHex = "1E3A8A",
            fontFamily = "Georgia",
            bodyItalic = true
        )
        val styledBody = """
            [BANNER] BOARD OF INTERMEDIATE AND SECONDARY EDUCATION, MYMENSINGH
            [SPLIT] Serial No. MBH 001234.5 || Registration No. 101485708
            [CENTER] Junior School Certificate Examination 2011
            ---
            This is to certify that Md. Shekhforid bearing Roll Melandah-03 passed with GPA 3.00.
            [ITALIC] Date of Publication of Result: December 28, 2011
            [RIGHT] Controller of Examinations
            Subject | Marks | Grade
            Bengali | 85 | A+
        """.trimIndent()

        val docxBytes = DocumentExportHelper.buildDocxBytes(
            title = "Junior School Certificate",
            bodyText = styledBody,
            designOptions = design
        )

        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(docxBytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }

        assertTrue(entries.containsKey("word/settings.xml"))
        assertTrue(entries.containsKey("word/fontTable.xml"))
        assertTrue(entries.containsKey("docProps/core.xml"))
        assertTrue(entries.containsKey("docProps/app.xml"))

        val dbf = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder()
        entries.filterKeys { it.endsWith(".xml") || it.endsWith(".rels") }.forEach { (_, bytes) ->
            assertTrue(dbf.parse(ByteArrayInputStream(bytes)).documentElement != null)
        }

        val settingsXml = entries.getValue("word/settings.xml").toString(Charsets.UTF_8)
        assertTrue(settingsXml.contains("w:displayBackgroundShape"))

        val stylesXml = entries.getValue("word/styles.xml").toString(Charsets.UTF_8)
        assertTrue(stylesXml.contains("Georgia"))
        assertTrue(stylesXml.contains("w:docDefaults"))
        assertTrue(stylesXml.indexOf("<w:color") < stylesXml.indexOf("<w:sz"))

        val docXml = entries.getValue("word/document.xml").toString(Charsets.UTF_8)
        assertTrue(docXml.contains("""<w:background w:color="FCF7EA"/>"""))
        assertTrue(docXml.contains("w:pgBorders"))
        assertTrue(docXml.contains("""w:val="double""""))
        assertTrue(docXml.contains("""w:ascii="Georgia""""))
        assertTrue(docXml.contains("<w:i/>"))
        assertTrue(docXml.contains("BOARD OF INTERMEDIATE AND SECONDARY EDUCATION"))
        assertTrue(docXml.contains("Serial No. MBH 001234.5"))
        assertTrue(docXml.contains("Registration No. 101485708"))
        assertTrue(docXml.contains("<w:tbl>"))
        assertTrue(docXml.contains("</w:tblPr><w:tblGrid>"))
        assertTrue(docXml.contains("Bengali"))
        assertTrue(docXml.contains("A+"))

        val sectIdx = docXml.indexOf("<w:sectPr>")
        val pgSzIdx = docXml.indexOf("<w:pgSz", sectIdx)
        val pgMarIdx = docXml.indexOf("<w:pgMar", sectIdx)
        val pgBdrIdx = docXml.indexOf("<w:pgBorders", sectIdx)
        assertTrue(pgSzIdx in (sectIdx + 1) until pgMarIdx)
        assertTrue(pgMarIdx < pgBdrIdx)
        assertFalse("Adjacent </w:tbl><w:tbl> breaks mobile OOXML parsers", docXml.contains("</w:tbl><w:tbl>"))
        assertFalse("</w:tbl> must never immediately precede <w:sectPr>", docXml.contains("</w:tbl><w:sectPr>"))
        assertTrue(docXml.contains("""w:val="none" w:sz="0" w:space="0" w:color="auto""""))
    }

    @Test
    fun documentFontCatalog_supportsGovtSchoolCollegeAndBanglaFontsInWordAndExtraction() {
        val fonts = com.example.actions.DocumentFontCatalog.allFonts.map { it.wordFontName }
        assertTrue(fonts.contains("Nikosh"))
        assertTrue(fonts.contains("SutonnyMJ"))
        assertTrue(fonts.contains("Kalpurush"))
        assertTrue(fonts.contains("SolaimanLipi"))
        assertTrue(fonts.contains("Times New Roman"))
        assertTrue(fonts.contains("Noto Serif Bengali"))

        val overridden = com.example.actions.DocumentFontCatalog.applyUserOverrides(
            base = com.example.actions.DocxDesignOptions(),
            fontId = "Nikosh",
            presetId = "GOVT_OFFICIAL"
        )
        assertEquals("Nikosh", overridden.fontFamily)
        assertEquals("0F766E", overridden.accentHex)
        assertEquals("double", overridden.borderStyle)

        val docx = DocumentExportHelper.buildDocxBytes(
            title = "সরকারি অফিস আদেশ",
            bodyText = "বিবরণ | সংখ্যা\nপ্রাথমিক বিদ্যালয় | ১২টি",
            designOptions = overridden
        )
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(docx)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }
        val fontTable = entries.getValue("word/fontTable.xml").toString(Charsets.UTF_8)
        assertTrue(fontTable.contains("""w:name="Nikosh""""))
        assertTrue(fontTable.contains("""w:name="SutonnyMJ""""))
        assertTrue(fontTable.contains("""w:name="Kalpurush""""))

        val docXml = entries.getValue("word/document.xml").toString(Charsets.UTF_8)
        assertTrue(docXml.contains("""w:cs="Nikosh""""))

        val extracted = DocumentExportHelper.extractDocxText(docx)
        assertTrue(extracted.contains("সরকারি অফিস আদেশ"))
        assertTrue(extracted.contains("বিবরণ | সংখ্যা"))
        assertTrue(extracted.contains("প্রাথমিক বিদ্যালয় | ১২টি"))
    }
}
