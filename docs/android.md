# Android integration

For Android Views and Compose binding examples and locale-update behavior, see [Android Views and Compose](android-views.md).

Apply the consumer Kotlin/Android plugins and `com.latenighthack.ktstrings`, then set `ktstrings.kotlinPackage`. Catalogs default to `localization/`. The plugin registers generated resources through Android variant APIs and connects generation to compilation automatically.

Android resource-only projects can apply the Android and ktstrings plugins without Kotlin tooling or `kotlinPackage`; the native XML still enters the AAR. Kotlin contracts, runtime dependencies, and typed wrappers are integrated only when the consumer applies Kotlin.

Use the generated `AndroidTextResolver(context).resolve(Messages.welcome("Ada"), "fr-CA")`. An explicit locale overrides device/app configuration. The resolver selects an available whole message first, creates a native locale resource context, and calls `Resources.getString` or `getQuantityString`; a fallback from missing Arabic text to English uses English grammar.

Hebrew, Indonesian and Yiddish translations (`he`, `id`, `yi`) are packaged under the codes Android's resource lookup uses (`values-b+iw`, `values-b+in`, `values-b+ji`); catalogs and the resolver keep the current codes.

Without a `requestedLocale`, `resolve(message)` chooses a language for each message from the whole configuration language list (`Configuration.getLocales()`, which reflects the system languages or the app language). It tries each entry in order, truncating subtags (`fr-CA`, then `fr`), uses the first language that translates that message, and otherwise uses the source locale. With `de, fr` configured and no German translation, the result is French. Tags are compared by the [Locale matching](catalogs.md#locale-matching) rule that every platform shares; note that Android may rewrite configuration tags before ktstrings sees them. Different messages can therefore resolve to different languages. API 23 has no locale list, so the single `Configuration.locale` is used.

`resolve(message, "fr-CA")` considers only that locale (then the source locale), not the configuration list. `resolve(message, listOf("de", "fr"))` applies the list rule to a list you supply.

The plugin emits concrete resource references so Android resource shrinking can retain used localization resources. A consumer library's AAR contains the native definitions; the application APK/AAB contains compiled resources. Catalog JSON is a build input and is not needed on a device.

For Compose, set `ktstrings.android { compose.set(true) }` and apply the normal Kotlin Compose compiler plugin yourself. The plugin adds the optional Compose library and generated `UiText.resolveText(requestedLocale?)` presentation helper. Without an argument it follows the same language-list rule. It subscribes to `LocalConfiguration` and supports app-language overrides without replacing message references. 

For a custom resolver, use the `ktstrings-compose` list helpers: `resolveKtstringsWithPreferences(text, resolver)` passes the whole configured list to a `(UiText, List<String>) -> String` (for example `AndroidTextResolver::resolve` bound to an instance), and `currentKtstringsLocales()` returns that list. The older `currentKtstringsLocale()` and `resolveKtstrings(text, resolver)` pass only the first configured locale; they remain appropriate when the resolver or API you call accepts exactly one locale.

Run `python3 scripts/verify-android.py` with an Android SDK and a running emulator (or `ANDROID_SERIAL`). It builds the library AAR, optimized/shrunk release APK and AAB, inspects native resource packaging, installs the actual release packages, and exercises native resolution plus Android Views and Compose language changes. The tested baseline is JDK 17, Kotlin 2.3.10, Gradle 9.5.1, AGP 8.13.2, compile SDK 35, and min SDK 23.
