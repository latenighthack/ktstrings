# Implementation and release gates

The implementation follows ktstrings-handoff.md. Tag-triggered GitHub Actions releases use organization credentials and signing material; no ordinary build or test uploads remotely.

| Gate | Evidence / status |
| --- | --- |
| Foundation | Gradle 9.5.1, Kotlin 2.3.10, AGP 8.13.2, JDK 17; shared 0.2.0 coordinates, plugin marker and isolated candidate repository. |
| Catalog/runtime | Compiler and runtime JVM tests pass, including strict JSON/schema/locale/plural/name validation, typed Kotlin positive/negative compilation, atomic/stale output behavior, server argument validation/fallback, equality and whole-message selection. |
| Android | Library AAR, R8/resource-shrunk non-debuggable release APK and AAB build. Installed API 34 emulator tests pass native English/French/Arabic/Russian/Japanese/regional resolution, literals/escaping/repeated/reordered/omitted arguments/server fallbacks, Android Views binding/configured-context defaults, and Compose language switching with the same message reference. Reversed plugin order builds under configuration cache. |
| Apple independent consumer | Static/dynamic resource-bearing XCFramework, universal slices, Foundation native formatting, direct-Xcode simulator/actual device release archive inspection, macOS lookup and signature checks passed. See docs/apple.md and verification scripts. |
| React | Installed npm tarball declaration/type-negative/runtime/SSR/hydration/language-switching and production bundle gates passed. Actual locale assets and eager modules are in the package. |
| Desktop (Qt, WinUI) | Runtime klibs for `linuxX64`, `linuxArm64` and `mingwX64`; generated plural rules checked against ICU4J in Kotlin, C++ and C#; `.ts` accepted by `lrelease` and Qt resolver/QML tests on macOS and Linux (`scripts/verify-qt.py`, `scripts/verify-desktop-qt.py`); C# core tests, Windows TFM compile and local NuGet packs on macOS (`scripts/verify-winui.sh`, `scripts/verify-desktop-winui.sh`). `makepri` over the `.resw` and MRT Core tests run in the Windows CI job. The `integration/qt` and `integration/winui` fixtures resolve `integration/shared/cases.json`. NuGet packages are packed locally, not published. |
| Published consumers | Isolated plugin-marker/compiler/runtime resolution and enabled platform builds pass at baseline and changed candidate versions. No composite substitution or Maven Local is used. |
| Basekit | Optional recognition/conversion and real KSP/JVM/JS/TypeScript/browser plus packaged static Apple simulator/release archive dogfood pass in the isolated `../basekit-ktstrings-adoption` worktree, branch `feat/ktstrings-adoption`, commit `b0f345f`. The original basekit checkout remains untouched. |
| Central release | Metadata/checksums and signed local candidates for all 14 publications are verified with a disposable test key. The tag-triggered release workflow uses organization secrets, audits signed candidates, automatically publishes to Central, and checks all deployed artifact contents after propagation. |

Reproduce local gates with the commands documented in docs/release.md. Instrumented Android release fixtures retain externally invoked test APIs while still running R8 and native resource shrinking; these retention rules belong to the acceptance fixture, not consumer catalogs.
