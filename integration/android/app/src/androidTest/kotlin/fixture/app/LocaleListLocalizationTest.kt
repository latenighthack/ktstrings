package fixture.app

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.latenighthack.ktstrings.compose.currentKtstringsLocales
import com.latenighthack.ktstrings.compose.resolveKtstringsWithPreferences
import fixture.localization.AndroidTextResolver
import fixture.localization.Messages
import fixture.localization.resolveText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/**
 * The several-preference cases of integration/shared/cases.json, given to Android as a Configuration LocaleList and
 * resolved without an explicit requestedLocale: each message uses the first listed language that translates it.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 24)
class LocaleListLocalizationTest {
    @get:Rule val compose = createAndroidComposeRule<ComposeActivity>()

    private fun localized(vararg preferences: String): Context {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val configuration = Configuration(target.resources.configuration)
        configuration.setLocales(LocaleList.forLanguageTags(preferences.joinToString(",")))
        return target.createConfigurationContext(configuration)
    }

    private fun welcome(vararg preferences: String): String = AndroidTextResolver(localized(*preferences)).resolve(Messages.welcome("Ada"))

    @Test
    fun welcomeSecondPreference() = assertEquals("Bienvenue, Ada", welcome("de", "fr"))

    @Test
    fun welcomeTranslatedInSecondPreferenceOnly() = assertEquals("Bienvenue, Ada", welcome("ja", "fr"))

    @Test
    fun welcomeTranslatedInNeitherPreference() = assertEquals("Welcome, Ada", welcome("ja", "de"))

    /** integration/shared/cases.json welcome-iw-finds-he. The OS hands iw over as he, so ktstrings also gets it directly. */
    @Test
    fun welcomeIwFindsHe() {
        assertEquals("שלום, Ada", welcome("iw"))
        assertEquals("שלום, Ada", AndroidTextResolver(localized("en")).resolve(Messages.welcome("Ada"), listOf("iw")))
    }

    /**
     * welcome-malformed-preference-*. A Configuration cannot carry these: Locale.forLanguageTag drops the bad subtag
     * before ktstrings sees it, so they go through resolve(value, preferences).
     */
    @Test
    fun welcomeMalformedPreference() {
        assertEquals("fr", Locale.forLanguageTag("fr-!!").toLanguageTag())
        val resolver = AndroidTextResolver(localized("en"))
        assertEquals("Welcome, Ada", resolver.resolve(Messages.welcome("Ada"), listOf("fr-!!")))
        assertEquals("Bienvenue, Ada", resolver.resolve(Messages.welcome("Ada"), listOf("fr-!!", "fr")))
    }

    /** welcome-extension-tag. This catalog also translates fr-CA, so that is the tag left after dropping the extension. */
    @Test
    fun welcomeExtensionTag() {
        assertEquals("Bienvenue au Canada, Ada", welcome("fr-CA-u-nu-arab"))
        assertEquals(
            "Bienvenue au Canada, Ada",
            AndroidTextResolver(localized("en")).resolve(Messages.welcome("Ada"), listOf("fr-CA-u-nu-arab")),
        )
    }

    @Test
    fun selectionIsPerMessage() {
        val resolver = AndroidTextResolver(localized("ja", "fr"))
        assertEquals("2 個", resolver.resolve(Messages.itemsCount(2)))
        assertEquals("Bienvenue, Ada", resolver.resolve(Messages.welcome("Ada")))
    }

    @Test
    fun explicitLocalesIgnoreTheConfigurationList() {
        val resolver = AndroidTextResolver(localized("de", "fr"))
        assertEquals("Welcome, Ada", resolver.resolve(Messages.welcome("Ada"), "de"))
        assertEquals("Bienvenue, Ada", resolver.resolve(Messages.welcome("Ada"), listOf("ja", "fr-FR")))
        assertEquals("Welcome, Ada", resolver.resolve(Messages.welcome("Ada"), emptyList<String>()))
    }

    @Test
    fun composeResolveTextUsesTheWholeList() {
        val context = localized("ja", "fr")
        compose.runOnUiThread {
            compose.activity.setContent {
                CompositionLocalProvider(LocalContext provides context) {
                    BasicText(Messages.welcome("Ada").resolveText())
                }
            }
        }
        compose.onNodeWithText("Bienvenue, Ada").assertIsDisplayed()
    }

    @Test
    fun composeListHelpersGiveACustomResolverTheWholeList() {
        val context = localized("de", "fr")
        val resolver = AndroidTextResolver(context)
        // The platform may adjust the configured list, so compare with what the context actually reports.
        val locales = context.resources.configuration.locales
        val expected = List(locales.size()) { locales[it].toLanguageTag() }
        var observed = emptyList<String>()
        compose.runOnUiThread {
            compose.activity.setContent {
                CompositionLocalProvider(LocalConfiguration provides context.resources.configuration) {
                    observed = currentKtstringsLocales()
                    BasicText(resolveKtstringsWithPreferences(Messages.welcome("Ada"), resolver::resolve))
                }
            }
        }
        compose.onNodeWithText("Bienvenue, Ada").assertIsDisplayed()
        assertEquals(expected, observed)
        assertEquals(2, observed.size)
    }
}
