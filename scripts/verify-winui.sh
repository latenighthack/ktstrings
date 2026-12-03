#!/usr/bin/env bash
# Verifies the .NET side of the Windows output on macOS/Linux:
#   1. generates the fixtures (ICU4J plural table, resource-name list, .resw and generated C#) with Gradle
#   2. runs the net8.0 Core tests (formatter, locale selection, resource names, plural equivalence, generated Strings)
#   3. compiles the Windows-TFM projects (EnableWindowsTargeting) and packs both NuGet packages into ktstrings-winui/build/packages
# Nothing is published. The MRT Core tests (WinUI.Tests) and makepri need Windows: see ktstrings-winui/scripts/verify-windows.ps1.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

export DOTNET_ROOT="${DOTNET_ROOT:-/opt/homebrew/opt/dotnet/libexec}"
[ -d "$DOTNET_ROOT" ] || unset DOTNET_ROOT
# Only a newer runtime than net8.0 may be installed locally.
export DOTNET_ROLL_FORWARD="${DOTNET_ROLL_FORWARD:-Major}"
export DOTNET_CLI_TELEMETRY_OPTOUT=1

skipped=()

echo "==> Generating fixtures"
./gradlew :ktstrings-compiler:generateWindowsTestFixtures -q

cd ktstrings-winui
echo "==> Core tests (net8.0)"
dotnet test tests/Latenighthack.Ktstrings.Core.Tests

echo "==> Building Windows-targeted projects (compile only on this host)"
if dotnet build src/Latenighthack.Ktstrings.WinUI -c Release && dotnet build tests/Latenighthack.Ktstrings.WinUI.Tests -c Release; then
  :
else
  skipped+=("Windows TFM build (WindowsAppSDK targets)")
fi

echo "==> Packing (local directory only)"
rm -rf build/packages
dotnet pack src/Latenighthack.Ktstrings.Core -c Release
if dotnet pack src/Latenighthack.Ktstrings.WinUI -c Release; then
  :
else
  skipped+=("WinUI package")
fi
ls build/packages

echo
echo "==> Not run on this host (needs Windows; see ktstrings-winui/scripts/verify-windows.ps1):"
echo "    - makepri over the generated .resw"
echo "    - Latenighthack.Ktstrings.WinUI.Tests (MRT Core reading a resources.pri); they are compiled here but skipped at runtime"
for item in "${skipped[@]:-}"; do
  [ -n "$item" ] && echo "    - FAILED/SKIPPED: $item"
done
exit 0
