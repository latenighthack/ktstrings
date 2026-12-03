<#
.SYNOPSIS
  Builds and runs the integration/winui fixture on Windows, including the MRT Core tests.

.DESCRIPTION
  1. Gradle: writeDesktopText + collectKtstringsWindows in integration/winui (plugin, compiler and runtime come from this
     repository through includeBuild).
  2. Packs Latenighthack.Ktstrings.Core and .WinUI into ktstrings-winui/build/packages (a local NuGet source; nothing is pushed).
  3. makepri over the collected output (Strings/<locale>/Resources.resw) -> integration/winui/build/pri/appleproof.pri.
  4. dotnet test SharedCases (net8.0, Core package) and SharedCasesWindows (MRT Core through the WinUI package).
  Requires the Windows SDK (makepri.exe) and the .NET 8 SDK.
#>
$ErrorActionPreference = 'Stop'
$root = Resolve-Path (Join-Path $PSScriptRoot '..')
$fixture = Join-Path $root 'integration\winui'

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

# A bare `bash` can resolve to the WSL launcher in System32; prefer the one installed with Git.
function Find-Bash {
  $git = Get-Command git.exe -ErrorAction SilentlyContinue
  if ($git) {
    $candidate = Join-Path (Split-Path (Split-Path $git.Source)) 'bin\bash.exe'
    if (Test-Path $candidate) { return $candidate }
  }
  return 'bash'
}

Push-Location $root
try {
  & (Find-Bash) ./gradlew -p integration/winui writeDesktopText collectKtstringsWindows --console=plain --max-workers=2
  if ($LASTEXITCODE) { throw 'gradle failed' }

  $packages = Join-Path $root 'ktstrings-winui\build\packages'
  if (Test-Path $packages) { Remove-Item -Recurse -Force $packages }
  dotnet pack ktstrings-winui/src/Latenighthack.Ktstrings.Core -c Release
  if ($LASTEXITCODE) { throw 'pack Core failed' }
  dotnet pack ktstrings-winui/src/Latenighthack.Ktstrings.WinUI -c Release
  if ($LASTEXITCODE) { throw 'pack WinUI failed' }
  # A previously restored 0.2.0 would shadow the fresh package.
  $cache = if ($env:NUGET_PACKAGES) { $env:NUGET_PACKAGES } else { Join-Path $env:USERPROFILE '.nuget\packages' }
  Remove-Item -Recurse -Force (Join-Path $cache 'latenighthack.ktstrings.core'), (Join-Path $cache 'latenighthack.ktstrings.winui') -ErrorAction SilentlyContinue

  $makepri = Find-MakePri
  $windows = Join-Path $fixture 'build\outputs\ktstrings\windows'
  $pri = Join-Path $fixture 'build\pri'
  New-Item -ItemType Directory -Force $pri | Out-Null
  $config = Join-Path $pri 'priconfig.xml'
  & $makepri createconfig /cf $config /dq en /pv 10.0.0 /o
  if ($LASTEXITCODE) { throw 'makepri createconfig failed' }
  Remove-PriPackaging $config
  Remove-Item (Join-Path $pri 'appleproof*.pri') -ErrorAction SilentlyContinue
  & $makepri new /pr $windows /cf $config /of (Join-Path $pri 'appleproof.pri') /in Ktstrings /o
  if ($LASTEXITCODE) { throw 'makepri new failed (the generated .resw was rejected)' }
  if (Test-Path (Join-Path $pri 'appleproof.language-*.pri')) { throw 'makepri split appleproof.pri by language' }
  & $makepri dump /if (Join-Path $pri 'appleproof.pri') /of (Join-Path $pri 'appleproof.dump') /dt detailed /o | Out-Null
  Write-Host "makepri OK: $pri\appleproof.pri"

  Push-Location $fixture
  try {
    dotnet test tests/SharedCases -c Release
    if ($LASTEXITCODE) { throw 'SharedCases tests failed' }
    dotnet test tests/SharedCasesWindows -c Release -p:Platform=x64
    if ($LASTEXITCODE) { throw 'SharedCasesWindows (MRT Core) tests failed' }
  } finally { Pop-Location }
} finally { Pop-Location }
