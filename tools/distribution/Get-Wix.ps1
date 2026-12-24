# WiX 3.14.1 release, cross-checked against ScoopInstaller/Main@48b1d15ba8921fd1919aecda54f30f02097a2ce9
$ErrorActionPreference = 'Stop'
$base = [IO.Path]::GetFullPath("$PSScriptRoot\..\..\build\toolchain")
[IO.Directory]::CreateDirectory($base) | Out-Null
$archive = "$base\wix314-binaries.zip"
$dest = "$base\wix3141"
$expected = '6ac824e1642d6f7277d0ed7ea09411a508f6116ba6fae0aa5f2c7daa2ff43d31'
if (!(Test-Path -LiteralPath $archive)) {
    $download = "$base\$([guid]::NewGuid()).part"
    Invoke-WebRequest -UseBasicParsing -Uri 'https://github.com/wixtoolset/wix3/releases/download/wix3141rtm/wix314-binaries.zip' -OutFile $download
    if ((Get-FileHash -LiteralPath $download).Hash -ne $expected) { throw 'WiX download SHA256 mismatch' }
    [IO.File]::Move($download, $archive)
}
if ((Get-FileHash -LiteralPath $archive).Hash -ne $expected) { throw 'WiX archive SHA256 mismatch' }
Add-Type -AssemblyName System.IO.Compression.FileSystem
if (!(Test-Path -LiteralPath $dest)) {
    $stage = "$base\$([guid]::NewGuid())"
    [IO.Compression.ZipFile]::ExtractToDirectory($archive,$stage)
    [IO.Directory]::Move($stage,$dest)
}
# Reject additional or altered DLLs in a reused cache.
$zip = [IO.Compression.ZipFile]::OpenRead($archive)
try {
    $entries = @($zip.Entries | Where-Object Name)
    if (@(Get-ChildItem -LiteralPath $dest -Recurse -Force -File).Count -ne $entries.Count) { throw 'Unexpected WiX cache contents' }
    foreach ($entry in $entries) {
        $stream = $entry.Open()
        try {
            if ((Get-FileHash -InputStream $stream).Hash -ne (Get-FileHash -LiteralPath "$dest\$($entry.FullName)").Hash) {
                throw "WiX cache mismatch: $($entry.FullName)"
            }
        } finally { $stream.Dispose() }
    }
} finally { $zip.Dispose() }
Write-Host "Verified WiX 3.14.1: $dest"
