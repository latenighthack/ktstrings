<#
.SYNOPSIS
  Windows verification of the WinUI output: makepri over the generated .resw, then the tests that read through MRT Core.

.DESCRIPTION
  Requires: the Windows SDK (makepri.exe), the .NET 8 SDK, and fixtures from
  `./gradlew :ktstrings-compiler:generateWindowsTestFixtures` (run from the repository root, bash or PowerShell).
  Called by the Windows CI job (T09).

.PARAMETER Fixtures  Directory produced by generateWindowsTestFixtures (default: ktstrings-winui/build/fixtures).
.PARAMETER Output    Directory for the generated priconfig.xml and .pri files (default: ktstrings-winui/build/pri).
.PARAMETER Gradle    Also run the Gradle fixtures task first.
#>
param(
  [string]$Fixtures = (Join-Path $PSScriptRoot '..\build\fixtures'),
  [string]$Output = (Join-Path $PSScriptRoot '..\build\pri'),
  [switch]$Gradle
)
$ErrorActionPreference = 'Stop'
$winui = Resolve-Path (Join-Path $PSScriptRoot '..')

if ($Gradle) {
  Push-Location (Join-Path $winui '..')
  try { & bash ./gradlew ':ktstrings-compiler:generateWindowsTestFixtures' -q; if ($LASTEXITCODE) { throw 'gradle failed' } } finally { Pop-Location }
}

function Find-MakePri {
  $cmd = Get-Command makepri.exe -ErrorAction SilentlyContinue
  if ($cmd) { return $cmd.Source }
  $kits = Join-Path ${env:ProgramFiles(x86)} 'Windows Kits\10\bin'
  $found = Get-ChildItem $kits -Recurse -Filter makepri.exe -ErrorAction SilentlyContinue |
    Where-Object { $_.FullName -match '\\x64\\' } | Sort-Object FullName -Descending | Select-Object -First 1
  if (-not $found) { throw 'makepri.exe not found; install the Windows 10/11 SDK' }
  return $found.FullName
}

# createconfig's default config has a <packaging> section that splits the PRI by language (and scale, DXFeatureLevel): the
# target file then holds only the default language and the rest goes to <name>.language-<tag>.pri, which
# ResourceManager(fileName) does not load. Without the section makepri writes one PRI holding every language.
# https://learn.microsoft.com/en-us/windows/uwp/app-resources/makepri-exe-configuration
function Remove-PriPackaging([string]$Config) {
  [xml]$xml = Get-Content -Raw $Config
  $packaging = $xml.SelectSingleNode('/resources/packaging')
  if ($packaging) { [void]$packaging.ParentNode.RemoveChild($packaging) }
  $xml.Save($Config)
}

$makepri = Find-MakePri
New-Item -ItemType Directory -Force $Output | Out-Null
$Fixtures = Resolve-Path $Fixtures
$Output = Resolve-Path $Output

# One PRI per generated catalog: <catalog>/windows holds Strings/<locale>/Resources.resw.
foreach ($catalog in 'shop', 'plurals') {
  $root = Join-Path $Fixtures "$catalog\windows"
  $config = Join-Path $Output "$catalog.priconfig.xml"
  $pri = Join-Path $Output "$catalog.pri"
  # Default qualifiers: the catalog's source locale is the default language.
  & $makepri createconfig /cf $config /dq en /pv 10.0.0 /o
  if ($LASTEXITCODE) { throw "makepri createconfig failed for $catalog" }
  Remove-PriPackaging $config
  Remove-Item (Join-Path $Output "$catalog*.pri") -ErrorAction SilentlyContinue
  & $makepri new /pr $root /cf $config /of $pri /in Ktstrings /o
  if ($LASTEXITCODE) { throw "makepri new failed for $catalog (the generated .resw was rejected)" }
  if (Test-Path (Join-Path $Output "$catalog.language-*.pri")) { throw "makepri split $catalog.pri by language" }
  & $makepri dump /if $pri /of (Join-Path $Output "$catalog.dump") /dt detailed /o | Out-Null
  Write-Host "makepri OK: $pri"
}

Push-Location $winui
try {
  dotnet test tests/Latenighthack.Ktstrings.Core.Tests "-p:KtstringsFixtures=$Fixtures"
  if ($LASTEXITCODE) { throw 'Core tests failed' }
  dotnet test tests/Latenighthack.Ktstrings.WinUI.Tests "-p:KtstringsPriDirectory=$Output" -p:Platform=x64
  if ($LASTEXITCODE) { throw 'WinUI (MRT Core) tests failed' }
} finally { Pop-Location }
