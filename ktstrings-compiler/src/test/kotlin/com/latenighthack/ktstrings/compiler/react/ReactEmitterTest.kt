package com.latenighthack.ktstrings.compiler.react

import com.latenighthack.ktstrings.compiler.Argument
import com.latenighthack.ktstrings.compiler.ArgumentType
import com.latenighthack.ktstrings.compiler.Body
import com.latenighthack.ktstrings.compiler.Catalog
import com.latenighthack.ktstrings.compiler.CompiledCatalog
import com.latenighthack.ktstrings.compiler.GenerationOptions
import com.latenighthack.ktstrings.compiler.LocaleCatalog
import com.latenighthack.ktstrings.compiler.Message
import com.latenighthack.ktstrings.compiler.Token
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue

class ReactEmitterTest {
    @Test
    fun completePackageAndAcceptanceFixture() {
        val greeting =
            Message(
                "welcome",
                null,
                listOf(Argument("name", ArgumentType.STRING)),
                Body.Text(listOf(Token.Literal("Welcome, "), Token.Placeholder("name"))),
            )
        val plural =
            Message(
                "items.count",
                null,
                listOf(Argument("count", ArgumentType.INT)),
                Body.Plural(
                    "count",
                    linkedMapOf(
                        "one" to listOf(Token.Placeholder("count"), Token.Literal(" item")),
                        "other" to listOf(Token.Placeholder("count"), Token.Literal(" items")),
                    ),
                ),
            )
        val literal =
            Message("literal.syntax", null, emptyList(), Body.Text(listOf(Token.Literal("{{value}} ${'$'}t(welcome) % \" \\ ${'$'}"))))
        val signed =
            Message("signed.value", null, listOf(Argument("amount", ArgumentType.INT)), Body.Text(listOf(Token.Placeholder("amount"))))
        val catalog =
            CompiledCatalog(
                Catalog(
                    "acceptance",
                    "en",
                    linkedMapOf(
                        "welcome" to greeting,
                        "items.count" to plural,
                        "literal.syntax" to literal,
                        "signed.value" to signed,
                    ),
                ),
                linkedMapOf(
                    "fr" to
                        LocaleCatalog("fr", mapOf("welcome" to Body.Text(listOf(Token.Literal("Bienvenue, "), Token.Placeholder("name"))))),
                    "ar" to LocaleCatalog("ar", mapOf("welcome" to Body.Text(listOf(Token.Literal("أهلاً، "), Token.Placeholder("name"))))),
                ),
                "47",
            )
        val output = Path.of("build/reactAcceptance")
        ReactEmitter().emit(catalog, GenerationOptions(reactPackageName = "@ktstrings/acceptance", reactPackageVersion = "1.0.0"), output)
        assertTrue(Files.exists(output.resolve("react/locales/en.json")))
        assertContains(Files.readString(output.resolve("react/index.js")), "skipOnVariables:true")
        assertContains(Files.readString(output.resolve("react/package.json")), "./react")

        // A string or a preference list, matched per message against that message's locales.
        val index = Files.readString(output.resolve("react/index.js"))
        assertContains(index, "selectLocale(value.id,Array.isArray(requested) ? requested : [requested])")
        // The matching block is run against integration/shared/locale-matching.json by integration/react/verify.mjs.
        assertContains(index, "// locale-matching:start")
        assertContains(index, "selectFrom(preferences, metadata.availability[id], metadata.sourceLocale)")
        assertContains(index, "// locale-matching:end")
        assertContains(index, "requestedLocale || instance.language || metadata.sourceLocale")
        assertContains(index, "fallbackLng:false")
        val signature = "requestedLocale?: string | readonly string[]"
        assertContains(Files.readString(output.resolve("react/index.d.ts")), "value: UiText, $signature): string;")
        assertContains(Files.readString(output.resolve("react/react.d.ts")), "useKtstrings($signature)")
    }
}
