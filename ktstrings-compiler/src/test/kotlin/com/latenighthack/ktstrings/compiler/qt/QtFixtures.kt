package com.latenighthack.ktstrings.compiler.qt

import com.fasterxml.jackson.databind.ObjectMapper
import com.latenighthack.ktstrings.LocaleSelection
import com.latenighthack.ktstrings.compiler.Argument
import com.latenighthack.ktstrings.compiler.ArgumentType
import com.latenighthack.ktstrings.compiler.Body
import com.latenighthack.ktstrings.compiler.Catalog
import com.latenighthack.ktstrings.compiler.CompiledCatalog
import com.latenighthack.ktstrings.compiler.GenerationOptions
import com.latenighthack.ktstrings.compiler.LocaleCatalog
import com.latenighthack.ktstrings.compiler.Message
import com.latenighthack.ktstrings.compiler.Token
import com.latenighthack.ktstrings.compiler.plural.PluralTable
import java.nio.file.Files
import java.nio.file.Path

/** Fixture catalogs for the ktstrings-qt Qt Test project (see `generateQtTestFixtures`). */
object QtFixtures {
    /** The T02 plural-test locale set. */
    val PLURAL_LOCALES = listOf("en", "en-GB", "fr", "ar", "ru", "pl", "ja", "cy", "lt", "lv", "ga", "mt", "sl", "he", "br", "gv", "kw")

    private fun lit(s: String) = Token.Literal(s)

    private fun ph(s: String) = Token.Placeholder(s)

    private fun text(vararg t: Token) = Body.Text(t.toList())

    private fun str(name: String) = Argument(name, ArgumentType.STRING)

    private fun int(name: String) = Argument(name, ArgumentType.INT)

    private fun plural(
        selector: String,
        vararg cases: Pair<String, List<Token>>,
    ) = Body.Plural(selector, LinkedHashMap(cases.toMap()))

    private val many = (1..11).map { "a$it" }

    private val messages =
        listOf(
            Message("welcome", "Greets a visitor", listOf(str("name"), str("shop")), text(lit("Hi "), ph("name"), lit(" @ "), ph("shop"))),
            Message("plain", null, emptyList(), text(lit("Hello"))),
            Message(
                "cart.items",
                null,
                listOf(int("count")),
                plural(
                    "count",
                    "one" to listOf(ph("count"), lit(" item")),
                    "other" to listOf(ph("count"), lit(" items")),
                ),
            ),
            Message("percent", null, listOf(int("value")), text(ph("value"), lit("% off, 100% sure"))),
            Message("digits", null, listOf(int("n")), text(ph("n"), lit("1st place"))),
            Message("twice", null, listOf(str("name")), text(ph("name"), lit(" and "), ph("name"))),
            Message("omitted", null, listOf(str("a"), str("b")), text(lit("both "), ph("a"), lit(" "), ph("b"))),
            Message(
                "eleven",
                null,
                many.map { str(it) },
                text(
                    *many
                        .flatMapIndexed { i, n ->
                            if (i ==
                                0
                            ) {
                                listOf(ph(n))
                            } else {
                                listOf(lit("-"), ph(n))
                            }
                        }.toTypedArray(),
                ),
            ),
            Message("only.english", null, emptyList(), text(lit("English only"))),
            Message("class", null, listOf(str("new")), text(lit("keyword "), ph("new"))),
            Message("inject", null, listOf(str("a"), str("b")), text(ph("a"), lit("|"), ph("b"))),
        )

    private fun arabic(
        selector: String,
        suffix: String,
    ) = plural(
        selector,
        "zero" to listOf(ph(selector), lit(" zero$suffix")),
        "one" to listOf(ph(selector), lit(" one$suffix")),
        "two" to listOf(ph(selector), lit(" two$suffix")),
        "few" to listOf(ph(selector), lit(" few$suffix")),
        "many" to listOf(ph(selector), lit(" many$suffix")),
        "other" to listOf(ph(selector), lit(" other$suffix")),
    )

    /** Namespace `shop`; source `en`; `de` full-ish with reordering, `en-GB` partial, `ar` six plural forms. */
    val shop: CompiledCatalog =
        CompiledCatalog(
            Catalog("shop", "en", LinkedHashMap(messages.associateBy { it.id })),
            linkedMapOf(
                "de" to
                    LocaleCatalog(
                        "de",
                        mapOf(
                            "welcome" to text(lit("Willkommen bei "), ph("shop"), lit(", "), ph("name"), lit("!")),
                            "plain" to text(lit("Hallo")),
                            "cart.items" to
                                plural(
                                    "count",
                                    "one" to listOf(ph("count"), lit(" Artikel")),
                                    "other" to listOf(ph("count"), lit(" Artikel")),
                                ),
                            "percent" to text(ph("value"), lit("% Rabatt, 100% sicher")),
                            "digits" to text(ph("n"), lit("1. Platz")),
                            "twice" to text(ph("name"), lit(", "), ph("name")),
                            "omitted" to text(lit("nur "), ph("b")),
                            "eleven" to text(ph("a11"), lit("<"), ph("a1")),
                            "class" to text(lit("Schlüsselwort "), ph("new")),
                            "inject" to text(ph("a"), lit(" / "), ph("b")),
                        ),
                    ),
                "en-GB" to
                    LocaleCatalog(
                        "en-GB",
                        mapOf(
                            "welcome" to text(lit("Hello "), ph("name"), lit(" at "), ph("shop")),
                            "cart.items" to
                                plural(
                                    "count",
                                    "one" to listOf(ph("count"), lit(" item (GB)")),
                                    "other" to listOf(ph("count"), lit(" items (GB)")),
                                ),
                        ),
                    ),
                "ar" to LocaleCatalog("ar", mapOf("cart.items" to arabic("count", ""))),
            ),
            "48",
        )

    /** An empty catalog that ships every plural-test locale, for the C++ plural equivalence test. */
    val pluralOnly: CompiledCatalog =
        CompiledCatalog(
            Catalog("pluralfix", PLURAL_LOCALES.first(), linkedMapOf()),
            PLURAL_LOCALES.drop(1).associateWith { LocaleCatalog(it, emptyMap()) },
            "48",
        )

    fun generate(output: Path) {
        output.toFile().deleteRecursively()
        Files.createDirectories(output)
        QtEmitter().emit(shop, GenerationOptions(), output.resolve("shop"))
        QtEmitter(context = shop.source.namespace).emit(shop, GenerationOptions(), output.resolve("shopns"))
        QtEmitter().emit(pluralOnly, GenerationOptions(), output.resolve("plural"))
        PluralTable.build(PLURAL_LOCALES).writeJson(output.resolve("plural-table.json"))
        Files.writeString(
            output.resolve("selection-cases.json"),
            ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(selectionCases()),
        )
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

    private const val NONE = "\u0000none"

    /** Expectations computed by the Kotlin [LocaleSelection]; the C++ port must agree. */
    fun selectionCases(): Map<String, Any> {
        val single =
            availableSets.flatMap { available ->
                listOf("en", "xx").flatMap { source ->
                    requests.map { requested ->
                        mapOf(
                            "requested" to requested,
                            "available" to available,
                            "source" to source,
                            "expected" to LocaleSelection.select(requested, available, source),
                        )
                    }
                }
            }
        val lists =
            availableSets.flatMap { available ->
                preferenceLists.map { preferences ->
                    val winner = preferences.firstNotNullOfOrNull { p -> LocaleSelection.select(p, available, NONE).takeIf { it != NONE } }
                    mapOf("preferences" to preferences, "available" to available, "source" to "en", "expected" to (winner ?: "en"))
                }
            }
        return mapOf("single" to single, "lists" to lists)
    }
}

fun main(arguments: Array<String>) {
    QtFixtures.generate(Path.of(arguments[0]))
}
