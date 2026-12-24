#requires -Version 7.4
[CmdletBinding()]
param([Parameter(Mandatory)][ValidatePattern('^[1-9][0-9]{0,2}\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,4})$')][string]$Version,
      [Parameter(Mandatory)][string]$PublicKey,
      [switch]$OnlineTests)
$ErrorActionPreference='Stop'
$key=(Resolve-Path -LiteralPath $PublicKey).Path
$jdk=$env:JAVA_HOME
if (!(Test-Path "$jdk\bin\jpackage.exe")) { throw 'Set JAVA_HOME to JDK 25 x64' }
$prior=$env:COOKIECORE_IMAGE_SMOKE
Push-Location "$PSScriptRoot\..\.."
try {
    $build="build/candidate-$Version-$([guid]::NewGuid().ToString('N').Substring(0,8))"
    $options=@("-PreleaseVersion=$Version","-PdistributionBuildDirectory=$build","-PupdatePublicKeyFile=$key",'-PrequireUpdatePublicKey=true')
    if ($PWD.Path -match '[^\x00-\x7F]') {
        # The Windows Java launcher decodes Gradle worker @files in the native code page.
        $options+='-Dorg.gradle.jvmargs=-Dfile.encoding=COMPAT'
    }
    if ($OnlineTests) {
        $env:COOKIECORE_IMAGE_SMOKE='true'
        $options+='-PprismIntegration=true'
    }
    ./gradlew.bat check packageWindowsExe @options
    if ($LASTEXITCODE) { throw 'Build or tests failed' }
    $build=(Resolve-Path -LiteralPath $build).Path
    $dir="$build/windows-$Version"
    ./tools/store/Test-AppImage.ps1 -Version $Version -Jdk $jdk -ImageDirectory "$dir/image/CookieCore-$Version" -ExecutableName "CookieCore-$Version.exe" -EvidenceDirectory "$build/smoke"
    if ($LASTEXITCODE) { throw 'Smoke test failed' }
    Write-Host "Candidate only. No publication. $dir"
} finally {
    $env:COOKIECORE_IMAGE_SMOKE=$prior
    Pop-Location
}

