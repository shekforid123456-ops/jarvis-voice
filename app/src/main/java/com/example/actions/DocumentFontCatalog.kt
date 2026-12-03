package com.example.actions

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.example.R
import java.util.Locale

data class DocumentFontOption(
    val id: String,
    val labelBn: String,
    val labelEn: String,
    val wordFontName: String,
    val fallbackWordCsFont: String
)

enum class PaperStylePreset(
    val id: String,
    val labelBn: String,
    val labelEn: String,
    val themeCode: String,
    val pageBgHex: String,
    val accentHex: String,
    val borderStyle: String,
    val defaultFontId: String
) {
    AUTO(
        id = "AUTO",
        labelBn = "অটো (মূল কাগজ অনুযায়ী)",
        labelEn = "Auto (Match Original)",
        themeCode = "GENERAL",
        pageBgHex = "FAF8F3",
        accentHex = "1E3A8A",
        borderStyle = "single",
        defaultFontId = "AUTO"
    ),
    GOVT_OFFICIAL(
        id = "GOVT_OFFICIAL",
        labelBn = "সরকারি অফিসিয়াল নোটিশ",
        labelEn = "Govt Official Notice",
        themeCode = "OFFICIAL_LETTER",
        pageBgHex = "F8FAFC",
        accentHex = "0F766E",
        borderStyle = "double",
        defaultFontId = "Nikosh"
    ),
    SCHOOL_COLLEGE(
        id = "SCHOOL_COLLEGE",
        labelBn = "স্কুল / কলেজ ও একাডেমিক",
        labelEn = "School / College Academic",
        themeCode = "OFFICIAL_LETTER",
        pageBgHex = "F8FAFC",
        accentHex = "1E3A8A",
        borderStyle = "double",
        defaultFontId = "Kalpurush"
    ),
    CERTIFICATE(
        id = "CERTIFICATE",
        labelBn = "সার্টিফিকেট / প্রত্যয়নপত্র",
        labelEn = "Certificate / Testimonial",
        themeCode = "CERTIFICATE",
        pageBgHex = "FCF7EA",
        accentHex = "1E3A8A",
        borderStyle = "double",
        defaultFontId = "Georgia"
    ),
    LEGAL_DEED(
        id = "LEGAL_DEED",
        labelBn = "কোর্ট / দলিল ও চুক্তিপত্র",
        labelEn = "Legal / Deed / Contract",
        themeCode = "GENERAL",
        pageBgHex = "FFFDF7",
        accentHex = "7C2D12",
        borderStyle = "double",
        defaultFontId = "SutonnyMJ"
    ),
    OFFICE_MEMO(
        id = "OFFICE_MEMO",
        labelBn = "বেসরকারি অফিস / হিসাব",
        labelEn = "Corporate / Invoice",
        themeCode = "INVOICE_TABLE",
        pageBgHex = "F8FAFC",
        accentHex = "0E7490",
        borderStyle = "single",
        defaultFontId = "Calibri"
    );

    companion object {
        fun fromId(id: String?): PaperStylePreset {
            return entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: AUTO
        }
    }
}

object DocumentFontCatalog {

    val allFonts: List<DocumentFontOption> = listOf(
        DocumentFontOption(
            id = "AUTO",
            labelBn = "অটো ফন্ট",
            labelEn = "Auto Font",
            wordFontName = "Calibri",
            fallbackWordCsFont = "Noto Sans Bengali"
        ),
        DocumentFontOption(
            id = "Nikosh",
            labelBn = "Nikosh (সরকারি বাংলা)",
            labelEn = "Nikosh (Govt Bangla)",
            wordFontName = "Nikosh",
            fallbackWordCsFont = "Nikosh"
        ),
        DocumentFontOption(
            id = "Noto Serif Bengali",
            labelBn = "বাংলা প্রিন্ট সেরিফ (সনদ/দলিল)",
            labelEn = "Noto Serif Bengali",
            wordFontName = "Noto Serif Bengali",
            fallbackWordCsFont = "Noto Serif Bengali"
        ),
        DocumentFontOption(
            id = "SutonnyMJ",
            labelBn = "SutonnyMJ (কোর্ট/অফিস)",
            labelEn = "SutonnyMJ (Office/Legal)",
            wordFontName = "SutonnyMJ",
            fallbackWordCsFont = "Noto Sans Bengali"
        ),
        DocumentFontOption(
            id = "Kalpurush",
            labelBn = "Kalpurush (স্কুল/কলেজ)",
            labelEn = "Kalpurush (School/College)",
            wordFontName = "Kalpurush",
            fallbackWordCsFont = "Kalpurush"
        ),
        DocumentFontOption(
            id = "SolaimanLipi",
            labelBn = "SolaimanLipi (চিঠি/আবেদন)",
            labelEn = "SolaimanLipi (Letters)",
            wordFontName = "SolaimanLipi",
            fallbackWordCsFont = "SolaimanLipi"
        ),
        DocumentFontOption(
            id = "Noto Sans Bengali",
            labelBn = "Noto Sans (পরিষ্কার বাংলা)",
            labelEn = "Noto Sans Bengali",
            wordFontName = "Noto Sans Bengali",
            fallbackWordCsFont = "Noto Sans Bengali"
        ),
        DocumentFontOption(
            id = "Times New Roman",
            labelBn = "Times New Roman (একাডেমিক/সরকারি)",
            labelEn = "Times New Roman",
            wordFontName = "Times New Roman",
            fallbackWordCsFont = "Noto Serif Bengali"
        ),
        DocumentFontOption(
            id = "Georgia",
            labelBn = "Georgia (সার্টিফিকেট)",
            labelEn = "Georgia (Certificate)",
            wordFontName = "Georgia",
            fallbackWordCsFont = "Noto Serif Bengali"
        ),
        DocumentFontOption(
            id = "Playfair Display",
            labelBn = "Playfair (ব্যানার/সম্মাননা)",
            labelEn = "Playfair Display",
            wordFontName = "Playfair Display",
            fallbackWordCsFont = "Noto Serif Bengali"
        ),
        DocumentFontOption(
            id = "Calibri",
            labelBn = "Calibri / Arial (কর্পোরেট/মেমো)",
            labelEn = "Calibri / Arial",
            wordFontName = "Calibri",
            fallbackWordCsFont = "Noto Sans Bengali"
        ),
        DocumentFontOption(
            id = "Courier New",
            labelBn = "Courier (হিসাব/টাইপরাইটার)",
            labelEn = "Courier New (Ledger)",
            wordFontName = "Courier New",
            fallbackWordCsFont = "Noto Sans Bengali"
        )
    )

    val supportedWordFontNames: List<String> = listOf(
        "Calibri",
        "Times New Roman",
        "Georgia",
        "Palatino Linotype",
        "EB Garamond",
        "Playfair Display",
        "Arial",
        "Cambria",
        "Verdana",
        "Courier New",
        "Noto Sans Bengali",
        "Noto Serif Bengali",
        "Hind Siliguri",
        "Nikosh",
        "Kalpurush",
        "SolaimanLipi",
        "SutonnyMJ",
        "Siyam Rupali",
        "AdorshoLipi"
    )

    fun findFont(idOrName: String?): DocumentFontOption {
        val clean = idOrName?.trim().orEmpty()
        return allFonts.firstOrNull {
            it.id.equals(clean, ignoreCase = true) ||
                it.wordFontName.equals(clean, ignoreCase = true)
        } ?: allFonts.first()
    }

    fun resolveCsFontForWord(primaryFont: String): String {
        val lower = primaryFont.trim().lowercase(Locale.US)
        return when {
            lower.contains("nikosh") -> "Nikosh"
            lower.contains("kalpurush") -> "Kalpurush"
            lower.contains("solaiman") -> "SolaimanLipi"
            lower.contains("siyam") -> "Siyam Rupali"
            lower.contains("adorsho") -> "AdorshoLipi"
            lower.contains("serif") || lower.contains("georgia") ||
                lower.contains("times") || lower.contains("garamond") ||
                lower.contains("palatino") || lower.contains("playfair") ||
                lower.contains("cambria") -> "Noto Serif Bengali"
            lower.contains("hind") -> "Hind Siliguri"
            else -> "Noto Sans Bengali"
        }
    }

    fun applyUserOverrides(
        base: DocxDesignOptions,
        fontId: String,
        presetId: String
    ): DocxDesignOptions {
        val preset = PaperStylePreset.fromId(presetId)
        val hasFontOverride = !fontId.equals("AUTO", ignoreCase = true) && fontId.isNotBlank()
        val hasPresetOverride = preset != PaperStylePreset.AUTO

        if (!hasFontOverride && !hasPresetOverride) return base.normalized()

        val targetBg = if (hasPresetOverride) preset.pageBgHex else base.pageBgHex
        val targetAccent = if (hasPresetOverride) preset.accentHex else base.accentHex
        val targetBorder = if (hasPresetOverride) preset.borderStyle else base.borderStyle
        val targetFont = when {
            hasFontOverride -> findFont(fontId).wordFontName
            hasPresetOverride && preset.defaultFontId != "AUTO" -> findFont(preset.defaultFontId).wordFontName
            else -> base.fontFamily
        }
        return DocxDesignOptions(
            pageBgHex = targetBg,
            accentHex = targetAccent,
            bannerFillHex = base.bannerFillHex,
            borderStyle = targetBorder,
            fontFamily = targetFont,
            bodyItalic = base.bodyItalic
        ).let {
            DocxDesignOptions.forDocumentTheme(
                theme = if (hasPresetOverride) preset.themeCode else "GENERAL",
                bgHex = it.pageBgHex,
                accentHex = it.accentHex,
                fontFamily = it.fontFamily,
                bodyItalic = it.bodyItalic
            ).copy(borderStyle = targetBorder).normalized()
        }
    }

    fun resolvePdfTypeface(
        context: Context,
        fontFamily: String,
        bold: Boolean = false,
        italic: Boolean = false,
        sampleText: String = ""
    ): Typeface {
        val hasBengali = sampleText.any { it in '\u0980'..'\u09FF' }
        val lower = fontFamily.trim().lowercase(Locale.US)
        val fontRes = when {
            hasBengali && (
                lower.contains("serif") || lower.contains("sutonny") ||
                    lower.contains("times") || lower.contains("georgia") ||
                    lower.contains("garamond") || lower.contains("playfair") ||
                    lower.contains("palatino") || lower.contains("cambria")
                ) -> R.font.noto_serif_bengali
            hasBengali && lower.contains("kalpurush") -> R.font.hind_siliguri
            hasBengali -> R.font.noto_sans_bengali
            lower.contains("playfair") -> R.font.playfair_display
            lower.contains("georgia") || lower.contains("garamond") || lower.contains("palatino") -> R.font.eb_garamond
            lower.contains("times") || lower.contains("cambria") -> R.font.tinos
            lower.contains("courier") || lower.contains("mono") -> R.font.courier_prime
            lower.contains("noto serif") -> R.font.noto_serif_bengali
            lower.contains("noto") || lower.contains("nikosh") || lower.contains("solaiman") -> R.font.noto_sans_bengali
            lower.contains("hind") || lower.contains("kalpurush") -> R.font.hind_siliguri
            else -> R.font.arimo
        }
        val base = runCatching { ResourcesCompat.getFont(context, fontRes) }.getOrNull()
            ?: Typeface.DEFAULT
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Typeface.create(base, style)
    }
}
