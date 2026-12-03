package com.latenighthack.ktstrings.compiler

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertTrue

class AndroidLegacyLocaleTest {
    @Test
    fun hebrewIndonesianAndYiddishUseTheCodesAndroidLooksUp() {
        val body = Body.Text(listOf(Token.Literal("x")))
        val catalog =
            CompiledCatalog(
                Catalog("app", "en", linkedMapOf("m" to Message("m", null, emptyList(), body))),
                listOf("he", "id", "yi", "fr-CA").associateWith { LocaleCatalog(it, mapOf("m" to body)) },
                "48",
            )
        val output = Files.createTempDirectory("ktstrings-android")
        AndroidEmitter().emit(catalog, GenerationOptions(), output)
        for (folder in listOf("values-b+iw", "values-b+in", "values-b+ji", "values-b+fr+CA")) {
            assertTrue(Files.exists(output.resolve("android/resources/$folder/strings.xml")), folder)
        }
    }
}
