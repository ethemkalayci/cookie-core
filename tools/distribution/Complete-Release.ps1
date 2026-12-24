# Run only from a reviewed checkout. This tool cannot upload or publish.
[CmdletBinding()]
param([Parameter(Mandatory)][string]$Candidate,
      [Parameter(Mandatory)][string]$Previous,
      [Parameter(Mandatory)][string]$PublicKey,
      [Parameter(Mandatory)][string]$PrivateKey,
      [Parameter(Mandatory)][ValidateSet('Lab','Production')][string]$Channel,
      [string]$ApprovedSetupSHA256, [string]$ReviewedVerifierClasspath)
$ErrorActionPreference='Stop'
function Invoke-ReleaseJava {
    & "$env:JAVA_HOME\bin\java.exe" @args
    if ($LASTEXITCODE) { throw "Java release verification failed ($LASTEXITCODE)" }
}
$root=(Resolve-Path "$PSScriptRoot\..\..").Path
$dir=(Resolve-Path -LiteralPath $Candidate).Path
$report=Get-Content -Raw -LiteralPath "$dir\build-report.json" | ConvertFrom-Json
$v=$report.Version
if ($v -cnotmatch '^[1-9][0-9]{0,2}\.[0-9]{1,3}\.[0-9]{1,5}$' -or [version]$Previous -ge [version]$v) { throw 'Expected upgrade' }
$exe="CookieCore-Setup-$v-x64.exe"
$app="$dir\image\CookieCore-$v\app"
$private=(Resolve-Path -LiteralPath $PrivateKey).Path
if ($private.StartsWith("$root\",[StringComparison]::OrdinalIgnoreCase)) { throw 'Private key inside checkout' }
$lab=Test-Path -LiteralPath "$(Split-Path $private)\DO-NOT-PUBLISH.txt"
if ($lab -ne ($Channel -eq 'Lab')) { throw 'Key environment mismatch' }
$hash=(Get-FileHash -LiteralPath "$dir\$exe").Hash
$pin=(Get-FileHash -LiteralPath $PublicKey).Hash
if ($pin -ne $report.TrustAnchorSHA256 -or $hash -ne $report.SHA256) { throw 'Build report mismatch' }
$verifyClasspath="$app\*"
if ($Channel -eq 'Production') {
    if (-not $ReviewedVerifierClasspath) { throw 'Independent reviewed verifier required on signing workstation' }
    $verifyClasspath=$ReviewedVerifierClasspath
    # Pin the approved public key independently of the build report.
    $expected=(Get-Content -Raw "$PSScriptRoot\production-public.sha256").Trim()
    if ($pin -ne $expected -or $hash -ne $ApprovedSetupSHA256 -or $v -in '1.0.189','1.0.191','1.0.192','1.0.193') { throw 'Production approval missing or lab version' }
}
Invoke-ReleaseJava "$PSScriptRoot\InspectTrustAnchor.java" "$app\cookie-core.jar" $PublicKey
$out=New-Item -ItemType Directory -Path "$dir\$Channel-staging"
Copy-Item -LiteralPath "$dir\$exe" -Destination $out
if ((Get-FileHash "$out\$exe").Hash -ne $hash) { throw 'Copy mismatch' }
if ($Channel -eq 'Production' -and $private.EndsWith('.dpapi')) {
    if ($private -ne "$env:LOCALAPPDATA\CookiesStudio\CookieCore-Signing\private.dpapi") { throw 'Unexpected signer' }
    $start=[Diagnostics.ProcessStartInfo]::new("$env:JAVA_HOME\bin\java.exe")
    $start.UseShellExecute=$false
    $start.RedirectStandardInput=$true
    $start.CreateNoWindow=$true
    foreach ($arg in @("$PSScriptRoot\SignRelease.java",$v,"$out\$exe",'--stdin',$PublicKey,$out.FullName)) {
        $start.ArgumentList.Add($arg)
    }
    $process=[Diagnostics.Process]::Start($start)
    try {
        $raw=[Security.Cryptography.ProtectedData]::Unprotect([IO.File]::ReadAllBytes($private),$null,'CurrentUser')
        try { $process.StandardInput.BaseStream.Write($raw,0,$raw.Length) }
        finally { [Array]::Clear($raw,0,$raw.Length) }
    } finally { $process.StandardInput.Close() }
    $process.WaitForExit()
    if ($process.ExitCode) { throw 'Signing failed' }
} else {
    Invoke-ReleaseJava "$PSScriptRoot\SignRelease.java" $v "$out\$exe" $private $PublicKey "$out"
}
Invoke-ReleaseJava -cp $verifyClasspath "$PSScriptRoot\VerifyRelease.java" $Previous $v "$out\$exe" $PublicKey "$out"
$notice=if ($lab) {'RECETTE INTERNE UNIQUEMENT. Ne pas publier.'} else {'Candidat signé. Validation humaine requise.'}
@"
# Cookie Core $v pour Windows x64

$notice

Cette version inclut Java 25 et JavaFX 25. Elle vérifie la signature des mises à jour et conserve la version précédente pour la récupération.
Installez avec $exe puis ouvrez CookieCore-$v dans le menu Démarrer.
Consultez le guide Windows pour Prism, les données conservées et la désinstallation.

SHA-256 du programme d’installation — $hash
"@ | Set-Content -Encoding utf8 "$out\NOTES.md"
Rename-Item -LiteralPath $out.FullName -NewName "$Channel-verified"
