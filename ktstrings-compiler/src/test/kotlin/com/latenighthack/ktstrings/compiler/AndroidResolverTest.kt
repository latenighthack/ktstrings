package com.latenighthack.ktstrings.compiler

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

/** Compiles the generated AndroidTextResolver against minimal android.* stand-ins and runs it on the JVM. */
class AndroidResolverTest {
    @TempDir lateinit var directory: Path

    private val stubs =
        mapOf(
            "Context.kt" to
                """
                package android.content
                import android.content.res.Configuration
                import android.content.res.Resources
                class Context(val resources: Resources) {
                    fun createConfigurationContext(configuration: Configuration) = Context(Resources(configuration))
                }
                """,
            "Resources.kt" to
                """
                package android.content.res
                import android.os.LocaleList
                import java.util.Locale
                class Configuration {
                    var locales: LocaleList = LocaleList(emptyList())
                    var locale: Locale = Locale.ROOT
                    @JvmName("assignLocale") set
                    constructor()
                    constructor(other: Configuration) { locales = other.locales; locale = other.locale }
                    fun setLocale(value: Locale) { locale = value; locales = LocaleList(listOf(value)) }
                }
                class Resources(val configuration: Configuration) {
                    // Reports which locale the resolver asked native resources for.
                    fun getString(id: Int, vararg arguments: Any): String = configuration.locale.toLanguageTag()
                }
                """,
            "Os.kt" to
                """
                package android.os
                import java.util.Locale
                object Build { object VERSION { @JvmField var SDK_INT: Int = 24 } }
                class LocaleList(private val values: List<Locale>) {
                    fun size() = values.size
                    operator fun get(index: Int) = values[index]
                }
                """,
            "R.kt" to
                """
                package fixture.app
                object R { object string { const val ktstrings_app_welcome = 1 } }
                """,
            "Usage.kt" to
                """
                package fixture
                import android.content.Context
                import android.content.res.Configuration
                import android.content.res.Resources
                import android.os.Build
                import android.os.LocaleList
                import java.util.Locale

                fun run(sdk: Int, device: List<String>, explicit: String?, preferences: List<String>?): String {
                    Build.VERSION.SDK_INT = sdk
                    val locales = device.map(Locale::forLanguageTag)
                    val configuration = Configuration()
                    configuration.locales = LocaleList(locales)
                    configuration.locale = locales.first()
                    val resolver = AndroidTextResolver(Context(Resources(configuration)))
                    val message = Messages.welcome()
                    return when {
                        explicit != null -> resolver.resolve(message, explicit)
                        preferences != null -> resolver.resolve(message, preferences)
                        else -> resolver.resolve(message)
                    }
                }
                """,
        )

    @Test
    fun integersAreSubstitutedAsStringsSoNoLocaleDigitsApply() {
        val tokens = listOf(Token.Placeholder("name"), Token.Literal(": "), Token.Placeholder("count"))
        val arguments = listOf(Argument("name", ArgumentType.STRING), Argument("count", ArgumentType.INT))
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
        AndroidEmitter().emit(catalog, GenerationOptions(kotlinPackage = "fixture", androidPackage = "fixture.app"), directory)

        val values = directory.resolve("android/resources/values")
        assertContains(Files.readString(values.resolve("strings.xml")), "%1\$s: %2\$s")
        assertContains(Files.readString(values.resolve("plurals.xml")), "%1\$s: %2\$s")
        val resolver = Files.readString(directory.resolve("android/kotlin/fixture/AndroidTextResolver.kt"))
        assertContains(resolver, "(value.arguments.getValue(\"count\") as ArgumentValue.IntValue).value.toString()")
        // The plural quantity itself stays an integer.
        assertContains(resolver, "(value.arguments.getValue(\"count\") as ArgumentValue.IntValue).value, ")
    }

    @Test
    fun defaultResolutionMatchesTheWholeLanguageList() {
        val message = Message("welcome", null, emptyList(), Body.Text(listOf(Token.Literal("Welcome"))))
        val catalog =
            CompiledCatalog(
                Catalog("app", "en", linkedMapOf("welcome" to message)),
                mapOf("fr" to LocaleCatalog("fr", mapOf("welcome" to Body.Text(listOf(Token.Literal("Bienvenue")))))),
                "48",
            )
        val options = GenerationOptions(kotlinPackage = "fixture", androidPackage = "fixture.app")
        KotlinEmitter().emit(catalog, options, directory)
        AndroidEmitter().emit(catalog, options, directory)

        val sources =
            stubs.map { (name, source) ->
                directory.resolve(name).also { Files.writeString(it, source.trimIndent()) }.toString()
            } +
                listOf(
                    directory.resolve("kotlin/fixture/Messages.kt").toString(),
                    directory.resolve("android/kotlin/fixture/AndroidTextResolver.kt").toString(),
                )
        val stdlib =
            File(
                Unit::class.java.protectionDomain.codeSource.location
                    .toURI(),
            )
        val runtime =
            File(
                UiText::class.java.protectionDomain.codeSource.location
                    .toURI(),
            )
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
                *sources.toTypedArray(),
            )
        assertEquals(ExitCode.OK, result, diagnostics.toString())

        URLClassLoader(arrayOf(classes.toUri().toURL()), UiText::class.java.classLoader).use { loader ->
            val run = loader.loadClass("fixture.UsageKt").methods.single { it.name == "run" }

            fun resolve(
                device: List<String>,
                sdk: Int = 24,
                explicit: String? = null,
                preferences: List<String>? = null,
            ) = run.invoke(null, sdk, device, explicit, preferences)

            assertEquals("fr", resolve(listOf("de", "fr")))
            assertEquals("fr", resolve(listOf("ja-JP", "fr-CA")))
            assertEquals("en", resolve(listOf("ja", "de")))
            assertEquals("en", resolve(listOf("en-GB", "fr")))
            // API 23 has one configuration locale.
            assertEquals("en", resolve(listOf("de", "fr"), sdk = 23))
            assertEquals("fr", resolve(listOf("fr-FR"), sdk = 23))
            // Explicit requests never consult the configuration list.
            assertEquals("en", resolve(listOf("fr"), explicit = "de"))
            assertEquals("fr", resolve(listOf("en"), explicit = "fr-CA"))
            assertEquals("fr", resolve(listOf("en"), preferences = listOf("de", "fr")))
            assertEquals("en", resolve(listOf("fr"), preferences = emptyList()))
        }
    }
}
