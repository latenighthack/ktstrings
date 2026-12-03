package com.latenighthack.ktstrings.compiler.plural

import com.ibm.icu.text.PluralRules
import com.latenighthack.ktstrings.PluralCategory
import com.latenighthack.ktstrings.UiText
import com.latenighthack.ktstrings.compiler.Catalog
import com.latenighthack.ktstrings.compiler.CompiledCatalog
import com.latenighthack.ktstrings.compiler.GenerationOptions
import com.latenighthack.ktstrings.compiler.KotlinEmitter
import com.latenighthack.ktstrings.compiler.LocaleCatalog
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.lang.reflect.InvocationTargetException
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PluralRulesTest {
    @TempDir lateinit var directory: Path

    private val locales = listOf("en", "en-GB", "fr", "ar", "ru", "pl", "ja", "cy", "lt", "lv", "ga", "mt", "sl", "he", "br", "gv", "kw")

    private fun catalog(locales: List<String>) =
        CompiledCatalog(
            Catalog("app", locales.first(), linkedMapOf()),
            locales.drop(1).associateWith { LocaleCatalog(it, emptyMap()) },
            "48",
        )

    @Test
    fun reducedModelMatchesIcuForEveryAvailableLocale() {
        val tags = PluralRules.getAvailableULocales().map { it.toLanguageTag() }.distinct()
        assertTrue(tags.size > 100)
        for (tag in tags) {
            val rules = PluralRuleParser.forLocale(tag)
            val icu = PluralTable.icuRules(tag)
            for (count in PluralTable.COUNTS) {
                assertEquals(icu.select(count.toDouble()), rules.select(count.toLong()).keyword, "$tag $count")
            }
        }
    }

    @Test
    fun generatedCodeMatchesIcu() {
        val table = PluralTable.build(locales)
        val output = directory.resolve("out")
        KotlinEmitter().emit(catalog(locales), GenerationOptions(kotlinPackage = "fixture", platforms = setOf("kotlin", "qt")), output)
        val generated = output.resolve("kotlin/fixture/Messages.kt")
        assertTrue("internal object CatalogPluralRules" in Files.readString(generated))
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

        URLClassLoader(arrayOf(classes.toUri().toURL()), PluralCategory::class.java.classLoader).use { loader ->
            val type = loader.loadClass("fixture.CatalogPluralRules")
            val instance = type.getField("INSTANCE").get(null)
            val method = type.getMethod("category", String::class.java, Int::class.javaPrimitiveType)
            for ((locale, expected) in table.categories) {
                table.counts.forEachIndexed { index, count ->
                    val actual = (method.invoke(instance, locale, count) as PluralCategory).keyword
                    assertEquals(expected[index], actual, "$locale $count")
                }
            }
            val negative = assertFailsWith<InvocationTargetException> { method.invoke(instance, "en", -1) }
            assertEquals("Negative plural quantity", negative.cause!!.message)
            assertTrue(negative.cause is IllegalArgumentException)
            assertTrue(assertFailsWith<InvocationTargetException> { method.invoke(instance, "xx", 1) }.cause is IllegalArgumentException)
        }
    }

    @Test
    fun tableWritesJson() {
        val file = directory.resolve("table/plural.json")
        PluralTable.build(listOf("en", "ru")).writeJson(file)
        val tree =
            com.fasterxml.jackson.databind
                .ObjectMapper()
                .readTree(file.toFile())
        assertEquals(PluralTable.COUNTS.size, tree["counts"].size())
        assertEquals("one", tree["categories"]["en"][1].asText())
    }

    @Test
    fun pluralRulesOnlyForQtOrWindows() {
        for ((platforms, expected) in listOf(
            setOf("kotlin") to false,
            setOf("kotlin", "android", "apple", "react") to false,
            setOf("kotlin", "qt") to true,
            setOf("kotlin", "windows") to true,
        )) {
            val output = directory.resolve("p${platforms.joinToString("")}")
            KotlinEmitter().emit(catalog(listOf("en")), GenerationOptions(kotlinPackage = "fixture", platforms = platforms), output)
            assertEquals(
                expected,
                "CatalogPluralRules" in Files.readString(output.resolve("kotlin/fixture/Messages.kt")),
                platforms.toString(),
            )
        }
    }
}
