# Changelog

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## 0.2.0 - 2026-12-04

### Behavior changes

Check these before upgrading an existing app.

- **Integer arguments are plain ASCII digits on every platform:** no grouping, no native digits, `-` for negatives.
  - iOS and macOS apps will see a change: "1,234 items" becomes "1234 items", and locales with native digits (such as Arabic) now show ASCII digits.
  - Android apps change in locales whose number format uses native digits (such as `fa`, `ar-EG`, `bn`, `mr`, `my`, `ne`); these now show ASCII digits.
  - Generated Android resources use `%n$s` instead of `%n$d`. Generated Apple tables use `%n$s` and take C strings, so read them only through `AppleMessagesResolver`. Code that calls `getString` or `getQuantityString` on the Android resources can keep passing integers.
  - To keep a localized number, format it in the app and declare the argument as a string. Plural selectors must stay integers.
- **String arguments on iOS and macOS:** existing apps no longer get Foundation's invisible U+2068/U+2069 direction marks around string arguments in right-to-left languages such as Hebrew and Arabic, so strings now compare equal across platforms. An app that relied on that isolation to render mixed-direction text can wrap the values itself before passing them.
- Android: without a requested locale, `AndroidTextResolver` (and Compose `resolveText()`) chooses each message's language from the whole configuration language list, not only its first entry.
- Android: the generated `AndroidTextResolver.resolve` default parameter is now separate overloads. Recompile code that uses it; a bare `resolver::resolve` reference may be ambiguous.
- React: `resolveText` and `useKtstrings` accept an ordered preference list as well as one locale, and select the language per message.
- Apple: `AppleMessagesResolver` gains `resolve(text, preferences)`, which selects the language per message from an ordered list such as `Locale.preferredLanguages`.
- **Language tags:** every platform now matches preferences with one rule ([Locale matching](docs/catalogs.md#locale-matching)). The deprecated codes `iw`, `in`, `ji`, `jw` and `mo` match `he`, `id`, `yi`, `jv` and `ro`, and a malformed tag (such as `fr-`, `fr--CA` or `fr-!!`) now matches nothing instead of being truncated to a language.
- Android: Hebrew, Indonesian and Yiddish resources are now packaged as `iw`, `in` and `ji`, the codes Android looks up; under the current codes they could resolve to the source language.

### Added

- Linux output (Qt): Qt Linguist `.ts` files, a C++ resolver and typed C++/QML accessors.
- Windows output (WinUI 3): `.resw` resources, a C# resolver and a typed `Strings` class.
- Runtime targets `linuxX64`, `linuxArm64` and `mingwX64`.
- `DesktopText` and the generated `toDesktopText` encoder, for hosts that receive a chosen key, locale and arguments from Kotlin.
- CLDR plural rules generated for Kotlin, C++ and C#.
- CLI platforms `qt` and `windows` (with `--qt-context` and `--windows-resource-file`), Gradle `qt {}` and `windows {}` options, collect and archive tasks, and publication classifiers.
- NuGet packages `Latenighthack.Ktstrings.Core` and `Latenighthack.Ktstrings.WinUI`. They are built locally with `dotnet pack` and not published to a registry.
- Compose helpers `currentKtstringsLocales()` and `resolveKtstringsWithPreferences()`.
