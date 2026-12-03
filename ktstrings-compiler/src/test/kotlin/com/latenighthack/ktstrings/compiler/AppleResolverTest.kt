package com.latenighthack.ktstrings.compiler

import com.latenighthack.ktstrings.LiteralText
import com.latenighthack.ktstrings.UiText
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Compiles the generated AppleMessagesResolver on the JVM, with stand-ins for the cinterop helpers that return the
 * locale they were called with, so locale selection can be asserted without an Apple toolchain.
 */
class AppleResolverTest {
    @TempDir lateinit var directory: Path

    private fun text(value: String) = Body.Text(listOf(Token.Literal(value)))

    @Test
    fun argumentsReachFoundationAsCStringsAndStringsAreInsertedAfterFormatting() {
        val tokens =
            listOf(
                Token.Placeholder("name"),
                Token.Literal(" 100% "),
                Token.Placeholder("count"),
                Token.Literal("/"),
                Token.Placeholder("total"),
            )
        val arguments =
            listOf(
                Argument("name", ArgumentType.STRING),
                Argument("count", ArgumentType.INT),
                Argument("total", ArgumentType.INT),
            )
        val catalog =
            CompiledCatalog(
                Catalog(
                    "app",
                    "en",
                    linkedMapOf(
                        "summary" to Message("summary", null, arguments, Body.Text(tokens)),
                        "items" to Message("items", null, arguments, Body.Plural("count", linkedMapOf("other" to tokens))),
                    ),
                ),
                emptyMap(),
                "48",
            )
        AppleEmitter().emit(catalog, GenerationOptions(platforms = setOf("apple"), frameworkName = "Shared"), directory)

        val resources = directory.resolve("apple/resources/en.lproj")
        val strings = Files.readString(resources.resolve("Ktstrings_app.strings"))
        assertContains(strings, "\"summary\" = \"%1\$s 100%% %2\$s/%3\$s\";")
        // The plural selector keeps its integer in slot 2 and is printed from the appended slot 4.
        val plurals = Files.readString(resources.resolve("Ktstrings_app.stringsdict"))
        assertContains(plurals, "<string>%2\$#@quantity@</string>")
        assertContains(plurals, "<key>other</key><string>%1\$s 100%% %4\$s/%3\$s</string>")

        // `%@` would make Foundation add bidirectional isolates around a string argument.
        assertFalse("\$@" in strings || "\$@" in plurals)
        val native = Files.readString(directory.resolve("apple/native/Ktstrings_app.m"))
        assertContains(native, "uuid_string_t marker0;\n    ktstrings_marker(marker0);")
        assertContains(native, "withString:value options:NSLiteralSearch")
        assertContains(native, "snprintf(printed1, sizeof printed1, \"%d\", arg1);")
        assertContains(native, "@\"summary\", marker0, printed1, printed2), marker0, arg0);")
        assertContains(native, "@\"items\", marker0, arg1, printed2, printed1), marker0, arg0);")
    }

    @Test
    fun everyStringArgumentGetsItsOwnMarker() {
        val arguments = listOf(Argument("first", ArgumentType.STRING), Argument("second", ArgumentType.STRING))
        // Reordered, repeated and followed by text that looks like format specifiers.
        val tokens =
            listOf(
                Token.Placeholder("second"),
                Token.Placeholder("first"),
                Token.Placeholder("second"),
                Token.Literal(" %@ %1\$s %%"),
            )
        val catalog =
            CompiledCatalog(
                Catalog("app", "en", linkedMapOf("pair" to Message("pair", null, arguments, Body.Text(tokens)))),
                emptyMap(),
                "48",
            )
        AppleEmitter().emit(catalog, GenerationOptions(platforms = setOf("apple"), frameworkName = "Shared"), directory)

        val strings = Files.readString(directory.resolve("apple/resources/en.lproj/Ktstrings_app.strings"))
        assertContains(strings, "\"pair\" = \"%2\$s%1\$s%2\$s %%@ %%1\$s %%%%\";")
        val native = Files.readString(directory.resolve("apple/native/Ktstrings_app.m"))
        assertContains(
            native,
            "return ktstrings_insert(ktstrings_insert(ktstrings_format(bundlePath, locale, @\"pair\", marker0, marker1), " +
                "marker0, arg0), marker1, arg1);",
        )
    }

    @Test
    fun generatedResolverSelectsTheLocalePerMessageFromAPreferenceList() {
        val catalog =
            CompiledCatalog(
                Catalog(
                    "app",
                    "en",
                    linkedMapOf(
                        "welcome" to Message("welcome", null, emptyList(), text("Welcome")),
                        "farewell" to Message("farewell", null, emptyList(), text("Bye")),
                    ),
                ),
                mapOf(
                    "fr" to LocaleCatalog("fr", mapOf("welcome" to text("Bienvenue"), "farewell" to text("Salut"))),
                    "ja" to LocaleCatalog("ja", mapOf("farewell" to text("さようなら"))),
                ),
                "48",
            )
        val options =
            GenerationOptions(
                kotlinPackage = "fixture",
                platforms = setOf("kotlin", "apple"),
                frameworkName = "Shared",
                frameworkBundleIdentifier = "com.example.Shared",
            )
        KotlinEmitter().emit(catalog, options, directory)
        AppleEmitter().emit(catalog, options, directory)

        val optIn = directory.resolve("OptIn.kt")
        Files.writeString(optIn, "package kotlinx.cinterop\n@RequiresOptIn\nannotation class ExperimentalForeignApi\n")
        val helpers = directory.resolve("Helpers.kt")
        Files.writeString(
            helpers,
            "package com.latenighthack.ktstrings.nativeinterop.app\n" +
                listOf("welcome", "farewell").joinToString("") {
                    "fun ktstrings_app_$it(bundlePath: String?, locale: String): String? = locale\n"
                },
        )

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
                directory.resolve("apple/kotlin/fixture/AppleMessages.kt").toString(),
                directory.resolve("kotlin/fixture/Messages.kt").toString(),
                optIn.toString(),
                helpers.toString(),
            )
        assertEquals(ExitCode.OK, result, diagnostics.toString())

        URLClassLoader(arrayOf(classes.toUri().toURL()), UiText::class.java.classLoader).use { loader ->
            val messages = loader.loadClass("fixture.Messages")
            val instance = messages.getField("INSTANCE").get(null)
            val resolverType = loader.loadClass("fixture.AppleMessagesResolver")
            val resolver = resolverType.getConstructor(String::class.java).newInstance(null)
            val list = resolverType.getMethod("resolve", UiText::class.java, List::class.java)
            val single = resolverType.getMethod("resolve", UiText::class.java, String::class.java)

            fun message(name: String) = messages.getMethod(name).invoke(instance) as UiText

            fun resolve(
                name: String,
                vararg preferences: String,
            ) = list.invoke(resolver, message(name), preferences.toList())

            assertEquals("fr", resolve("welcome", "de", "fr"))
            // ja translates farewell but not welcome, so each message picks its own locale.
            assertEquals("fr", resolve("welcome", "ja", "fr"))
            assertEquals("ja", resolve("farewell", "ja", "fr"))
            assertEquals("en", resolve("welcome", "ja", "de"))
            assertEquals("en", resolve("welcome"))
            assertEquals("fr", resolve("welcome", "de-DE", "fr_CA", "en"))
            assertEquals("en", resolve("welcome", "en-US", "fr"))
            assertEquals("fr", single.invoke(resolver, message("welcome"), "fr-CA"))
            assertEquals("en", single.invoke(resolver, message("welcome"), "de"))
            assertEquals("as is", list.invoke(resolver, LiteralText("as is"), listOf("fr")))
        }
    }
}
