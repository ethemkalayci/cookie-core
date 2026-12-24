#requires -Version 7.4
[CmdletBinding(SupportsShouldProcess)]
param([Parameter(Mandatory)][string]$Candidate,
      [Parameter(Mandatory)][string]$Previous,
      [Parameter(Mandatory)][ValidatePattern('^[0-9a-fA-F]{64}$')][string]$ApprovedSetupSHA256,
      [Parameter(Mandatory)][string]$Notes,
      [switch]$Publish)
$ErrorActionPreference='Stop'
$root=(Resolve-Path -LiteralPath $Candidate).Path
$out="$root\Production-verified"
$version=(Get-Content "$out/release.json" -Raw | ConvertFrom-Json).version
if ($version -cnotmatch '^[1-9][0-9]{0,2}\.[0-9]{1,3}\.[0-9]{1,5}$' -or [version]$version -lt [version]'1.0.195') {throw 'Version invalide'}
$tag="v$version"
$exe="CookieCore-Setup-$version-x64.exe"
$names=@($exe,"$exe.sha256",'release.json','release.sig')
if ((Get-FileHash "$out\$exe").Hash -ne $ApprovedSetupSHA256) {throw 'EXE non approuvé'}
$public="$PSScriptRoot\tools\distribution\production-public.der"
if ((Get-FileHash $public).Hash -ne (Get-Content "$PSScriptRoot\tools\distribution\production-public.sha256" -Raw).Trim()) {throw 'Clé non approuvée'}
if (!$env:JAVA_HOME) { $env:JAVA_HOME="$HOME\.jdks\temurin-25.0.5" }
& "$env:JAVA_HOME\bin\java.exe" -cp "$root\image\CookieCore-$version\app\*" "$PSScriptRoot\tools\distribution\VerifyRelease.java" $Previous $version "$out\$exe" $public $out
if ($LASTEXITCODE) {throw 'Signature ou manifeste invalide'}
if (!$PSCmdlet.ShouldProcess("ethemkalayci/cookie-core $tag",$(if($Publish){'Publier la version publique'}else{'Charger un brouillon GitHub'}))) {return}
$ErrorActionPreference='Stop'
$priorPrompt=$env:GIT_TERMINAL_PROMPT
$priorInteractive=$env:GCM_INTERACTIVE
try {
    $env:GIT_TERMINAL_PROMPT='0'
    $env:GCM_INTERACTIVE='never'
    $cred="protocol=https`nhost=github.com`nusername=ethemkalayci`n`n" | git credential fill | ConvertFrom-StringData
} finally {
    $env:GIT_TERMINAL_PROMPT=$priorPrompt
    $env:GCM_INTERACTIVE=$priorInteractive
}
if (!$cred.password) {throw 'No GitHub session'}
$auth=ConvertTo-SecureString -String $cred.password -AsPlainText -Force
Remove-Variable cred
$repo='https://api.github.com/repos/ethemkalayci/cookie-core'
function Invoke-CoreGitHub([string]$Uri,[string]$Method='Get',$Payload=$null,[string]$File=''){
 if ($Uri -cnotmatch '^https://(api|uploads)\.github\.com/(repos/ethemkalayci/cookie-core(/|$)|user$)'){throw 'Invalid API host'}
 $opt=@{Uri=$Uri;Authentication='Bearer';Token=$auth;Method=$Method;MaximumRedirection=0}
 if($File){$opt.InFile=$File;$opt.ContentType='application/octet-stream'}
 elseif($null -ne $Payload){$opt.Body=($Payload|ConvertTo-Json -Compress);$opt.ContentType='application/json; charset=utf-8'}
 Invoke-RestMethod @opt
}
if ((Invoke-CoreGitHub https://api.github.com/user).login -ne 'ethemkalayci' -or !(Invoke-CoreGitHub $repo).permissions.push) {throw 'Wrong GitHub user or permissions'}

$current=Invoke-CoreGitHub "$repo/releases/latest"
if ([version]$current.tag_name.TrimStart('v') -ge [version]$version) {throw 'Une version identique ou supérieure existe'}
$existing=@((Invoke-CoreGitHub "$repo/releases?per_page=100") | Where-Object tag_name -eq $tag)
if ($existing.Count -gt 1 -or ($existing.Count -and !$existing[0].draft)) {throw 'Version existante'}
$head=(Invoke-CoreGitHub "$repo/commits/main").sha
$body="$Notes

Installez **$exe** sur Windows x64. Fermez Cookie Core avant la première installation. Les versions 1.0.194 et antérieures nécessitent une installation manuelle. Dès la 1.0.195, les mises à jour sont proposées au démarrage et installées automatiquement après dix secondes, sauf annulation. Sauvegardez vos mondes avant la mise à jour.

Les métadonnées de mise à jour sont signées avec Ed25519. Le programme Windows ne possède pas de signature Authenticode. Si Windows le bloque, arrêtez et signalez le message sans désactiver les protections.

SHA-256 du programme d’installation : $ApprovedSetupSHA256

Les archives de sources générées par GitHub reflètent le dépôt public et ne contiennent pas les dernières modifications de cette compilation locale. Utilisez le fichier EXE."
if (!$existing.Count) {
    if ((Invoke-CoreGitHub "$repo/git/matching-refs/tags/$tag") | Where-Object ref -eq "refs/tags/$tag") {throw 'Tag existant'}
    $release=Invoke-CoreGitHub "$repo/releases" Post @{tag_name=$tag;name="Cookie Core $version pour Windows x64";target_commitish=$head;draft=$true;prerelease=$false;body=$body}
} else {
    $release=$existing[0]
    if ($release.body.Replace("`r","") -ne $body.Replace("`r","") -or $release.target_commitish -ne $head -or $release.prerelease) {throw 'Brouillon différent'}
}
$url="$repo/releases/$($release.id)"
foreach ($name in $names) {
    if ($release.assets.name -contains $name) { continue }
    $asset=Invoke-CoreGitHub "https://uploads.github.com/repos/ethemkalayci/cookie-core/releases/$($release.id)/assets?name=$name" Post $null "$out\$name"
    if ($asset.state -ne 'uploaded') {throw 'Échec envoi'}
}
$release=Invoke-CoreGitHub $url
if (!$release.draft -or $release.assets.Count -ne 4) {throw 'Brouillon inattendu'}
foreach ($name in $names) {
    $asset=@($release.assets | Where-Object name -ceq $name)
    if ($asset.Count -ne 1 -or $asset[0].digest -ne "sha256:$((Get-FileHash "$out\$name").Hash)") {throw "Empreinte GitHub différente pour $name"}
}
if ($Publish) {
    $release=Invoke-CoreGitHub $url Patch @{draft=$false;make_latest='true'}
    if ($release.draft) {throw 'Publication non confirmée'}
}
$release | Select-Object tag_name,draft,html_url

