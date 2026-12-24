#requires -Version 7.4
[CmdletBinding()]
param([Parameter(Mandatory)][string]$Candidate,
      [Parameter(Mandatory)][string]$Previous,
      [Parameter(Mandatory)][ValidatePattern('^[0-9a-fA-F]{64}$')][string]$ApprovedSetupSHA256)
$ErrorActionPreference='Stop'
$dir=(Resolve-Path -LiteralPath $Candidate).Path
Push-Location $PSScriptRoot
try {
    if (!$env:JAVA_HOME) { $env:JAVA_HOME="$HOME\.jdks\temurin-25.0.5" }
    $public="$PSScriptRoot\tools\distribution\production-public.der"
    $private="$env:LOCALAPPDATA\CookiesStudio\CookieCore-Signing\private.dpapi"
    if ((Get-FileHash $public).Hash -ne (Get-FileHash "$(Split-Path $private)\public.der").Hash) { throw 'Clé locale différente' }
    $verifier=(New-Item -ItemType Directory "build\verifier-$([guid]::NewGuid())").FullName
    $gson=@(Get-ChildItem "$HOME\.gradle\caches\modules-2\files-2.1\com.google.code.gson\gson\2.14.0" -Filter gson-2.14.0.jar -Recurse)
    if ($gson.Count -ne 1 -or (Get-FileHash $gson[0]).Hash -ne '2CBD119BF1961C28788310963DC80BA65F58CDEEC1DD139C8BDB1240FAA2C36F') { throw 'Vérifier la dépendance Gson' }
    $base='src/main/java/be/cookies/studio/core/distribution'
    & "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -cp $gson[0].FullName -d $verifier "$base/Release.java" "$base/ReleaseClient.java" tools/distribution/CheckPublishedUpdate.java
    if ($LASTEXITCODE) {throw 'Compilation du vérificateur impossible'}
    $cp="$verifier;$($gson[0].FullName)"
    ./tools/distribution/Complete-Release.ps1 -Candidate $dir -Previous $Previous -Channel Production -PrivateKey $private -PublicKey $public -ApprovedSetupSHA256 $ApprovedSetupSHA256 -ReviewedVerifierClasspath $cp
    Write-Host "Fichiers signés et vérifiés dans $dir\Production-verified"
    Write-Host "Vérificateur $verifier"
} finally { Pop-Location }
