package com.latenighthack.ktstrings.compiler.windows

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
import org.w3c.dom.Element
import java.nio.file.Files
import java.nio.file.Path
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowsEmitterTest {
    private fun text(vararg tokens: Token) = Body.Text(tokens.toList())

    private fun lit(value: String) = Token.Literal(value)

    private fun ph(name: String) = Token.Placeholder(name)

    private val greeting =
        Message(
            "welcome",
            null,
            listOf(Argument("name", ArgumentType.STRING), Argument("count", ArgumentType.INT)),
            text(lit("Hi "), ph("name"), lit(" "), ph("count")),
        )
    private val plural =
        Message(
            "items.count",
            null,
            listOf(Argument("count", ArgumentType.INT)),
            Body.Plural(
                "count",
                linkedMapOf("one" to listOf(ph("count"), lit(" item")), "other" to listOf(ph("count"), lit(" items"))),
            ),
        )
    private val syntax = Message("literal.Syntax", null, emptyList(), text(lit("100% {x} & <b>\"q\" 'a' ]]> \r\n\t")))

    private fun catalog(
        translations: Map<String, LocaleCatalog> = emptyMap(),
        vararg messages: Message = arrayOf(greeting, plural, syntax),
    ) = CompiledCatalog(Catalog("shop", "en", LinkedHashMap(messages.associateBy { it.id })), translations, "47")

    private fun emit(
        c: CompiledCatalog,
        name: String = "t",
    ): Path {
        val out = Files.createTempDirectory("resw$name")
        WindowsEmitter().emit(c, GenerationOptions(), out)
        return out
    }

    private fun parse(path: Path): Map<String, String> {
        val factory = DocumentBuilderFactory.newInstance()
        val doc = factory.newDocumentBuilder().parse(path.toFile())
        val nodes = doc.getElementsByTagName("data")
        return (0 until nodes.length).associate {
            val e = nodes.item(it) as Element
            assertEquals("preserve", e.getAttribute("xml:space"))
            e.getAttribute("name") to e.getElementsByTagName("value").item(0).textContent
        }
    }

    private fun resw(
        out: Path,
        locale: String,
    ) = parse(out.resolve("windows/Strings/$locale/Resources.resw"))

    private fun n(key: String) = WindowsNames.resourceName(key)

    private val full =
        catalog(
            mapOf(
                "fr" to
                    LocaleCatalog(
                        "fr",
                        mapOf(
                            "welcome" to text(ph("count"), lit(" fois pour "), ph("name"), lit(" ("), ph("count"), lit(")")),
                            "items.count" to
                                Body.Plural(
                                    "count",
                                    linkedMapOf(
                                        "one" to listOf(ph("count"), lit(" article")),
                                        "many" to listOf(lit("beaucoup")),
                                    ),
                                ),
                        ),
                    ),
                "de-AT" to LocaleCatalog("de-AT", mapOf("welcome" to text(lit("Hallo")))),
            ),
        )

    @Test
    fun argumentsReorderRepeatAndOmit() {
        val out = emit(full)
        assertEquals("Hi {0} {1}", resw(out, "en").getValue(n("shop.welcome")))
        assertEquals("{1} fois pour {0} ({1})", resw(out, "fr").getValue(n("shop.welcome")))
        assertEquals("Hallo", resw(out, "de-AT").getValue(n("shop.welcome")))
    }

    @Test
    fun escapesPercentBracesAndXmlEntities() {
        val out = emit(full)
        assertEquals("100% {{x}} & <b>\"q\" 'a' ]]> \r\n\t", resw(out, "en").getValue(n("shop.literal.Syntax")))
        val raw = Files.readString(out.resolve("windows/Strings/en/Resources.resw"))
        assertTrue("100% {{x}} &amp; &lt;b&gt;" in raw)
        assertTrue("&#13;" in raw)
    }

    @Test
    fun pluralKeysPerCategory() {
        val out = emit(full)
        assertEquals(
            setOf(n("shop.items.count_one"), n("shop.items.count_other")),
            resw(out, "en").keys - setOf(n("shop.welcome"), n("shop.literal.Syntax")),
        )
        assertEquals("{0} items", resw(out, "en").getValue(n("shop.items.count_other")))
        assertEquals("beaucoup", resw(out, "fr").getValue(n("shop.items.count_many")))
        assertFalse(n("shop.items.count_other") in resw(out, "fr"))
    }

    @Test
    fun everyLocalePresentAndPartialTranslationsOmitMessages() {
        val out = emit(full)
        val locales = Files.list(out.resolve("windows/Strings")).use { s -> s.map { it.fileName.toString() }.sorted().toList() }
        assertEquals(listOf("de-AT", "en", "fr"), locales)
        assertEquals(setOf(n("shop.welcome")), resw(out, "de-AT").keys)
    }

    @Test
    fun reswHeaderAndEncoding() {
        val raw = Files.readString(emit(full).resolve("windows/Strings/en/Resources.resw"))
        assertTrue(raw.startsWith("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<root>\n"))
        assertTrue(
            "text/microsoft-resx" in raw && "System.Resources.ResXResourceReader" in raw && "System.Resources.ResXResourceWriter" in raw,
        )
    }

    @Test
    fun nonAsciiAndSupplementaryCharactersSurvive() {
        val m = Message("hello", null, emptyList(), text(lit("أهلاً 😀")))
        assertEquals("أهلاً 😀", resw(emit(catalog(emptyMap(), m)), "en").getValue(n("shop.hello")))
    }

    @Test
    fun invalidXmlCharactersAreRejected() {
        listOf("a\u0000b", "a\u0001b", "a￾b", "a\uD800b").forEach { bad ->
            val m = Message("hello", null, emptyList(), text(lit(bad)))
            val e = assertFailsWith<CatalogException> { emit(catalog(emptyMap(), m)) }
            assertEquals("WINDOWS_INVALID_XML_CHARACTER", e.code)
        }
    }

    @Test
    fun resourceNameMappingIsSafeAndInjective() {
        assertEquals("checkout_0item_count__one", n("checkout.itemCount_one"))
        val alphabet = listOf("a", "A", "b", "_", ".", "0", "_a", "__", "._", "_.", "a.", ".a", "A_", "_A")
        val keys = mutableSetOf<String>()

        fun build(
            prefix: String,
            depth: Int,
        ) {
            if (depth == 0) return
            for (p in alphabet) {
                val k = "ns.$prefix$p"
                if (Regex("[a-z][a-z0-9_]*\\.[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)*").matches(k)) keys += k
                build(prefix + p, depth - 1)
            }
        }
        build("", 3)
        val names = keys.associateWith { n(it) }
        names.values.forEach { assertTrue(Regex("[a-z][a-z0-9_]*").matches(it), it) }
        assertEquals(
            keys.size,
            names.values
                .map { it.lowercase() }
                .toSet()
                .size,
            "case-insensitive collision",
        )
    }

    @Test
    fun lookupPath() {
        assertEquals("Resources/shop_0welcome", WindowsNames.lookupPath("shop.welcome"))
    }

    @Test
    fun textAndPluralKeyCollisionIsRejected() {
        val a =
            Message(
                "a",
                null,
                listOf(Argument("c", ArgumentType.INT)),
                Body.Plural(
                    "c",
                    linkedMapOf(
                        "one" to listOf(ph("c")),
                        "other" to listOf(ph("c")),
                    ),
                ),
            )
        val b = Message("a_one", null, emptyList(), text(lit("x")))
        assertFailsWith<CatalogException> { emit(catalog(emptyMap(), a, b)) }
    }

    @Test
    fun deterministicOutput() {
        val one = emit(full, "1")
        val two = emit(full, "2")
        for (rel in listOf(
            "ktstrings-windows.json",
            "Strings/en/Resources.resw",
            "Strings/fr/Resources.resw",
            "Strings/de-AT/Resources.resw",
        )) {
            assertEquals(Files.readString(one.resolve("windows/$rel")), Files.readString(two.resolve("windows/$rel")))
        }
    }

    @Test
    fun metadataFile() {
        val raw = Files.readString(emit(full).resolve("windows/ktstrings-windows.json"))
        assertTrue("\"namespace\":\"shop\"" in raw && "\"sourceLocale\":\"en\"" in raw)
        assertTrue("\"locales\":[\"en\",\"de-AT\",\"fr\"]" in raw)
        assertTrue("\"selector\":\"count\"" in raw && "\"selector\":null" in raw)
        assertTrue("\"shop.items.count_many\":\"${n("shop.items.count_many")}\"" in raw)
    }

    @Test
    fun integrationCatalogsEmitWellFormedFiles() {
        val root = Path.of("..", "integration")
        val dirs =
            Files.list(root).use { s ->
                s.map { it.resolve("localization") }.filter { Files.exists(it.resolve("catalog.json")) }.toList()
            }
        assertTrue(dirs.isNotEmpty())
        dirs.forEach { dir ->
            val c =
                com.latenighthack.ktstrings.compiler
                    .CatalogParser()
                    .load(dir)
            val out = emit(c, "int")
            c.locales.forEach { assertTrue(resw(out, it).isNotEmpty()) }
        }
    }
}
