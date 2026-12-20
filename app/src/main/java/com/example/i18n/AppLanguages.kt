package com.example.i18n

import android.text.TextUtils
import android.view.View
import java.text.Collator
import java.util.Locale

data class AppLanguage(
    val code: String,
    val nativeName: String,
    val arabicName: String,
    val englishName: String,
    val isRtl: Boolean
)

object AppLanguages {
    private val rtlCodes = setOf(
        "ar", "fa", "he", "iw", "ur", "ps", "sd", "ug", "yi", "dv", "ku", "ckb", "syr", "arc"
    )

    private val arabicLocale = Locale.forLanguageTag("ar")
    private val englishLocale = Locale.forLanguageTag("en")

    /**
     * Normalizes legacy Java ISO codes so UI displays standard ISO 639-1 codes.
     */
    private fun normalizeCode(raw: String): String {
        return when (raw.lowercase(Locale.ROOT)) {
            "iw" -> "he"
            "in" -> "id"
            "ji" -> "yi"
            else -> raw.lowercase(Locale.ROOT)
        }
    }

    /**
     * Returns ALL world languages (ISO 639-1) ordered strictly as requested:
     * 1. Arabic ("ar")
     * 2. English ("en")
     * 3. All remaining world languages sorted alphabetically according to the active UI language.
     */
    fun getAllLanguages(sortByLanguageCode: String = "ar"): List<AppLanguage> {
        val seen = LinkedHashSet<String>()
        val rawCodes = mutableListOf<String>()

        // Always put Arabic first and English second
        seen.add("ar")
        seen.add("en")

        for (iso in Locale.getISOLanguages()) {
            val code = normalizeCode(iso)
            if (code.length == 2 && seen.add(code)) {
                rawCodes.add(code)
            }
        }

        val arabicLang = buildLanguage("ar")
        val englishLang = buildLanguage("en")
        val others = rawCodes
            .map { buildLanguage(it) }
            .filter { it.nativeName.isNotBlank() && it.englishName.isNotBlank() }

        val sortLocale = if (sortByLanguageCode == "ar") arabicLocale else Locale.forLanguageTag(sortByLanguageCode)
        val collator = Collator.getInstance(sortLocale).apply {
            strength = Collator.PRIMARY
        }

        val sortedOthers = others.sortedWith { a, b ->
            val keyA = if (sortByLanguageCode == "ar") a.arabicName else a.englishName
            val keyB = if (sortByLanguageCode == "ar") b.arabicName else b.englishName
            collator.compare(keyA, keyB)
        }

        return listOf(arabicLang, englishLang) + sortedOthers
    }

    private fun buildLanguage(code: String): AppLanguage {
        val locale = Locale.forLanguageTag(code)
        val nativeRaw = locale.getDisplayLanguage(locale).ifBlank { code.uppercase(Locale.ROOT) }
        val arRaw = locale.getDisplayLanguage(arabicLocale).ifBlank { nativeRaw }
        val enRaw = locale.getDisplayLanguage(englishLocale).ifBlank { nativeRaw }

        val nativeFormatted = nativeRaw.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(locale) else it.toString()
        }
        val enFormatted = enRaw.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(englishLocale) else it.toString()
        }

        val detectedRtl = code in rtlCodes ||
            TextUtils.getLayoutDirectionFromLocale(locale) == View.LAYOUT_DIRECTION_RTL

        return AppLanguage(
            code = code,
            nativeName = nativeFormatted,
            arabicName = arRaw,
            englishName = enFormatted,
            isRtl = detectedRtl
        )
    }

    fun findByCode(code: String): AppLanguage {
        val normalized = normalizeCode(code)
        return buildLanguage(normalized)
    }

    fun isRtl(code: String): Boolean {
        val normalized = normalizeCode(code)
        if (normalized in rtlCodes) return true
        return TextUtils.getLayoutDirectionFromLocale(Locale.forLanguageTag(normalized)) ==
            View.LAYOUT_DIRECTION_RTL
    }

    fun matchesQuery(lang: AppLanguage, query: String): Boolean {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return true
        return lang.code.lowercase(Locale.ROOT).contains(q) ||
            lang.nativeName.lowercase(Locale.ROOT).contains(q) ||
            lang.arabicName.lowercase(Locale.ROOT).contains(q) ||
            lang.englishName.lowercase(Locale.ROOT).contains(q)
    }
}
