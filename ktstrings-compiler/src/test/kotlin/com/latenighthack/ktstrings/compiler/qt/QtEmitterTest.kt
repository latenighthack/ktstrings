package com.latenighthack.ktstrings.compiler.qt

import com.latenighthack.ktstrings.compiler.Argument
import com.latenighthack.ktstrings.compiler.ArgumentType
import com.latenighthack.ktstrings.compiler.Body
import com.latenighthack.ktstrings.compiler.Catalog
import com.latenighthack.ktstrings.compiler.CatalogException
import com.latenighthack.ktstrings.compiler.CompiledCatalog
import com.latenighthack.ktstrings.compiler.GenerationOptions
import com.latenighthack.ktstrings.compiler.LocaleCatalog
import com.latenighthack.ktstrings.compiler.Message
import com.latenighthack.ktstrings.compiler.Token
import java.nio.file.Files
import java.nio.file.Path
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QtEmitterTest {
    private fun lit(s: String) = Token.Literal(s)

    private fun ph(s: String) = Token.Placeholder(s)

    private fun text(vararg t: Token) = Body.Text(t.toList())

    private fun arg(
        n: String,
        t: ArgumentType = ArgumentType.STRING,
    ) = Argument(n, t)

    private fun catalog(
        messages: List<Message>,
        translations: Map<String, Map<String, Body>> = emptyMap(),
        namespace: String = "shop",
        source: String = "en",
    ) = CompiledCatalog(
        Catalog(namespace, source, LinkedHashMap(messages.associateBy { it.id })),
        LinkedHashMap(translations.mapValues { LocaleCatalog(it.key, it.value) }),
        "47",
    )

    private fun run(
        c: CompiledCatalog,
        name: String,
    ): Path {
        val out = Path.of("build/qtEmitterTest/$name")
        out.toFile().deleteRecursively()
        QtEmitter().emit(c, GenerationOptions(), out)
        return out.resolve("qt")
    }

    /** Parses the file as XML and returns id -> translation, proving the output is well formed. */
    private fun translations(file: Path): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file.toFile())
        val nodes = doc.getElementsByTagName("message")
        return (0 until nodes.length).associate {
            val m = nodes.item(it) as org.w3c.dom.Element
            m.getAttribute("id") to m.getElementsByTagName("translation").item(0).textContent
        }
    }

    private val welcome = Message("welcome", null, listOf(arg("name"), arg("shop")), text(lit("Hi "), ph("name"), lit(" @ "), ph("shop")))
    private val items =
        Message(
            "cart.items",
            null,
            listOf(arg("count", ArgumentType.INT)),
            Body.Plural(
                "count",
                linkedMapOf(
                    "other" to listOf(ph("count"), lit(" items")),
                    "one" to listOf(ph("count"), lit(" item")),
                ),
            ),
        )

    @Test
    fun argumentsReorderRepeatOmit() {
        val c =
            catalog(
                listOf(welcome),
                mapOf(
                    "de" to mapOf("welcome" to text(ph("shop"), lit(": "), ph("name"), lit(" "), ph("name"))),
                    "fr" to mapOf("welcome" to text(lit("Salut "), ph("shop"))),
                ),
            )
        val out = run(c, "args")
        assertEquals("Hi %1 @ %2", translations(out.resolve("shop_en.ts"))["shop.welcome"])
        assertEquals("%2: %1 %1", translations(out.resolve("shop_de.ts"))["shop.welcome"])
        assertEquals("Salut %2", translations(out.resolve("shop_fr.ts"))["shop.welcome"])
    }

    @Test
    fun escapesPercentBracesAndXmlEntities() {
        val m = Message("lit", null, listOf(arg("n")), text(lit("100% {x} <b>&\"'</b> "), ph("n"), lit("%1\r\n")))
        val file = run(catalog(listOf(m)), "escape").resolve("shop_en.ts")
        assertEquals("100%% {x} <b>&\"'</b> %1%%1\r\n", translations(file)["shop.lit"])
        val raw = Files.readString(file)
        assertContains(raw, "100%% {x} &lt;b&gt;&amp;&quot;&apos;&lt;/b&gt; %1%%1&#13;")
        assertTrue(raw.startsWith("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<!DOCTYPE TS>\n"))
    }

    @Test
    fun placeholderFollowedByDigitIsZeroPadded() {
        val m = Message("d", null, listOf(arg("n")), text(ph("n"), lit("2 left")))
        assertEquals("%012 left", translations(run(catalog(listOf(m)), "digit").resolve("shop_en.ts"))["shop.d"])
    }

    @Test
    fun rejectsCharactersInvalidInXml() {
        val m = Message("bad", null, emptyList(), text(lit("a\u0001b")))
        val e = assertFailsWith<CatalogException> { run(catalog(listOf(m)), "invalid") }
        assertEquals("QT_INVALID_XML_CHARACTER", e.code)
        val lone = Message("bad", null, emptyList(), text(lit("a\uD800b")))
        assertFailsWith<CatalogException> { run(catalog(listOf(lone)), "invalid2") }
        val astral = Message("ok", null, emptyList(), text(lit("😀 é")))
        assertEquals("😀 é", translations(run(catalog(listOf(astral)), "astral").resolve("shop_en.ts"))["shop.ok"])
    }

    @Test
    fun pluralKeysPerCategory() {
        val c = catalog(listOf(items))
        val t = translations(run(c, "plural").resolve("shop_en.ts"))
        assertEquals(listOf("shop.cart.items_one", "shop.cart.items_other"), t.keys.toList())
        assertEquals("%1 item", t["shop.cart.items_one"])
        assertEquals("%1 items", t["shop.cart.items_other"])
    }

    @Test
    fun everyLocaleAndSourceLocalePresentWithQtLanguageTags() {
        val c =
            catalog(
                listOf(welcome),
                mapOf("en-GB" to mapOf("welcome" to text(lit("Hello"))), "pt-BR" to mapOf("welcome" to text(lit("Oi")))),
            )
        val out = run(c, "locales")
        assertEquals(
            listOf("shop_en-GB.ts", "shop_en.ts", "shop_pt-BR.ts"),
            Files.list(out).use { s ->
                s
                    .map { it.fileName.toString() }
                    .filter { it.endsWith(".ts") }
                    .sorted()
                    .toList()
            },
        )
        val gb = Files.readString(out.resolve("shop_en-GB.ts"))
        assertContains(gb, "language=\"en_GB\" sourcelanguage=\"en\"")
        assertContains(Files.readString(out.resolve("shop_en.ts")), "language=\"en\" sourcelanguage=\"en\"")
    }

    @Test
    fun partialTranslationsOmitMissingMessagesAndCategories() {
        val extra = Message("bye", null, emptyList(), text(lit("Bye")))
        val c =
            catalog(
                listOf(welcome, items, extra),
                mapOf(
                    "de" to
                        mapOf(
                            "bye" to text(lit("Tschüss")),
                            "cart.items" to Body.Plural("count", linkedMapOf("other" to listOf(ph("count"), lit(" Artikel")))),
                        ),
                ),
            )
        val t = translations(run(c, "partial").resolve("shop_de.ts"))
        assertEquals(listOf("shop.cart.items_other", "shop.bye"), t.keys.toList().sortedBy { it != "shop.cart.items_other" })
        assertFalse("shop.welcome" in t)
        assertFalse("shop.cart.items_one" in t)
    }

    @Test
    fun manifestAndDeterministicOutput() {
        val c = catalog(listOf(welcome, items), mapOf("de" to mapOf("welcome" to text(lit("Hallo")))))
        val a = run(c, "det1")
        val b = run(c, "det2")
        val names = Files.list(a).use { s -> s.map { it.fileName.toString() }.sorted().toList() }
        assertEquals(listOf("generated", "ktstrings-qt.json", "runtime", "shop_de.ts", "shop_en.ts"), names)
        names
            .filter {
                Files.isRegularFile(a.resolve(it))
            }.forEach { assertEquals(Files.readString(a.resolve(it)), Files.readString(b.resolve(it))) }
        val manifest = Files.readString(a.resolve("ktstrings-qt.json"))
        assertContains(manifest, "\"namespace\":\"shop\"")
        assertContains(manifest, "\"selector\":\"count\"")
        assertContains(manifest, "\"locales\":[\"en\",\"de\"]")
    }
}
