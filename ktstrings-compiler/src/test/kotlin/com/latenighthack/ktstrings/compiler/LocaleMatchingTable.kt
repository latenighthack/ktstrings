package com.latenighthack.ktstrings.compiler

import com.fasterxml.jackson.core.json.JsonWriteFeature
import com.fasterxml.jackson.databind.ObjectMapper
import com.latenighthack.ktstrings.LocaleSelection
import java.nio.file.Files
import java.nio.file.Path

/**
 * The conformance table for "Locale matching" (docs/catalogs.md): `integration/shared/locale-matching.json`.
 * `expected` comes from the Kotlin [LocaleSelection]; the C++, C# and JavaScript tests read the same table.
 * Regenerate with `./gradlew :ktstrings-compiler:generateLocaleMatchingTable`.
 */
object LocaleMatchingTable {
    data class Row(
        val preferences: List<String>,
        val available: List<String>,
        val source: String,
        val expected: String,
    )

    private val catalog = listOf("en", "de", "fr", "fr-CA", "he", "id", "yi", "jv", "ro", "zh-Hant", "pt-BR", "ast", "es-419")
    private val deprecatedCatalog = listOf("en", "iw", "in", "ji", "jw", "mo")

    private fun row(
        expected: String,
        vararg preferences: String,
        available: List<String> = catalog,
    ) = Row(preferences.toList(), available, "en", expected)

    /** Hand-written expectations: they state the rule, and the test holds Kotlin to them. */
    val rules: List<Row> =
        buildList {
            // Deprecated language codes, in the preference and in the catalog.
            for ((old, new) in listOf("iw" to "he", "in" to "id", "ji" to "yi", "jw" to "jv", "mo" to "ro")) {
                add(row(new, old))
                add(row(new, "${old.uppercase()}_XX"))
                add(row(old, new, available = deprecatedCatalog))
                add(row(old, "$new-XX", available = deprecatedCatalog))
                add(row(old, old, available = deprecatedCatalog))
                // Both spellings shipped: the current one wins, in either order.
                add(row(new, old, available = listOf("en", old, new)))
                add(row(new, old, available = listOf("en", new, old)))
            }
            add(row("IW-il", "he-IL", available = listOf("en", "IW-il")))
            add(row("en", "fr-iw", available = listOf("en", "he")))
            // Case, underscores, ASCII whitespace.
            add(row("fr-CA", "FR-ca"))
            add(row("fr-CA", "fr_CA"))
            add(row("pt-BR", "  pt_br\t\r\n"))
            add(row("fr", "\u000b\u000cfr "))
            add(row("En-gb", "en-GB", available = listOf("En-gb", "en")))
            add(row("en", " fr"))
            add(row("en", "fr "))
            add(row("en", "\u001cfr"))
            add(row("en", "fr -CA"))
            // Extensions and private use are dropped.
            add(row("de", "de-DE-u-co-phonebk"))
            add(row("fr-CA", "fr-CA-u-nu-arab"))
            add(row("fr", "fr-x-private"))
            add(row("fr", "fr-a-b"))
            add(row("he", "iw-IL-u-ca-hebrew"))
            // Truncation and well-formed tags that are merely unknown.
            add(row("fr", "fr-BE"))
            add(row("zh-Hant", "zh-Hant-TW"))
            add(row("en", "zh-TW"))
            add(row("ast", "ast-ES"))
            add(row("es-419", "es-419"))
            add(row("de", "de-Latn-DE-1996-abcdefgh"))
            add(row("en", "abcde"))
            add(row("en", "abcdefgh-fr"))
            add(row("en", "und"))
            // Malformed preferences match nothing, even where truncation or extension removal would have found a tag.
            for (bad in listOf(
                "",
                " ",
                "-",
                "_",
                "fr-",
                "-fr",
                "fr--CA",
                "fr__CA",
                "fr-!!",
                "fr-CA!",
                "fr CA",
                "fr.UTF-8",
                "fr-é",
                "fŕ",
                "x-private",
                "i-klingon",
                "f",
                "frfr",
                "abcdefghi",
                "fr-abcdefghi",
                "fr-u-abcdefghi",
                "fr-x-",
                "f1",
                "419",
                "*",
            )) {
                add(row("en", bad))
                add(row("de", bad, "de"))
            }
            // Preference lists: the first preference that matches anything wins.
            add(row("en"))
            add(row("fr", "fr", "de"))
            add(row("de", "ja", "es-MX", "de-AT", "fr"))
            add(row("fr-CA", "fr-CA", "fr"))
            add(row("he", "fr--CA", "iw", "de"))
            add(row("fr", "fr-!!", "x-private", "", "fr-Latn", "de"))
            add(row("en", "ja", "fr-!!", "ko"))
            add(row("en", "en-US", "fr"))
            add(Row(listOf("ja"), catalog, "sv", "sv"))
            add(Row(listOf("fr-!!"), catalog, "sv", "sv"))
            add(row("en", "fr", available = emptyList()))
        }

    private val requests =
        listOf(
            "de",
            "de-DE",
            "de_DE",
            "DE-de",
            " de ",
            "de-Latn-DE",
            "en",
            "en-GB",
            "en_GB",
            "en-gb",
            "EN-GB-oed",
            "en-GB-x-private",
            "en-u-ca-gregory",
            "x-private",
            "zh",
            "zh-Hant",
            "zh-Hant-TW",
            "zh-TW",
            "pt-BR",
            "pt",
            "fr",
            "fr-CA",
            "",
            "-",
            "de--DE",
            "a-b",
            "de-x",
            "sr-Latn-RS",
            "ar-EG",
            "he",
            "iw",
            "no-NO",
        )
    private val availableSets =
        listOf(
            listOf("en", "de"),
            listOf("en", "en-GB", "de"),
            listOf("En-gb", "en"),
            listOf("en", "zh-Hant", "zh"),
            listOf("en", "pt-BR"),
            listOf("en", "fr-CA", "fr"),
            listOf("en", "he"),
            listOf("en"),
            emptyList(),
        )
    private val preferenceLists =
        listOf(
            emptyList(),
            listOf("fr", "de-AT"),
            listOf("en-GB", "de"),
            listOf("fr", "es", "en"),
            listOf("x-private", "de"),
            listOf("", "de"),
            listOf("zh-Hans-CN", "zh-Hant-TW"),
            listOf("pt", "pt-BR"),
            listOf("DE_de", "en"),
            listOf("fr-CA", "fr", "en-GB"),
        )

    /** The hand-written rows followed by a cross product whose expectations are whatever Kotlin computes. */
    fun rows(): List<Row> =
        rules.map { it.computed() } +
            availableSets.flatMap { available ->
                (requests.map { listOf(it) } + preferenceLists).flatMap { preferences ->
                    listOf("en", "xx").map { Row(preferences, available, it, "").computed() }
                }
            }

    fun Row.computed(): Row = copy(expected = LocaleSelection.select(preferences, available, source))

    /** One row per line, non-ASCII escaped. */
    fun json(): String {
        val mapper = ObjectMapper()
        mapper.factory.configure(JsonWriteFeature.ESCAPE_NON_ASCII.mappedFeature(), true)

        return rows().joinToString(",\n", "{\"cases\": [\n", "\n]}\n") { row ->
            mapper.writeValueAsString(
                linkedMapOf(
                    "preferences" to row.preferences,
                    "available" to row.available,
                    "source" to row.source,
                    "expected" to row.expected,
                ),
            )
        }
    }
}

fun main(arguments: Array<String>) {
    Files.writeString(Path.of(arguments[0]), LocaleMatchingTable.json())
}
