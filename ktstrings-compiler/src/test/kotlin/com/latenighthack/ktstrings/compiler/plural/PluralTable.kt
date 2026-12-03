package com.latenighthack.ktstrings.compiler.plural

import com.fasterxml.jackson.databind.ObjectMapper
import com.ibm.icu.text.PluralRules
import com.ibm.icu.util.ULocale
import java.nio.file.Files
import java.nio.file.Path

/**
 * The reference table other renderers (C++, C#) test against: ICU4J's cardinal category for each locale and each of [counts].
 * [categories] maps locale to ICU4J category keywords, parallel to [counts].
 */
class PluralTable(
    val counts: List<Int>,
    val categories: Map<String, List<String>>,
) {
    /** `{"icuVersion": "...", "counts": [...], "categories": {"en": ["other", "one", ...]}}` */
    fun toJson(): String =
        ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(
            linkedMapOf(
                "icuVersion" to
                    com.ibm.icu.util.VersionInfo.ICU_VERSION
                        .toString(),
                "counts" to counts,
                "categories" to categories,
            ),
        )

    fun writeJson(path: Path) {
        path.parent?.let { Files.createDirectories(it) }
        Files.writeString(path, toJson())
    }

    companion object {
        /** 0..1000, 10_000, 100_000, 1_000_000 and Int.MAX_VALUE. */
        val COUNTS: List<Int> = (0..1000).toList() + listOf(10_000, 100_000, 1_000_000, Int.MAX_VALUE)

        fun icuRules(locale: String): PluralRules = PluralRules.forLocale(ULocale.forLanguageTag(locale), PluralRules.PluralType.CARDINAL)

        fun build(locales: List<String>): PluralTable =
            PluralTable(
                COUNTS,
                locales.associateWith { locale ->
                    val rules = icuRules(locale)
                    COUNTS.map { rules.select(it.toDouble()) }
                },
            )
    }
}
