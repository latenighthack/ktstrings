package com.latenighthack.ktstrings.compose

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import com.latenighthack.ktstrings.UiText

/** Configuration reads subscribe presentation to app-language and device-locale changes. */
@Suppress("DEPRECATION")
@Composable
fun currentKtstringsLocale(): String {
    val configuration = LocalConfiguration.current

    return if (Build.VERSION.SDK_INT >= 24) configuration.locales[0].toLanguageTag() else configuration.locale.toLanguageTag()
}

@Composable
fun resolveKtstrings(
    text: UiText,
    resolver: (UiText, String) -> String,
    requestedLocale: String = currentKtstringsLocale(),
): String = remember(text, resolver, requestedLocale) { resolver(text, requestedLocale) }

/** The whole configuration language list in order; API 23 has only one configuration locale. */
@Suppress("DEPRECATION")
@Composable
fun currentKtstringsLocales(): List<String> {
    val configuration = LocalConfiguration.current

    if (Build.VERSION.SDK_INT < 24) return listOf(configuration.locale.toLanguageTag())

    val locales = configuration.locales
    return List(locales.size()) { locales[it].toLanguageTag() }
}

/** Like [resolveKtstrings], but gives [resolver] the whole language list so it can match every preference. */
@Composable
fun resolveKtstringsWithPreferences(
    text: UiText,
    resolver: (UiText, List<String>) -> String,
    preferences: List<String> = currentKtstringsLocales(),
): String = remember(text, resolver, preferences) { resolver(text, preferences) }
