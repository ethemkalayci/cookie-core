param([Parameter(Mandatory)][string]$Directory,[string]$PreviousDirectory)
. "$PSScriptRoot\..\store\StorePackaging.ps1"
function Read-Installer([string]$Path) {
    $out = (Resolve-Path -LiteralPath $Path).Path
    $report = Get-Content -LiteralPath "$out\build-report.json" -Raw | ConvertFrom-Json
    $version = $report.Version
    $name = "CookieCore-$version"
    $file = "CookieCore-Setup-$version-x64.exe"
    $setup = Get-Item -LiteralPath "$out\$file"
    $hash = (Get-FileHash -LiteralPath $setup.FullName).Hash
    if ($hash -ne $report.SHA256 -or (Get-Content -LiteralPath "$out\$file.sha256") -ne "$hash  $file") {
        throw 'Installer SHA256 mismatch'
    }
    $info = $setup.VersionInfo
    if ($info.CompanyName -cne 'Cookies Studio' -or $info.FileVersion -ne $version -or $info.ProductName -ne "$name Installer") {
        throw 'Unexpected installer metadata'
    }
    $image = "$out\image\$name"
    Test-AppImage $image $version
    foreach ($notice in Get-ChildItem "$PSScriptRoot\notices" -File) {
        if ((Get-FileHash "$image\app\notices\$($notice.Name)").Hash -ne (Get-FileHash $notice.FullName).Hash) {
            throw "Notice mismatch: $($notice.Name)"
        }
    }
    foreach ($module in 'graphics','media') {
        $jar = [IO.Compression.ZipFile]::OpenRead("$image\app\javafx-$module-25-win.jar")
        try {
            $dlls = if ($module -eq 'graphics') { 'glass','prism_sw','prism_d3d','javafx_font','javafx_iio' }
                    else { 'jfxmedia','fxplugins','glib-lite','gstreamer-lite' }
            foreach ($dll in $dlls) { if (!$jar.GetEntry("$dll.dll")) { throw "Missing $dll.dll" } }
        } finally { $jar.Dispose() }
    }
    $msi = @(Get-ChildItem -LiteralPath "$out\wix" -Recurse -Filter "$name-$version.msi")
    if ($msi.Count -ne 1) { throw 'Expected one final MSI' }
    $installer = New-Object -ComObject WindowsInstaller.Installer
    $db = $installer.OpenDatabase($msi[0].FullName,0)
    $q = $db.OpenView('SELECT Property,Value FROM Property')
    [void]$q.Execute()
    $props = @{}
    while ($row = $q.Fetch()) { $props[$row.StringData(1)] = $row.StringData(2) }
    if ($props['ALLUSERS'] -or $props['Manufacturer'] -ne 'Cookies Studio' -or $props['ProductName'] -ne $name -or
        $props['ProductVersion'] -ne $version -or $props['UpgradeCode'] -ne "{$($report.UpgradeCode)}") {
        throw 'MSI identity/per-user scope mismatch'
    }
    $q = $db.OpenView('SELECT Directory_Parent,DefaultDir FROM Directory WHERE Directory=''INSTALLDIR''')
    [void]$q.Execute()
    $dir = $q.Fetch()
    if ($dir.StringData(1) -ne 'LocalAppDataFolder' -or ($dir.StringData(2) -split '\|')[-1] -ne $name) {
        throw 'Unexpected MSI target'
    }
    $q = $db.OpenView('SELECT Directory FROM Directory WHERE Directory_Parent=''ProgramMenuFolder''')
    [void]$q.Execute()
    $menu = $q.Fetch().StringData(1)
    $q = $db.OpenView('SELECT File,FileName FROM File')
    [void]$q.Execute()
    $target = $null
    while ($row = $q.Fetch()) {
        if (($row.StringData(2) -split '\|')[-1] -eq "$name.exe") { $target = '[#' + $row.StringData(1) + ']' }
    }
    if (!$target) { throw 'Launcher missing from MSI' }
    $expected = @{ $menu = $name }
    if ([version]$version -ge [version]'1.0.197' -or $report.PSObject.Properties['DesktopShortcut']) {
        if ($props['JP_INSTALL_DESKTOP_SHORTCUT'] -ne '1') { throw 'Desktop shortcut disabled' }
        $expected['DesktopFolder'] = 'Cookie Core'
    }
    $q = $db.OpenView('SELECT Directory_,Name,Target,WkDir FROM Shortcut')
    [void]$q.Execute()
    while ($row = $q.Fetch()) {
        $folder = $row.StringData(1)
        if (!$expected.ContainsKey($folder) -or ($row.StringData(2) -split '\|')[-1] -cne $expected[$folder] -or
            $row.StringData(3) -ne $target -or $row.StringData(4) -ne 'INSTALLDIR') { throw 'Unexpected shortcut or launcher target' }
        $expected.Remove($folder)
    }
    if ($expected.Count) { throw 'Missing MSI shortcut' }
    $q = $db.OpenView('SELECT ComponentId FROM Component')
    [void]$q.Execute()
    $ids = [Collections.Generic.HashSet[guid]]::new()
    while ($row = $q.Fetch()) {
        $guid = $row.StringData(1)
        if ($guid -notmatch '-8...-' -or !$ids.Add($guid)) { throw "Unscoped or duplicate MSI component $guid" }
    }
    if (!$ids.Count) { throw 'Empty MSI' }
    Write-Host "PASS $name, $($ids.Count) MSI components, per-user, Start menu, metadata, hash, JavaFX native libraries"
    return @{Product=$props['ProductCode']; Upgrade=$props['UpgradeCode']; Components=$ids}
}
$current = Read-Installer $Directory
if ($PreviousDirectory) {
    $prior = Read-Installer $PreviousDirectory
    if ($prior.Product -eq $current.Product -or $prior.Upgrade -eq $current.Upgrade -or $current.Components.Overlaps($prior.Components)) {
        throw 'MSI identities overlap between versions'
    }
    Write-Host 'PASS distinct MSI identities'
}
