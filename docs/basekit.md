# Optional Basekit adoption

ktstrings works independently of Basekit. Basekit’s optional integration recognizes runtime text types and catalog subclasses in ViewModel presentation state. Generated Apple bindings preserve native objects; generated React bindings call the catalog’s Kotlin/JS encoder and import the installed catalog package’s UiText union. Nullable fields and supported lists are preserved, and existing String fields keep their behavior.

Configure the catalog once in the consumer’s KSP options:

```kotlin
ksp {
    arg("basekit.viewmodel.ktstrings.reactModule", "@example/localization")
    arg("basekit.viewmodel.ktstrings.encoder", "com.example.localization.encodeKtstringsText")
}
```

The owning module applies both plugins. Their task wiring generates catalog Kotlin before KSP without per-field adapters. Use the generated React hook or packaged Apple resolver at presentation time. Mutator inputs require an explicit validated conversion adapter.

The tested Basekit adoption is available locally on branch `feat/ktstrings-adoption` in the sibling `basekit-ktstrings-adoption` worktree. It adds an opt-in `demo-localization` module, preserving builds of applications that do not use localization. Its catalog includes a greeting, item-count plural, known server reference, unknown reference with fallback, historical literal, nullable text and a list.

Inside that Basekit worktree, provide an explicit published candidate repository before the Central release:

```sh
./gradlew -PktstringsDemo=true -PktstringsRepository=/path/to/candidate-repository \
  :demo-localization:jvmTest :demo-localization:jsBrowserProductionLibraryDistribution \
  :demo-localization:collectBasekitReact :demo-localization:collectKtstringsReact \
  :demo-localization:assembleKtstringsReleaseXCFramework :demo-localization:collectBasekitAppleSwift
node integration/localization-react/verify.mjs
python3 scripts/verify-localization-apple.py
```

The demo resolved independently published plugin/compiler/runtime coordinates. Its npm tarballs passed TypeScript compilation and real Chromium language switching with intact shared message state. Its resource-bearing static XCFramework passed compilation of generated KVO bindings, Foundation resolution in an iOS simulator, simulator signature verification, and localization retention in an actual device release archive. No global Maven Local or per-field adapter was used.

## Desktop bundle: Qt and Windows

basekit links its shared Kotlin into one Kotlin/Native shared library per app, built for `linuxX64`, `linuxArm64` and `mingwX64` (plus `macosArm64` for development). ktstrings does not depend on basekit; basekit's generated wrappers resolve the values below with the host resolvers.

Enable the outputs with `ktstrings { qt { enabled.set(true) }; windows { enabled.set(true) } }`. Basekit's desktop bundle should depend on these tasks of the module that applies the plugin:

| Task | Output directory (default) | Contents |
| --- | --- | --- |
| `generateKtstrings` | `build/generated/ktstrings/catalog` | All generated outputs, including `kotlin/` (needed by `linuxX64`, `linuxArm64`, `mingwX64` and macOS targets). |
| `collectKtstringsQt` | `build/outputs/ktstrings/qt` (`ktstrings.qt.outputDirectory`) | `<namespace>_<locale>.ts` Qt Linguist files, `ktstrings-qt.json`, `generated/` (C++ catalog, plural rules and the QML singleton) and `runtime/` (CMake project with `ktstrings::qt`, `ktstrings_qt_add_catalog` and `ktstrings_qt_add_qm`). |
| `collectKtstringsWindows` | `build/outputs/ktstrings/windows` (`ktstrings.windows.outputDirectory`) | `Strings/<locale>/<resourceFileName>.resw`, `ktstrings-windows.json` and `generated/` (C# `Catalog` and the static `Strings` class). |
| `archiveKtstringsQt` / `archiveKtstringsWindows` | `build/outputs/ktstrings/{qt,windows}-distribution/ktstrings-{qt,windows}.zip` | Reproducible zip of the collected directory. |

The collect tasks are `Sync` tasks: a custom `outputDirectory` is cleaned of anything else. Setting `qt.publicationName` or `windows.publicationName` (requires `maven-publish` and the output enabled) attaches the zip to that publication with classifier `ktstrings-qt` or `ktstrings-windows`. `qt.contextNaming` is `ktstrings` (default) or `namespace`; `windows.resourceFileName` defaults to `Resources`. Linux and mingw Kotlin/Native targets need no extra plugin wiring: they compile the generated `commonMain` Kotlin. The ktstrings runtime publishes `linuxX64`, `linuxArm64` and `mingwX64` klibs.

### Passing text across the C ABI

Keep `UiText` in shared state and encode it when it crosses the ABI:

```kotlin
val text: DesktopText = message.toDesktopText(preferences)      // preferences: the user's ordered locale list
when (text) {
    is DesktopText.Literal -> text.text
    is DesktopText.Resource -> { text.key; text.locale; text.arguments }   // ArgumentValue.StringValue / IntValue, declaration order
}
```

`key` is `<namespace>.<id>` plus `_<category>` for plural messages and `locale` is the BCP 47 locale `LocaleSelection` chose over the user's preferences and the message's shipped locales (whole-message fallback). `Messages.toDesktopText(serverText, preferences, genericFallback)` decodes server messages first. The host must look up `key` in exactly `locale`. Both desktop hosts print integer arguments as plain ASCII digits with no grouping in every locale, the same as Android and React (Apple groups them by locale):

- Qt: `ktstrings::QtResolver(qmDirectory).resolve(key, locale, QVariantList{...})` (`int` arguments become `QVariant(int)`; integers are printed as plain ASCII digits).
- WinUI: `new KtstringsResolver().Resolve(key, locale, new object[] { ... })` from `Latenighthack.Ktstrings.WinUI`; `Latenighthack.Ktstrings.Core.LookupResolver` takes any `IResourceLookup` where MRT Core is not available.

Plural categories come from generated integer-only rules (from ICU4J, no ICU at runtime); negative counts are rejected. For text the UI renders without a view model, use the generated `<X>Strings` QML singleton or C# `Strings` class, which apply the same locale selection and plural rules in the host language. Details, resource-name escaping, the QML binding caveat and the verification matrix are in [UI platform support](platform-support.md#qt-linux).

Both hosts are exercised by [`integration/qt`](../integration/qt) and [`integration/winui`](../integration/winui), which resolve the shared cases of `integration/shared/cases.json` from Kotlin-produced `DesktopText` JSON. Nothing publishes the NuGet packages yet; `dotnet pack` writes `Latenighthack.Ktstrings.Core` and `.WinUI` to `ktstrings-winui/build/packages`.
