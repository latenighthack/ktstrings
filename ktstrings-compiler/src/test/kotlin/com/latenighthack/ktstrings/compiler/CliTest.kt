package com.latenighthack.ktstrings.compiler

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CliTest {
    @TempDir lateinit var directory: Path

    private fun cli(vararg extra: String): Path {
        val catalog = directory.resolve("catalog")
        Files.createDirectories(catalog)
        Files.writeString(
            catalog.resolve("catalog.json"),
            """{"schemaVersion":1,"namespace":"app","sourceLocale":"en","messages":{"welcome":{"arguments":{"name":"string"},"body":{"text":"Hi {name}"}}}}""",
        )
        val output = directory.resolve("out${System.nanoTime()}")
        runCli(arrayOf("generate", "--catalog", catalog.toString(), "--output", output.toString(), *extra))

        return output
    }

    private fun rejected(vararg extra: String): String = assertFailsWith<CatalogException> { cli(*extra) }.message.orEmpty()

    @Test
    fun qtAndWindowsPlatforms() {
        val out = cli("--platforms", "qt,windows")

        assertTrue(Files.exists(out.resolve("qt/app_en.ts")))
        assertContains(out.resolve("qt/app_en.ts").readText(), "<name>ktstrings</name>")
        assertTrue(Files.exists(out.resolve("windows/Strings/en/Resources.resw")))
        assertFalse(Files.exists(out.resolve("apple")))
    }

    @Test
    fun defaultPlatformsUnchanged() {
        val out = cli("--kotlin-package", "com.example")

        assertFalse(Files.exists(out.resolve("qt")))
        assertFalse(Files.exists(out.resolve("windows")))
        assertTrue(Files.exists(out.resolve("apple")))
    }

    @Test
    fun customContextAndResourceFile() {
        val out = cli("--platforms", "qt,windows", "--qt-context", "namespace", "--windows-resource-file", "Strings_2")

        assertContains(out.resolve("qt/app_en.ts").readText(), "<name>app</name>")
        assertContains(out.resolve("qt/ktstrings-qt.json").readText(), "\"app\"")
        assertTrue(Files.exists(out.resolve("windows/Strings/en/Strings_2.resw")))
        assertFalse(Files.exists(out.resolve("windows/Strings/en/Resources.resw")))
        assertContains(out.resolve("windows/ktstrings-windows.json").readText(), "Strings_2")
    }

    @Test
    fun desktopPlatformsAlsoGenerateKotlinHelpers() {
        val out = cli("--platforms", "qt,windows", "--kotlin-package", "com.example.strings")
        val kotlin =
            Files
                .walk(
                    out.resolve("kotlin"),
                ).use { it.filter(Files::isRegularFile).map(Path::readText).toList() }
                .joinToString("\n")

        assertContains(kotlin, "CatalogPluralRules")
        assertContains(kotlin, "toDesktopText")
    }

    @Test
    fun rejectsBadInput() {
        assertContains(rejected("--platforms", "qt,linux"), "Unsupported platforms")
        assertContains(rejected("--platforms", "qt,windows", "--windows-resource-file", "1Bad"), "--windows-resource-file")
        assertContains(rejected("--platforms", "windows", "--windows-resource-file", "a/b"), "--windows-resource-file")
        assertContains(rejected("--platforms", "windows", "--windows-resource-file", ""), "--windows-resource-file")
        assertContains(rejected("--platforms", "qt", "--qt-context", "custom"), "--qt-context")
        assertContains(rejected("--platforms", "qt", "--qt-context", ""), "--qt-context")
        assertContains(rejected("--bogus", "x"), "Unknown options")
        assertEquals(1, 1)
    }
}
