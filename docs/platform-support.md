# UI platform support

Keep generated `UiText` values in shared state and resolve them when displaying text. The catalog compiler supplies native Android resources, resource-bearing Apple frameworks, a bundled React package, Qt Linguist files with a C++/QML resolver for Linux, and `.resw` resources with a C# resolver for Windows. Each UI framework controls when to resolve again after a locale change.

| UI framework | Presentation API | Guide and example |
| --- | --- | --- |
| Android Views | Assign `AndroidTextResolver(context).resolve(message)` (or `resolve(message, locale)` for an app override) to `TextView.text`. Resolve again when the app locale or view configuration changes. | [Views guide](android-views.md), [Views activity](../integration/android/app/src/main/kotlin/fixture/app/ViewsActivity.kt) |
| Android Compose | Enable `android.compose`; call the generated `message.resolveText(locale)` inside composition. By default each message follows the configuration's language list and updates with `LocalConfiguration`. | [Android guide](android.md), [Compose activity](../integration/android/app/src/main/kotlin/fixture/app/ComposeActivity.kt) |
| SwiftUI on iOS and macOS | Read `@Environment(\.locale)` and pass its identifier to `AppleMessagesResolver.resolve`, or pass `Locale.preferredLanguages` as `preferences`; display the result with `Text(verbatim:)`. | [Apple guide](apple.md), [shared SwiftUI view](../integration/apple/LocalizedHeading.swift) |
| UIKit | Assign the Apple resolver's string to `UILabel.text`. Resolve again when the selected locale changes. | [Apple guide](apple.md) |
| AppKit | Assign the Apple resolver's string to `NSTextField.stringValue`. Resolve again when the selected locale changes. | [Apple guide](apple.md) |
| Qt Quick (QML) | Import the generated module and call the typed singleton, `text: { <X>Strings.preferences; return <X>Strings.welcome(name) }`. Reading `preferences` makes the binding re-evaluate when the locale list changes. | [Qt section](#qt-linux), [Qt fixture](../integration/qt/tst_shared_cases.cpp) |
| Qt C++ | Call the generated `<X>Strings` accessors, or resolve a Kotlin-produced `DesktopText.Resource` with `ktstrings::QtResolver::resolve(key, locale, arguments)`. | [Qt section](#qt-linux), [Qt runtime](../ktstrings-qt/README.md) |
| WinUI 3 (XAML, C#) | Set `Strings.Resolver = new KtstringsResolver()` once, then call the generated static `Strings` methods; or resolve a `DesktopText.Resource` with `resolver.Resolve(key, locale, arguments)`. | [Windows section](#windows-winui-3), [WinUI fixture](../integration/winui/tests/SharedCases/SharedCasesTests.cs) |
| React | Call `useKtstrings().text(message)` under the application's `I18nextProvider`. `changeLanguage` triggers presentation updates; the hook also accepts an explicit locale override. | [React setup](react.md), [installed-package acceptance](../integration/react/runtime-fixture.mjs) |

The resolver returns the final localized string. Pass it to ordinary text properties or verbatim text initializers so the UI framework does not interpret it as another localization key. Literal text and typed messages use the same presentation path. Translation assets ship in the application artifact; resolving or switching locales requires no translation download.

React acceptance installs the generated npm tarball and checks TypeScript contracts, SSR/hydration, live language switching, and a production bundle. The Apple acceptance script compiles the shared SwiftUI view into an iOS app and a macOS executable: `UIHostingController` and `NSHostingView` render English and French while retaining the message reference, and UIKit/AppKit text controls receive the same resolver output. Android's installed release fixtures check native Views and Compose presentation. See the guides for the exact artifact and toolchain qualification boundaries.

## Qt (Linux)

Enable with `ktstrings { qt { enabled.set(true) } }` (CLI: `--platforms qt`); `collectKtstringsQt` collects the output into `build/outputs/ktstrings/qt` (`qt.outputDirectory`). The runtime itself needs `linuxX64`, `linuxArm64` (or `macosArm64` for development) Kotlin/Native targets, which compile the generated Kotlin; the plugin adds nothing for them.

| Path | Contents |
| --- | --- |
| `<namespace>_<locale>.ts` | One Qt Linguist file per shipped locale plus the source locale. ID-based messages, one per key. |
| `ktstrings-qt.json` | Manifest: namespace, source locale, context, locales and message signatures. |
| `generated/` | `<X>Catalog.{h,cpp}` (C++ plural rules and locale availability, generated from the same ICU4J source as the Kotlin rules) and `<X>Strings.{h,cpp}` (typed accessors and the QML singleton `<X>Strings`). |
| `runtime/` | `CMakeLists.txt` and the `ktstrings::QtResolver` sources (shipped as source because Qt's C++ ABI depends on the compiler and Qt build). |

**Keys.** `<namespace>.<id>`, plus `_<category>` (`zero`, `one`, `two`, `few`, `many`, `other`) for plural messages, for example `appleproof.items.count_other`. Arguments are `%1…%n` in declaration order; translations may reorder, repeat or omit them. A literal `%` is `%%`. The plural selector is an ordinary positional argument.

**Context modes.** `qt.contextNaming` is `ktstrings` (default; one `ktstrings` context for every catalog) or `namespace` (the catalog namespace). The `.qm` lookup includes the `.ts` context, so a lookup needs the context: `QtResolver` calls `translate(context, id)`, trying `ktstrings` first and then the namespace, so both modes work without configuration. Compile with `lrelease -idbased`; `ktstrings_qt_add_qm` does that. ktstrings never runs `lrelease` itself.

**Host usage (CMake).**

```cmake
add_subdirectory(${KTSTRINGS_OUTPUT}/runtime ktstrings-runtime)            # target ktstrings::qt
target_link_libraries(app PRIVATE ktstrings::qt)
ktstrings_qt_add_catalog(app URI Ktstrings.Shop GENERATED_DIR ${KTSTRINGS_OUTPUT}/generated)
ktstrings_qt_add_qm(app_qm TS_DIR ${KTSTRINGS_OUTPUT} QM_DIR ${CMAKE_BINARY_DIR}/ktstrings)
```

`QtResolver` is created for the `.qm` directory and set with `<X>Strings::setResolver()` before the QML engine creates the singleton. It looks keys up in the exact locale (never through `QCoreApplication`'s translator chain), prints integers as plain ASCII digits with no grouping in every locale (the same as Android and React; Apple groups them), and logs a missing key once and returns it.

**QML bindings.** QML does not track what a `Q_INVOKABLE` reads internally. A binding that must follow locale changes has to read the singleton's `preferences` property itself: `text: { ShopStrings.preferences; return ShopStrings.welcome(name) }`.

## Windows (WinUI 3)

Enable with `ktstrings { windows { enabled.set(true) } }` (CLI: `--platforms windows`); `collectKtstringsWindows` collects into `build/outputs/ktstrings/windows` (`windows.outputDirectory`). `windows.resourceFileName` (default `Resources`) names the `.resw` files. Targets: `mingwX64` (and `macosArm64` for development).

| Path | Contents |
| --- | --- |
| `Strings/<locale>/<resourceFileName>.resw` | One resource file per shipped locale plus the source locale; the folder name is the MRT language qualifier. |
| `ktstrings-windows.json` | Manifest. |
| `generated/` | `<X>Catalog.cs` (C# plural rules and locale availability) and `<X>Strings.cs`: the static `Strings` class in `Ktstrings.Generated.<X>`. |

**Keys and resource names.** The logical key is the same as for Qt (`<namespace>.<id>[_<category>]`). The `.resw` name escapes it so it is valid in every MRT path: `a-z` and `0-9` stay, `A-Z` becomes `_` plus the lowercase letter, `_` becomes `__` and `.` becomes `_0` (`appleproof.items.count_other` is `appleproof_0items_0count__other`). The mapping is injective and implemented identically in the compiler and in `ResourceNames` of the C# core. Arguments are `{0}…{n}` in declaration order; a literal `{` or `}` is `{{` or `}}`.

**Host usage (NuGet).** Reference `Latenighthack.Ktstrings.WinUI` (it depends on `Latenighthack.Ktstrings.Core`, a plain `net8.0` assembly with the formatting logic, `LocaleSelection`, `LookupResolver` and `IResourceLookup`). Add the `.resw` files and `generated/*.cs` to the app, then:

```csharp
Strings.Resolver = new KtstringsResolver();           // MRT Core, Language qualifier set to the locale Kotlin chose
Strings.Preferences = new[] { "de-DE", "en-US" };     // default: CultureInfo.CurrentUICulture.Name
var text = Strings.Welcome("Ada");                    // typed accessor
var same = resolver.Resolve("appleproof.welcome", "fr", new object[] { "Ada" });   // a DesktopText.Resource
```

Integer arguments are printed as plain ASCII digits with no grouping in every locale (the same as Android and React; Apple groups them). A missing key is logged once and returned. See [ktstrings-winui](../ktstrings-winui/README.md). Nothing here publishes the NuGet packages; `dotnet pack` writes them to `ktstrings-winui/build/packages`.

## Desktop text values and plural rules

Both desktop platforms resolve what Kotlin chose. `UiText.toDesktopText(preferences)` returns `DesktopText.Literal(text)` or `DesktopText.Resource(key, locale, arguments)`, where `locale` comes from the whole-message `LocaleSelection` over `CatalogAvailability` and `key` carries the CLDR plural category from the generated `CatalogPluralRules`. Server messages decode first and fall back to `Literal(fallbackText)`. The hosts only look up that key in exactly that locale; Qt translator chains and the MRT language list never decide fallback. [Basekit](basekit.md) passes `DesktopText` across its C ABI.

Plural rules are generated from ICU4J at build time as integer comparisons (Kotlin, C++ and C#), so no ICU is needed at runtime and Qt numerus forms are not used. All three implementations are tested against the same ICU4J table.

## Shared parity cases and where they run

[`integration/shared/cases.json`](../integration/shared/cases.json) lists catalog messages, locale preferences, arguments and the expected strings, derived from the Android, Apple and React fixtures. Kotlin resolves each case to `DesktopText` (`integration/shared/kotlin`), and the Qt and WinUI fixtures assert both the chosen key and locale and the final string; the React acceptance runs the cases that list `react`. Qt, WinUI, Android (`%d`) and React print integers as plain ASCII digits with no grouping in every locale (`1234 items`). Apple groups them by locale (`1,234 items`); those cases record Apple's string under `overrides`.

**Several preferred locales.** Kotlin, Apple, Qt, WinUI and Android use an ordered list and, for each message, use the first preference that has a translation of that message (each preference is truncated, `fr-CA` then `fr`), else the source locale. On Android the list is the configuration's `LocaleList` when no `requestedLocale` is given (API 23 has a single configuration locale). On Apple, pass `Locale.preferredLanguages` (`NSLocale.preferredLanguages`) to `AppleMessagesResolver.resolve(text:preferences:)`; the single-locale `resolve(text:requestedLocale:)` considers only that locale. The other platforms differ:

- React: `resolveText` takes one locale. A list given to `i18next.changeLanguage` selects one language for the instance (without `supportedLngs`, the first entry), and a message missing there falls back to the source locale, not to the next preference.

The affected cases carry the platform's own result under `overrides`, with the reason in `divergence`.

| What | macOS | Linux CI | Windows CI |
| --- | --- | --- | --- |
| Runtime Kotlin/Native tests | `macosArm64Test` | `linuxX64Test`, linuxArm64 `test.kexe` (built on x64 by `linkDebugTestLinuxArm64`, run on an arm64 runner) | `mingwX64Test` |
| `.ts` accepted by `lrelease`, Qt resolver and QML tests, `integration/qt` | `scripts/verify-qt.py`, `scripts/verify-desktop-qt.py` | same, with Qt 6.8 | not run |
| C# core tests, generated `Strings`, Windows TFM compile, `integration/winui` (Core resolver) | `scripts/verify-winui.sh`, `scripts/verify-desktop-winui.sh` | not run | `ktstrings-winui/scripts/verify-windows.ps1`, `scripts/verify-desktop-winui.ps1` |
| `.resw` accepted by `makepri`, MRT Core resolver tests | not run | not run | yes |

The platform guides describe packaged-artifact requirements, tested toolchains, and commands to reproduce the acceptance fixtures. [Catalog syntax](catalogs.md), [consumer distribution publication](distribution-publication.md), and [optional Basekit bindings](basekit.md) are shared across these presentation frameworks.
