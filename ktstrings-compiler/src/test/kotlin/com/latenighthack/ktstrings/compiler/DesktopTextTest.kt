package com.latenighthack.ktstrings.compiler

import com.latenighthack.ktstrings.ArgumentValue
import com.latenighthack.ktstrings.DesktopEncodable
import com.latenighthack.ktstrings.DesktopText
import com.latenighthack.ktstrings.DiagnosticSink
import com.latenighthack.ktstrings.LiteralText
import com.latenighthack.ktstrings.ServerLiteral
import com.latenighthack.ktstrings.ServerMessage
import com.latenighthack.ktstrings.ServerText
import com.latenighthack.ktstrings.UiText
import com.latenighthack.ktstrings.compiler.qt.QtEmitter
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopTextTest {
    @TempDir lateinit var directory: Path

    private lateinit var loader: URLClassLoader
    private lateinit var messages: Any
    private lateinit var catalog: CompiledCatalog

    private fun lit(value: String) = Token.Literal(value)

    private fun ph(name: String) = Token.Placeholder(name)

    private fun plural(vararg cases: Pair<String, String>) =
        Body.Plural("count", LinkedHashMap(cases.associate { (category, text) -> category to listOf(ph("count"), lit(" $text")) }))

    @BeforeEach
    fun build() {
        val items = listOf(Argument("count", ArgumentType.INT))
        catalog =
            CompiledCatalog(
                Catalog(
                    "app",
                    "en",
                    linkedMapOf(
                        "greeting" to Message("greeting", null, emptyList(), Body.Text(listOf(lit("Hello")))),
                        "farewell" to Message("farewell", null, emptyList(), Body.Text(listOf(lit("Bye")))),
                        // Placeholders appear in the opposite order to declaration.
                        "welcome" to
                            Message(
                                "welcome",
                                null,
                                listOf(Argument("name", ArgumentType.STRING), Argument("shop", ArgumentType.STRING)),
                                Body.Text(listOf(ph("shop"), lit(" greets "), ph("name"))),
                            ),
                        "cart.items" to Message("cart.items", null, items, plural("one" to "item", "other" to "items")),
                    ),
                ),
                mapOf(
                    "fr" to
                        LocaleCatalog(
                            "fr",
                            mapOf(
                                "greeting" to Body.Text(listOf(lit("Bonjour"))),
                                "welcome" to
                                    Body.Text(listOf(ph("name"), lit(" chez "), ph("shop"))),
                            ),
                        ),
                    "en-GB" to LocaleCatalog("en-GB", mapOf("cart.items" to plural("one" to "item", "other" to "items"))),
                    "ar" to
                        LocaleCatalog(
                            "ar",
                            mapOf(
                                "cart.items" to
                                    plural("zero" to "a", "one" to "b", "two" to "c", "few" to "d", "many" to "e", "other" to "f"),
                            ),
                        ),
                    "ru" to
                        LocaleCatalog("ru", mapOf("cart.items" to plural("one" to "a", "few" to "b", "many" to "c", "other" to "d"))),
                    "pl" to
                        LocaleCatalog("pl", mapOf("cart.items" to plural("one" to "a", "few" to "b", "many" to "c", "other" to "d"))),
                ),
                "48",
            )
        KotlinEmitter().emit(
            catalog,
            GenerationOptions(kotlinPackage = "fixture", platforms = setOf("kotlin", "qt", "windows")),
            directory.resolve("out"),
        )
        val generated = directory.resolve("out/kotlin/fixture/Messages.kt")
        val stdlib = Unit::class.java.protectionDomain.codeSource.location.path
        val runtime = UiText::class.java.protectionDomain.codeSource.location.path
        val classes = directory.resolve("classes")
        val diagnostics = ByteArrayOutputStream()
        val result =
            K2JVMCompiler().exec(
                PrintStream(diagnostics),
                "-no-stdlib",
                "-no-reflect",
                "-classpath",
                "$stdlib${File.pathSeparator}$runtime",
                "-d",
                classes.toString(),
                generated.toString(),
            )
        assertEquals(ExitCode.OK, result, diagnostics.toString())
        loader = URLClassLoader(arrayOf(classes.toUri().toURL()), UiText::class.java.classLoader)
        messages = loader.loadClass("fixture.Messages").getField("INSTANCE").get(null)
    }

    private fun message(
        name: String,
        vararg args: Any,
    ): UiText {
        val method = messages.javaClass.methods.first { it.name == name && it.parameterCount == args.size }

        return method.invoke(messages, *args) as UiText
    }

    private fun resolve(
        name: String,
        preferences: List<String>,
        vararg args: Any,
    ) = (message(name, *args) as DesktopEncodable).toDesktopText(preferences)

    private fun items(
        locale: String,
        count: Int,
    ) = resolve("cartItems", listOf(locale), count) as DesktopText.Resource

    private fun server(
        value: ServerText,
        preferences: List<String>,
        fallback: UiText = LiteralText("generic"),
        sink: DiagnosticSink? = null,
    ): DesktopText {
        val method =
            messages.javaClass.methods.first { it.name == "toDesktopText" && it.parameterCount == 4 }

        return method.invoke(messages, value, preferences, fallback, sink) as DesktopText
    }

    @Test
    fun partialTranslationsFallBackToSourceWholeMessage() {
        // "farewell" has no French text, so a French preference gets English.
        assertEquals(DesktopText.Resource("app.farewell", "en", emptyList()), resolve("farewell", listOf("fr-CA")))
        assertEquals(DesktopText.Resource("app.greeting", "fr", emptyList()), resolve("greeting", listOf("fr-CA")))
        assertEquals(DesktopText.Resource("app.greeting", "en", emptyList()), resolve("greeting", listOf("de")))
        assertEquals(DesktopText.Resource("app.greeting", "en", emptyList()), resolve("greeting", emptyList()))
    }

    @Test
    fun preferenceOrderSkipsLocalesTheMessageLacks() {
        assertEquals("fr", (resolve("greeting", listOf("de", "fr-CA", "en")) as DesktopText.Resource).locale)
        assertEquals("en", (resolve("farewell", listOf("de", "fr-CA", "en")) as DesktopText.Resource).locale)
        assertEquals("ru", (items("ru-RU", 1)).locale)
        // fr lacks the plural message, so the next preference decides.
        assertEquals("pl", (resolve("cartItems", listOf("fr", "pl"), 5) as DesktopText.Resource).locale)
    }

    @Test
    fun pluralKeysPerLocale() {
        fun key(
            locale: String,
            count: Int,
        ) = items(locale, count).key

        assertEquals(
            listOf("zero", "one", "two", "few", "few", "many", "many", "other"),
            listOf(0, 1, 2, 3, 10, 11, 99, 100).map {
                key("ar", it).removePrefix("app.cart.items_")
            },
        )
        assertEquals("app.cart.items_one", key("ru", 1))
        assertEquals("app.cart.items_few", key("ru", 2))
        assertEquals("app.cart.items_many", key("ru", 5))
        assertEquals("app.cart.items_one", key("ru", 21))
        assertEquals("app.cart.items_many", key("pl", 5))
        assertEquals("app.cart.items_few", key("pl", 22))
        assertEquals("app.cart.items_one", key("en", 1))
        assertEquals("app.cart.items_other", key("en", 2))
        assertEquals("app.cart.items_other", key("en-GB", 0))
        assertEquals("en-GB", items("en-GB", 1).locale)
    }

    @Test
    fun argumentsFollowDeclarationOrder() {
        val expected =
            DesktopText.Resource(
                "app.welcome",
                "fr",
                listOf(ArgumentValue.StringValue("Ada"), ArgumentValue.StringValue("Shop")),
            )
        assertEquals(expected, resolve("welcome", listOf("fr"), "Ada", "Shop"))
        assertEquals(expected.copy(locale = "en"), resolve("welcome", listOf("en"), "Ada", "Shop"))
        assertEquals(listOf(ArgumentValue.IntValue(7)), items("en", 7).arguments)
    }

    @Test
    fun negativeQuantityIsRejectedAtConstruction() {
        val failure = runCatching { message("cartItems", -1) }.exceptionOrNull()
        assertTrue(failure?.cause is IllegalArgumentException, failure.toString())
    }

    @Test
    fun serverMessages() {
        val reports = mutableListOf<String>()
        val sink = DiagnosticSink { reports += it.code.name }
        val known = ServerMessage("app", "cart.items", mapOf("count" to ArgumentValue.IntValue(3)))
        assertEquals(
            DesktopText.Resource("app.cart.items_few", "ru", listOf(ArgumentValue.IntValue(3))),
            server(known, listOf("ru"), sink = sink),
        )
        assertEquals(
            DesktopText.Resource("app.cart.items_other", "en", listOf(ArgumentValue.IntValue(3))),
            server(known, listOf("fr")),
        )

        val unknown = ServerMessage("app", "nope", emptyMap(), fallbackText = "Server text")
        assertEquals(DesktopText.Literal("Server text"), server(unknown, listOf("en"), sink = sink))
        assertEquals(DesktopText.Literal("generic"), server(ServerMessage("app", "nope", emptyMap()), listOf("en"), sink = sink))
        assertEquals(DesktopText.Literal("Fixed"), server(ServerLiteral("Fixed"), listOf("en")))
        assertEquals(listOf("UNKNOWN_ID", "UNKNOWN_ID"), reports)

        val generic = message("greeting")
        assertEquals(
            DesktopText.Resource("app.greeting", "fr", emptyList()),
            server(ServerMessage("app", "nope", emptyMap()), listOf("fr"), generic),
        )
    }

    @Test
    fun everyProducedKeyExistsInTheQtOutput() {
        QtEmitter().emit(catalog, GenerationOptions(), directory.resolve("qtOut"))

        fun ids(locale: String): Set<String> {
            val file = directory.resolve("qtOut/qt/app_$locale.ts").toFile()
            val nodes =
                DocumentBuilderFactory
                    .newInstance()
                    .newDocumentBuilder()
                    .parse(file)
                    .getElementsByTagName("message")

            return (0 until nodes.length).map { (nodes.item(it) as org.w3c.dom.Element).getAttribute("id") }.toSet()
        }

        val prefixes = listOf("fr-CA", "fr", "de", "ar", "ru", "pl", "en-GB", "en")
        var checked = 0
        for (preference in prefixes) {
            for (count in listOf(0, 1, 2, 3, 4, 5, 10, 11, 12, 21, 22, 25, 100, 101, 102, 111, 1000, Int.MAX_VALUE)) {
                val produced =
                    listOf(
                        resolve("greeting", listOf(preference)),
                        resolve("farewell", listOf(preference)),
                        resolve("welcome", listOf(preference), "a", "b"),
                        resolve("cartItems", listOf(preference), count),
                    )
                for (text in produced) {
                    text as DesktopText.Resource
                    assertTrue(
                        text.key in ids(text.locale),
                        "${text.key} missing for ${text.locale} (preference $preference, count $count)",
                    )
                    checked++
                }
            }
        }
        assertTrue(checked > 100)
    }

    @Test
    fun generatedCodeWithoutDesktopPlatformsIsUnchanged() {
        for (platforms in listOf(setOf("kotlin"), setOf("kotlin", "android", "apple", "react"))) {
            val out = directory.resolve("plain-${platforms.size}")
            KotlinEmitter().emit(catalog, GenerationOptions(kotlinPackage = "fixture", platforms = platforms), out)
            val code = Files.readString(out.resolve("kotlin/fixture/Messages.kt"))
            assertTrue("Desktop" !in code && "CatalogPluralRules" !in code, platforms.toString())
            assertTrue("sealed class CatalogMessage(id: String) : LocalMessage(\"app\", id)\n" in code)
        }
    }
}
