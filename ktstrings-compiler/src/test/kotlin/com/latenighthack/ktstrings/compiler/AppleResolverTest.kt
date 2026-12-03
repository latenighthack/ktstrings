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
import kotlin.test.assertEquals

/**
 * Compiles the generated AppleMessagesResolver on the JVM, with stand-ins for the cinterop helpers that return the
 * locale they were called with, so locale selection can be asserted without an Apple toolchain.
 */
class AppleResolverTest {
    @TempDir lateinit var directory: Path

    private fun text(value: String) = Body.Text(listOf(Token.Literal(value)))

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
