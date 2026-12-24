param(
 [Parameter(Mandatory)][string]$Version,
 [Parameter(Mandatory)][string]$Jdk,
 [ValidateSet('Exe','AppImage')][string]$Mode='Exe',
 [Parameter(Mandatory)][string]$BuildDirectory,
 [string]$PublicKey
)
. "$PSScriptRoot\..\store\StorePackaging.ps1"
$root = [IO.Path]::GetFullPath("$PSScriptRoot\..\..")
$build = [IO.Path]::GetFullPath($BuildDirectory)
if (!("$build\").StartsWith("$root\build\",[StringComparison]::OrdinalIgnoreCase)) { throw 'Invalid build directory' }
if ($Version -cnotmatch '^[1-9][0-9]{0,2}\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,4})$' -or
    ([version]$Version).Major -gt 255 -or ([version]$Version).Minor -gt 255 -or ([version]$Version).Build -gt 65535) { throw 'Invalid MSI version' }
$jdkInfo = Get-Content -Raw -LiteralPath "$Jdk\release"
if ($jdkInfo -notmatch 'JAVA_VERSION="25[."]' -or $jdkInfo -notmatch 'OS_ARCH="(amd64|x86_64)"') { throw 'JDK 25 x64 required' }
$name = "CookieCore-$Version"
$out = "$build\windows-$Version"
if (Test-Path -LiteralPath $out) { throw "Output exists, use a fresh distributionBuildDirectory: $out" }
if ($Mode -eq 'Exe') {
    & "$PSScriptRoot\Get-Wix.ps1"
    $env:PATH = "$root\build\toolchain\wix3141;$env:SystemRoot\System32;$env:SystemRoot"
}
[IO.Directory]::CreateDirectory($out) | Out-Null
# Windows ICO with PNG layers, built from the project artwork.
Add-Type -AssemblyName System.Drawing
$logo = [Drawing.Image]::FromFile("$root\src\main\resources\images\logo\logo-core.png")
$writer = [IO.BinaryWriter]::new([IO.File]::Create("$out\logo.ico"))
try {
    $sizes = 16,32,48,64,128,256
    $writer.Write([uint16]0); $writer.Write([uint16]1); $writer.Write([uint16]$sizes.Length)
    $offset = 6 + 16 * $sizes.Length
    $layers = foreach ($size in $sizes) {
        $bitmap = [Drawing.Bitmap]::new($logo,$size,$size)
        $stream = [IO.MemoryStream]::new()
        try {
            $bitmap.Save($stream,[Drawing.Imaging.ImageFormat]::Png)
            $writer.Write([byte]($size % 256)); $writer.Write([byte]($size % 256)); $writer.Write([uint16]0)
            $writer.Write([uint16]1); $writer.Write([uint16]32)
            $writer.Write([int]$stream.Length); $writer.Write([int]$offset)
            $offset += $stream.Length
            ,$stream.ToArray()
        } finally { $bitmap.Dispose(); $stream.Dispose() }
    }
    foreach ($layer in $layers) { $writer.Write([byte[]]$layer) }
} finally { $logo.Dispose(); $writer.Dispose() }

& "$Jdk\bin\jlink.exe" --add-modules java.se,jdk.crypto.ec,jdk.unsupported,jdk.management,jdk.crypto.mscapi --strip-debug --no-header-files --no-man-pages --output "$out\runtime"
if ($LASTEXITCODE) { throw 'jlink failed' }
& "$Jdk\bin\jpackage.exe" --type app-image --name $name --app-version $Version --vendor 'Cookies Studio' --icon "$out\logo.ico" --input "$build\package-input" --main-jar cookie-core.jar --main-class be.cookies.studio.core.PackagedLauncher --runtime-image "$out\runtime" --java-options '--enable-native-access=ALL-UNNAMED' --dest "$out\image"
if ($LASTEXITCODE) { throw 'App image failed' }
$image = "$out\image\$name"
Test-AppImage $image $Version
foreach ($file in @("$name.exe",'runtime\bin\java.exe','runtime\bin\javaw.exe','runtime\bin\server\jvm.dll')) {
    if (!(Test-Path -LiteralPath "$image\$file")) { throw "Missing $file" }
}
$keyArgs = @()
if ($PublicKey) { $keyArgs += $PublicKey }
$anchor = & "$Jdk\bin\java.exe" "$PSScriptRoot\InspectTrustAnchor.java" "$image\app\cookie-core.jar" @keyArgs
if ($LASTEXITCODE -or (!$PublicKey -and $anchor -ne 'ABSENT')) { throw 'Unexpected packaged trust anchor' }
if ($Mode -eq 'AppImage') { return }
# Retain the previous runtime during activation and rollback. Stable per-version MSI family.
$id = 'f3965f43-9992-45cf-b2ac-{0:000}{1:000}{2:000000}' -f ([version]$Version).Major,([version]$Version).Minor,([version]$Version).Build
# jpackage derives component GUIDs from relative paths. Reusing these IDs in
# different installation roots breaks MSI reference counting and uninstall.
$common = @('--name',$name,'--app-image',$image,'--vendor','Cookies Studio','--app-version',$Version,
    '--icon',"$out\logo.ico",'--win-per-user-install','--win-dir-chooser','--win-shortcut','--win-menu','--win-menu-group','Cookies Studio',
    '--win-upgrade-uuid',$id,'--install-dir',$name)
& "$Jdk\bin\jpackage.exe" --type msi @common --dest "$out\template" --temp "$out\template-wix"
if ($LASTEXITCODE) { throw 'MSI template failed' }
$resources = [IO.Directory]::CreateDirectory("$out\resources")
[xml]$bundle = [IO.File]::ReadAllText("$out\template-wix\config\bundle.wxf")
# Keep a single visible desktop name across updates. Start menu entries remain
# versioned so a retained installation is still individually accessible.
$desktop = $bundle.SelectNodes("//*[local-name()='DirectoryRef' and @Id='DesktopFolder']/*[local-name()='Component']/*[local-name()='Shortcut']")
if ($desktop.Count -ne 1) { throw 'Expected one desktop shortcut in jpackage template' }
$desktop[0].SetAttribute('Name','Cookie Core')
$components = $bundle.SelectNodes("//*[local-name()='Component']")
if (!$components.Count) { throw 'Missing MSI components' }
foreach ($component in $components) {
    $old = $component.GetAttribute('Id')
    $bytes = [Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes("$id/$old"))
    $bytes[7] = ($bytes[7] -band 15) -bor 128 # UUIDv8, .NET Guid byte order
    $bytes[8] = ($bytes[8] -band 63) -bor 128
    $component.SetAttribute('Guid',[guid]::new([byte[]]$bytes[0..15]).ToString('B'))
}
$bundle.Save("$resources\bundle.wxf")
& "$Jdk\bin\jpackage.exe" --type exe @common --resource-dir $resources.FullName --dest "$out\setup" --temp "$out\wix"
if ($LASTEXITCODE) { throw 'Installer generation failed' }
$target = "CookieCore-Setup-$Version-x64.exe"
[IO.File]::Move("$out\setup\$name-$Version.exe","$out\$target")
$hash = (Get-FileHash -LiteralPath "$out\$target").Hash.ToLowerInvariant()
[IO.File]::WriteAllText("$out\$target.sha256","$hash  $target`n")
[ordered]@{Version=$Version; Architecture='x64'; UpgradeCode=$id; SHA256=$hash; TrustAnchorSHA256=$anchor; Signed=$false; DesktopShortcut=$true; ProductionApproved=$false} | ConvertTo-Json | Set-Content -Encoding utf8 "$out\build-report.json"
Write-Host "Candidate: $out\$target"
& "$PSScriptRoot\Test-Packaging.ps1" -Directory $out
