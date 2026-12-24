#requires -Version 7.4
[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidatePattern('^[1-9][0-9]{0,2}\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,4})$')][string]$Version,
    [string]$PublicKey = "$PSScriptRoot\tools\distribution\production-public.der",
    [switch]$Lab
)
$ErrorActionPreference='Stop'
Push-Location $PSScriptRoot
try {
    $key=(Resolve-Path -LiteralPath $PublicKey).Path
    if (!$Lab) {
        $pin=(Get-Content -Raw -LiteralPath 'tools/distribution/production-public.sha256').Trim()
        if ($pin -ne (Get-FileHash -LiteralPath $key).Hash) { throw 'Clé publique non approuvée' }
        if ([version]$Version -le [version]'1.0.194') { throw 'Version antérieure ou réservée' }
    } elseif (!(Test-Path -LiteralPath "$(Split-Path $key)\DO-NOT-PUBLISH.txt")) { throw 'Clé de recette requise' }
    if (!$env:JAVA_HOME -and (Test-Path "$HOME\.jdks\temurin-25.0.5\bin\jpackage.exe")) {
        $env:JAVA_HOME="$HOME\.jdks\temurin-25.0.5"
    }
    if (!(Test-Path "$env:JAVA_HOME\bin\jpackage.exe")) { throw 'Configurer JAVA_HOME pour un JDK 25 x64' }
    $channel=if ($Lab) {'Lab'} else {'Update'}
    $work=(New-Item -ItemType Directory -Path "build\$channel-$Version-$([guid]::NewGuid().ToString('N').Substring(0,8))").FullName
    foreach ($item in 'gradle','gradlew.bat','build.gradle.kts','settings.gradle.kts','tools\store','tools\distribution','src\main\java','src\test') {
        $dest=Join-Path $work $item
        [IO.Directory]::CreateDirectory((Split-Path $dest)) | Out-Null
        Copy-Item -LiteralPath $item -Destination $dest -Recurse
    }
    # Ship only tracked assets, using their current working-tree contents.
    $assets=git -c core.quotepath=false ls-files -- src/main/resources
    if ($LASTEXITCODE -or !$assets) { throw 'Impossible de vérifier les ressources' }
    foreach ($file in $assets) {
        $dest=Join-Path $work $file
        [IO.Directory]::CreateDirectory((Split-Path $dest)) | Out-Null
        Copy-Item -LiteralPath $file -Destination $dest
    }
    if (Test-Path build/toolchain/wix314-binaries.zip) {
        [IO.Directory]::CreateDirectory("$work\build\toolchain") | Out-Null
        Copy-Item build/toolchain/wix314-binaries.zip "$work\build\toolchain"
    }
    Write-Host "Dossier de compilation $work"
    & "$work\tools\distribution\New-Candidate.ps1" -Version $Version -PublicKey $key -OnlineTests
    $dir=(Get-Item "$work\build\candidate-*\windows-$Version").FullName
    if (!(Test-Path "$dir\build-report.json")) { throw 'Rapport manquant' }
    Write-Host "Candidat testé, sans publication. Dossier $dir"
    Write-Host "SHA-256 $((Get-FileHash -LiteralPath "$dir\CookieCore-Setup-$Version-x64.exe").Hash)"
} finally { Pop-Location }
