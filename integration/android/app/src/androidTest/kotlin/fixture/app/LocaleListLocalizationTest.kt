package fixture.app

import android.content.res.Configuration
import android.os.LocaleList
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import fixture.localization.AndroidTextResolver
import fixture.localization.Messages
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The several-preference cases of integration/shared/cases.json, given to Android as a Configuration LocaleList and
 * resolved without an explicit requestedLocale.
 *
 * Known divergence from desktop (recorded under overrides.android there): AndroidTextResolver reads only
 * configuration.locales[0], so the first two cases print the source language where Qt and WinUI print French.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 24)
class LocaleListLocalizationTest {
    private fun welcome(vararg preferences: String): String {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val configuration = Configuration(target.resources.configuration)
        configuration.setLocales(LocaleList.forLanguageTags(preferences.joinToString(",")))
        val context = target.createConfigurationContext(configuration)
        val text = AndroidTextResolver(context).resolve(Messages.welcome("Ada"))
        Log.i(
            "ktstringsLocaleList",
            "${preferences.joinToString(",")} -> locales=${context.resources.configuration.locales.toLanguageTags()} text=$text",
        )
        return text
    }

    @Test
    fun welcomeSecondPreference() = assertEquals("Welcome, Ada", welcome("de", "fr"))

    @Test
    fun welcomeTranslatedInSecondPreferenceOnly() = assertEquals("Welcome, Ada", welcome("ja", "fr"))

    @Test
    fun welcomeTranslatedInNeitherPreference() = assertEquals("Welcome, Ada", welcome("ja", "de"))
}
