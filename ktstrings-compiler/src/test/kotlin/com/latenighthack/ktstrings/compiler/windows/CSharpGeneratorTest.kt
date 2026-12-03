package com.latenighthack.ktstrings.compiler.windows

import com.fasterxml.jackson.databind.ObjectMapper
import com.latenighthack.ktstrings.compiler.CatalogException
import com.latenighthack.ktstrings.compiler.plural.CSharpPluralRenderer
import com.latenighthack.ktstrings.compiler.plural.PluralRuleParser
import com.latenighthack.ktstrings.compiler.plural.PluralTable
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CSharpGeneratorTest {
    @TempDir lateinit var directory: Path

    private fun generated(name: String): String = Files.readString(directory.resolve("shop/windows/generated/$name"))

    private fun write() = WindowsTestFixtures.write(directory)

    @Test
    fun writesCatalogAndStringsFilesNamedAfterTheCatalog() {
        write()
        val catalog = generated("ShopCatalog.cs")
        val strings = generated("ShopStrings.cs")
        assertTrue("namespace Ktstrings.Generated.Shop;" in catalog)
        assertTrue("namespace Ktstrings.Generated.Shop;" in strings)
        assertTrue("public static class Catalog" in catalog)
        assertTrue("public static class Strings" in strings)
    }

    @Test
    fun typedMethodsBuildKotlinCompatibleKeys() {
        write()
        val strings = generated("ShopStrings.cs")
        assertTrue("public static string Welcome(string name, int count)" in strings)
        assertTrue("Resolve(\"shop.welcome\", ktLocale, new object[] { name, count })" in strings)
        assertTrue("\"shop.items.count_\" + Catalog.PluralCategory(ktLocale, count)" in strings)
        assertTrue("public static string ItemsCount(int count)" in strings)
        assertTrue("/// <summary>Number of items</summary>" in strings)
    }

    @Test
    fun guardsKeywordsAndReservedNames() {
        write()
        val strings = generated("ShopStrings.cs")
        assertTrue("Keywords(string @class, string locale, int @string)" in strings)
        assertTrue("public static string ResolverText()" in strings)
        assertFalse("public static string Resolver()" in strings)
    }

    @Test
    fun availabilityMatchesCatalog() {
        write()
        val catalog = generated("ShopCatalog.cs")
        assertTrue("case \"items.count\": return new string[] { \"en\", \"de\", \"ru\" };" in catalog)
        assertTrue("case \"welcome\": return new string[] { \"en\", \"ar\", \"de\" };" in catalog)
        assertTrue("LocaleSelection.Select(preferences, AvailableLocales(id), SourceLocale)" in catalog)
    }

    @Test
    fun fixtureFilesAreConsistent() {
        write()
        val names = ObjectMapper().readTree(directory.resolve("resource-names.json").toFile())
        assertEquals(WindowsTestFixtures.RESOURCE_KEYS.size, names.size())
        names.forEach { assertEquals(WindowsNames.resourceName(it["key"].asText()), it["name"].asText()) }
        val table = ObjectMapper().readTree(directory.resolve("plural-table.json").toFile())
        assertEquals(WindowsTestFixtures.PLURAL_LOCALES.toSet(), table["categories"].fieldNames().asSequence().toSet())
        assertEquals(PluralTable.COUNTS.size, table["counts"].size())
    }

    @Test
    fun cSharpRendererUsesOnlyIntegerExpressions() {
        for (locale in WindowsTestFixtures.PLURAL_LOCALES) {
            val code = CSharpPluralRenderer.renderFunction("rules", PluralRuleParser.forLocale(locale))
            assertTrue(code.startsWith("    private static string rules(int n)"), locale)
            assertFalse(Regex("[0-9]\\.[0-9]|double|float|decimal").containsMatchIn(code), locale)
        }
        val russian = CSharpPluralRenderer.renderFunction("r", PluralRuleParser.forLocale("ru"))
        assertTrue("if (n % 10 == 1 && n % 100 != 11) return \"one\";" in russian)
    }

    @Test
    fun methodNameCollisionIsRejected() {
        assertEquals("AB", CSharpGenerator.methodName("a.b"))
        assertEquals("AB", CSharpGenerator.methodName("a_b"))
        assertEquals("Resolve" + "Text", CSharpGenerator.methodName("resolve"))
        assertEquals("_9lives", CSharpGenerator.methodName("9lives"))
        assertFailsWith<CatalogException> {
            val m = { id: String ->
                com.latenighthack.ktstrings.compiler.Message(
                    id,
                    null,
                    emptyList(),
                    com.latenighthack.ktstrings.compiler.Body
                        .Text(emptyList()),
                )
            }
            val catalog =
                com.latenighthack.ktstrings.compiler.CompiledCatalog(
                    com.latenighthack.ktstrings.compiler
                        .Catalog("x", "en", linkedMapOf("a.b" to m("a.b"), "a_b" to m("a_b"))),
                    emptyMap(),
                    "47",
                )
            CSharpGenerator.emit(catalog, directory.resolve("collision"))
        }
    }
}
