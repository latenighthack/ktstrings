package com.latenighthack.ktstrings.compiler.windows

import com.fasterxml.jackson.databind.ObjectMapper
import com.latenighthack.ktstrings.compiler.Argument
import com.latenighthack.ktstrings.compiler.ArgumentType
import com.latenighthack.ktstrings.compiler.Body
import com.latenighthack.ktstrings.compiler.Catalog
import com.latenighthack.ktstrings.compiler.CompiledCatalog
import com.latenighthack.ktstrings.compiler.GenerationOptions
import com.latenighthack.ktstrings.compiler.LocaleCatalog
import com.latenighthack.ktstrings.compiler.LocaleMatchingTable
import com.latenighthack.ktstrings.compiler.Message
import com.latenighthack.ktstrings.compiler.Token
import com.latenighthack.ktstrings.compiler.plural.PluralTable
import java.nio.file.Files
import java.nio.file.Path

/**
 * Fixtures for the C# tests in `ktstrings-winui/` (also produced by the Gradle task `generateWindowsTestFixtures`).
 *
 * Output directory layout:
 * - `plural-table.json`: the ICU4J [PluralTable] (the same one the Kotlin rules are tested against) for [PLURAL_LOCALES].
 * - `locale-matching.json`: the [LocaleMatchingTable].
 * - `resource-names.json`: `[{"key": ..., "name": WindowsNames.resourceName(key)}]`.
 * - `shop/windows/...`: the emitter output (.resw, manifest, generated C#) for a small catalog with arguments, plurals and translations.
 * - `plurals/windows/...`: output for a catalog that ships every locale in [PLURAL_LOCALES] (generated C# plural rules).
 */
object WindowsTestFixtures {
    val PLURAL_LOCALES = listOf("en", "en-GB", "fr", "ar", "ru", "pl", "ja", "cy", "lt", "lv", "ga", "mt", "sl", "he", "br", "gv", "kw")

    val RESOURCE_KEYS =
        listOf(
            "shop.welcome",
            "shop.items.count_one",
            "shop.items.count_other",
            "checkout.itemCount_one",
            "a.B_c",
            "Z",
            "_",
            "__",
            "a_0",
            "a.0",
            "ns.x9",
            "App.Title.Long_Name_other",
        )

    private fun text(vararg tokens: Token) = Body.Text(tokens.toList())

    private fun lit(value: String) = Token.Literal(value)

    private fun ph(name: String) = Token.Placeholder(name)

    private fun shop(): CompiledCatalog {
        val messages =
            listOf(
                Message(
                    "welcome",
                    null,
                    listOf(Argument("name", ArgumentType.STRING), Argument("count", ArgumentType.INT)),
                    text(lit("Hi "), ph("name"), lit(", "), ph("count"), lit(" new")),
                ),
                Message(
                    "items.count",
                    "Number of items",
                    listOf(Argument("count", ArgumentType.INT)),
                    Body.Plural(
                        "count",
                        linkedMapOf(
                            "one" to listOf(ph("count"), lit(" item")),
                            "other" to listOf(ph("count"), lit(" items")),
                        ),
                    ),
                ),
                Message("literal.syntax", null, emptyList(), text(lit("100% {x} & <b>"))),
                // Names that need C# identifier care: keyword argument, parameter named like a local, member-name collision.
                Message(
                    "keywords",
                    null,
                    listOf(
                        Argument("class", ArgumentType.STRING),
                        Argument("locale", ArgumentType.STRING),
                        Argument("string", ArgumentType.INT),
                    ),
                    text(ph("class"), lit("/"), ph("locale"), lit("/"), ph("string")),
                ),
                Message("resolver", null, emptyList(), text(lit("resolver message"))),
            )
        return CompiledCatalog(
            Catalog("shop", "en", LinkedHashMap(messages.associateBy { it.id })),
            mapOf(
                "de" to
                    LocaleCatalog(
                        "de",
                        mapOf(
                            "welcome" to text(ph("count"), lit(" neu: Hallo "), ph("name"), lit(" ("), ph("count"), lit(")")),
                            "items.count" to
                                Body.Plural(
                                    "count",
                                    linkedMapOf(
                                        "one" to listOf(ph("count"), lit(" Artikel")),
                                        "other" to listOf(ph("count"), lit(" Artikel")),
                                    ),
                                ),
                        ),
                    ),
                "ru" to
                    LocaleCatalog(
                        "ru",
                        mapOf(
                            "items.count" to
                                Body.Plural(
                                    "count",
                                    linkedMapOf(
                                        "one" to listOf(ph("count"), lit(" предмет")),
                                        "few" to listOf(ph("count"), lit(" предмета")),
                                        "many" to listOf(ph("count"), lit(" предметов")),
                                        "other" to listOf(ph("count"), lit(" предмета")),
                                    ),
                                ),
                        ),
                    ),
                "ar" to LocaleCatalog("ar", mapOf("welcome" to text(lit("مرحبا "), ph("name"), lit(" "), ph("count")))),
            ),
            "47",
        )
    }

    private fun plurals(): CompiledCatalog =
        CompiledCatalog(
            Catalog("plurals", PLURAL_LOCALES.first(), linkedMapOf()),
            PLURAL_LOCALES.drop(1).associateWith { LocaleCatalog(it, emptyMap()) },
            "47",
        )

    fun write(directory: Path) {
        Files.createDirectories(directory)
        PluralTable.build(PLURAL_LOCALES).writeJson(directory.resolve("plural-table.json"))
        Files.writeString(directory.resolve("locale-matching.json"), LocaleMatchingTable.json())
        val mapper = ObjectMapper()
        Files.writeString(
            directory.resolve("resource-names.json"),
            mapper.writerWithDefaultPrettyPrinter().writeValueAsString(
                RESOURCE_KEYS.map { linkedMapOf("key" to it, "name" to WindowsNames.resourceName(it)) },
            ),
        )
        WindowsEmitter().emit(shop(), GenerationOptions(platforms = setOf("kotlin", "windows")), directory.resolve("shop"))
        WindowsEmitter().emit(plurals(), GenerationOptions(platforms = setOf("kotlin", "windows")), directory.resolve("plurals"))
    }
}

fun main(args: Array<String>) {
    require(args.size == 1) { "usage: <output directory>" }
    val directory = Path.of(args[0])
    if (Files.exists(directory)) directory.toFile().deleteRecursively()
    WindowsTestFixtures.write(directory)
    println("Wrote Windows test fixtures to $directory")
}
