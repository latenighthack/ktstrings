#!/usr/bin/env bash
# Builds and runs the integration/winui fixture end to end on macOS/Linux:
#   1. ./gradlew -p integration/winui writeDesktopText collectKtstringsWindows  (plugin, compiler and runtime come from this
#      repository through includeBuild, as in integration/apple; Kotlin resolves the shared cases to DesktopText JSON)
#   2. packs Latenighthack.Ktstrings.Core and .WinUI into ktstrings-winui/build/packages (a local NuGet source; nothing is pushed)
#   3. dotnet test integration/winui/tests/SharedCases: the shared cases through the generated Strings class and the Core
#      LookupResolver over a .resw-reading IResourceLookup, with the Kotlin-produced DesktopText values
#   4. compiles integration/winui/tests/SharedCasesWindows against the WinUI package (its MRT Core tests need Windows:
#      scripts/verify-desktop-winui.ps1)
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

export DOTNET_ROOT="${DOTNET_ROOT:-/opt/homebrew/opt/dotnet/libexec}"
[ -d "$DOTNET_ROOT" ] || unset DOTNET_ROOT
export DOTNET_ROLL_FORWARD="${DOTNET_ROLL_FORWARD:-Major}"
export DOTNET_CLI_TELEMETRY_OPTOUT=1

echo "==> Generating the fixture output with Gradle"
./gradlew -p integration/winui writeDesktopText collectKtstringsWindows --console=plain --max-workers=2

echo "==> Packing Latenighthack.Ktstrings.Core and .WinUI (local directory only)"
rm -rf ktstrings-winui/build/packages
dotnet pack ktstrings-winui/src/Latenighthack.Ktstrings.Core -c Release
dotnet pack ktstrings-winui/src/Latenighthack.Ktstrings.WinUI -c Release
ls ktstrings-winui/build/packages

# A previously restored 0.2.0 would shadow the fresh package.
packages="${NUGET_PACKAGES:-$HOME/.nuget/packages}"
rm -rf "$packages"/latenighthack.ktstrings.core "$packages"/latenighthack.ktstrings.winui

cd integration/winui
echo "==> Shared cases (net8.0)"
dotnet test tests/SharedCases -c Release

echo "==> Windows-targeted project (compile only on this host)"
dotnet build tests/SharedCasesWindows -c Release
dotnet test tests/SharedCasesWindows -c Release --no-build

echo
echo "Not run on this host (needs Windows; scripts/verify-desktop-winui.ps1): makepri over the generated .resw and the MRT Core tests."
