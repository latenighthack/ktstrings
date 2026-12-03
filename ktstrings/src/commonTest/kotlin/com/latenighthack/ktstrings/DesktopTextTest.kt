package com.latenighthack.ktstrings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DesktopTextTest {
    private val available = listOf("en", "fr", "pt-BR", "zh-Hant-TW", "de")

    private fun select(
        preferences: List<String>,
        locales: List<String> = available,
    ) = LocaleSelection.select(preferences, locales, "en")

    @Test
    fun firstMatchingPreferenceWins() {
        assertEquals("fr", select(listOf("fr", "de")))
        assertEquals("de", select(listOf("de", "fr")))
        assertEquals("de", select(listOf("ja", "es-MX", "de-AT", "fr")))
    }

    @Test
    fun truncationAppliesPerPreference() {
        assertEquals("fr", select(listOf("fr-CA")))
        assertEquals("pt-BR", select(listOf("pt-BR")))
        assertEquals("zh-Hant-TW", select(listOf("zh-Hant-TW-x")))
        assertEquals("de", select(listOf("it-IT", "de-CH-1996")))
        assertEquals("fr", select(listOf("pt", "fr-CA")))
    }

    @Test
    fun extensionTagsAndCaseAndUnderscores() {
        assertEquals("fr", select(listOf("fr-CA-u-nu-latn")))
        assertEquals("de", select(listOf("DE-at")))
        assertEquals("pt-BR", select(listOf("PT_br")))
        assertEquals("fr", select(listOf("x-private", "fr")))
    }

    @Test
    fun noMatchFallsBackToSource() {
        assertEquals("en", select(listOf("ja", "ko")))
        assertEquals("sv", LocaleSelection.select(listOf("ja"), available, "sv"))
        assertEquals("en", select(emptyList()))
        assertEquals("en", select(listOf("")))
        assertEquals("en", select(listOf("fr"), emptyList()))
    }

    @Test
    fun singlePreferenceEqualsSingleLocaleSelection() {
        val requests =
            listOf(
                "",
                "en",
                "EN",
                "en-GB",
                "fr",
                "fr-CA",
                "fr_CA",
                "pt",
                "pt-BR",
                "pt-br-x-foo",
                "zh",
                "zh-Hant",
                "zh-Hant-TW",
                "zh-TW",
                "zh-Hans-CN",
                "de-u-co-phonebk",
                "de-DE-u-co-phonebk",
                "x-foo",
                "ja-JP",
                "-",
                "fr-",
                " fr ",
                "und",
                "en-US-POSIX",
            )
        val sets = listOf(available, emptyList(), listOf("en"), listOf("fr-CA", "zh-Hant"), listOf("PT-br", "DE"))
        for (locales in sets) {
            for (request in requests) {
                assertEquals(
                    LocaleSelection.select(request, locales, "en"),
                    LocaleSelection.select(listOf(request), locales, "en"),
                    "$request in $locales",
                )
            }
        }
    }

    private class Plain : LocalMessage("app", "plain") {
        override val arguments: Map<String, ArgumentValue> = emptyMap()
    }

    private class Encodable :
        LocalMessage("app", "encodable"),
        DesktopEncodable {
        override val arguments: Map<String, ArgumentValue> = emptyMap()

        override fun toDesktopText(preferences: List<String>): DesktopText =
            DesktopText.Resource("app.encodable", preferences.first(), listOf(ArgumentValue.IntValue(1)))
    }

    @Test
    fun literalTextEncodes() {
        assertEquals(DesktopText.Literal("hello"), LiteralText("hello").toDesktopText(listOf("en")))
    }

    @Test
    fun encodableMessagesDelegate() {
        assertEquals(
            DesktopText.Resource("app.encodable", "fr", listOf(ArgumentValue.IntValue(1))),
            (Encodable() as UiText).toDesktopText(listOf("fr")),
        )
    }

    @Test
    fun unsupportedLocalMessageNamesNamespace() {
        val failure = assertFailsWith<IllegalArgumentException> { Plain().toDesktopText(listOf("en")) }
        assertTrue("app" in failure.message.orEmpty() && "qt or windows" in failure.message.orEmpty(), failure.message)
    }
}
