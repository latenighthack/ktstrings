# ktstrings-winui

.NET side of the ktstrings Windows (WinUI 3) output.

| Project | Target | Package |
| --- | --- | --- |
| `src/Latenighthack.Ktstrings.Core` | `net8.0` | `Latenighthack.Ktstrings.Core`: `LocaleSelection`, `ResourceNames`, `KtstringsFormatter`, `MissingResource`, `LookupResolver`, `IResourceLookup`, `IKtstringsResolver` |
| `src/Latenighthack.Ktstrings.WinUI` | `net8.0-windows10.0.19041.0` | `Latenighthack.Ktstrings.WinUI`: `KtstringsResolver` over MRT Core. Depends on the Core package and `Microsoft.WindowsAppSDK` |

The two assemblies ship as two NuGet packages (the WinUI package depends on the Core package), so the platform-neutral logic
is testable on macOS/Linux and reusable without the Windows App SDK. Version `0.2.0`.

## Using it from a WinUI app

1. Generate with `--platforms windows`. Output in `<output>/windows/`: `Strings/<locale>/Resources.resw`,
   `ktstrings-windows.json`, and `generated/<Namespace>Catalog.cs` + `generated/<Namespace>Strings.cs`.
2. Add the `.resw` files to the app (they become `Resources` in `resources.pri`, language from the folder name) and the generated
   `.cs` files to the compilation.
3. Reference `Latenighthack.Ktstrings.WinUI`.
4. At startup: `Strings.Resolver = new KtstringsResolver();` (namespace `Ktstrings.Generated.<PascalNamespace>`), optionally
   `Strings.Preferences = new[] { "de-DE", "en-US" }` (default: `CultureInfo.CurrentUICulture.Name`).
5. For Kotlin-resolved `DesktopText.Resource(key, locale, arguments)`, call `resolver.Resolve(key, locale, arguments)`.

Locale choice and plural category are decided in generated code (same rules as Kotlin, see [Locale matching](../docs/catalogs.md#locale-matching)); MRT only looks up the exact locale.
Integer arguments are printed as plain ASCII digits with no grouping (`-` for negatives) in every locale, as on
every ktstrings platform.

`KtstringsResolver()` uses `new ResourceManager()`, so it reads whatever `resources.pri` the app loads; every language
looked up must be in a PRI that is loaded. A PRI built by hand with `makepri` must have the `<packaging>` section removed from
`priconfig.xml`, otherwise languages other than the default are split into `*.language-<tag>.pri` files that
`ResourceManager(fileName)` does not load. The same applies in principle to a packaged app distributed as a bundle with
language resource packs: Windows installs only the packs for the user's languages, so `Preferences` naming another language
would not find it (not tested here).

A custom `.resw` file name is passed as `new KtstringsResolver(new ResourceManager(), "<name>")`.

## Tests and verification

- macOS/Linux: `scripts/verify-winui.sh` (repository root) runs the Gradle fixtures task, the Core tests, compiles the Windows
  projects and packs both packages to `build/packages`.
- Windows: `scripts/verify-windows.ps1` runs `makepri` over the generated `.resw` and the MRT Core tests.
