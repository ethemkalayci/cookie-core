# Windows PowerShell 5.1. Les chemins sont transmis par environnement, jamais évalués.
$ErrorActionPreference='Stop'
$stage=$env:CC_STAGE
$old=$env:CC_OLD
$new=$env:CC_NEW
$version=$env:CC_VERSION
$exe="CookieCore-$version.exe"
$pointer=$env:CC_POINTER
$setup=Join-Path $stage 'installer.exe'
$utf8=New-Object System.Text.UTF8Encoding($false)
function Get-CookieProducts {
    foreach($hive in 'HKCU:','HKLM:'){
        $key="$hive\Software\Microsoft\Windows\CurrentVersion\Uninstall"
        if(!(Test-Path -LiteralPath $key)){continue}
        Get-ItemProperty "$key\*" | Where-Object {
            $_.Publisher -eq 'Cookies Studio' -and $_.WindowsInstaller -eq 1 -and
            $_.PSChildName -match '^\{[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}\}$' -and
            $_.InstallLocation -and $_.DisplayVersion -match '^\d+\.\d+\.\d+$' -and
            $_.DisplayName -eq ('CookieCore-'+$_.DisplayVersion)
        }
    }
}
function Find-CookieProduct($folder) {
    $items=@(Get-CookieProducts | Where-Object {
        $_.DisplayVersion -eq $version -and $_.InstallLocation.TrimEnd('\') -eq $folder
    })
    if($items.Count -ne 1 -or !(Test-Path -LiteralPath (Join-Path $folder $exe) -PathType Leaf)){
        throw 'Installation Windows non reconnue.'
    }
    return $items[0]
}
function Test-CookieSetup {
    if((Get-FileHash -LiteralPath $setup -Algorithm SHA256).Hash -ne $env:CC_HASH){
        throw 'Installeur non conforme.'
    }
}
function Remove-CookieProduct($product) {
    $id=$product.PSChildName
    $p=Start-Process -FilePath "$env:SystemRoot\System32\msiexec.exe" -ArgumentList @('/x',$id,'/qb','/norestart') -PassThru -Wait -WindowStyle Hidden
    if($p.ExitCode -ne 0){throw "Désinstallation Windows interrompue (code $($p.ExitCode))."}
}
function Install-CookieProduct($folder) {
    Test-CookieSetup
    $p=Start-Process -FilePath $setup -ArgumentList @('/qb','/norestart',('INSTALLDIR="'+$folder+'"')) -PassThru -Wait -WindowStyle Hidden
    if($p.ExitCode -ne 0){throw "Installation Windows interrompue (code $($p.ExitCode))."}
    $null=Find-CookieProduct $folder
}
function Set-CookieLocation($path) {
    $tmp=$pointer+'.'+[guid]::NewGuid().ToString()
    [IO.File]::WriteAllText($tmp,$path,$utf8)
    if([IO.File]::Exists($pointer)){[IO.File]::Replace($tmp,$pointer,(Join-Path $stage ('location-'+[guid]::NewGuid().ToString())))}
    else{[IO.File]::Move($tmp,$pointer)}
}
function Show-CookieStatus($text) {
    [IO.File]::WriteAllText((Join-Path $stage 'state'),$text,$utf8)
    $label.Text=$text
    $form.Refresh()
}
function Start-CookieCopy {
    $info=New-Object Diagnostics.ProcessStartInfo
    $info.FileName=Join-Path $old 'runtime\bin\java.exe'
    $info.Arguments='-cp "'+(Join-Path $old 'app\*')+'" be.cookies.studio.core.distribution.ApplicationMove'
    $info.UseShellExecute=$false
    $info.CreateNoWindow=$true
    $info.RedirectStandardError=$true
    $p=[Diagnostics.Process]::Start($info)
    $read=$p.StandardError.ReadToEndAsync()
    while(!$p.WaitForExit(300)){
        $progress=Join-Path $stage 'progress'
        if([IO.File]::Exists($progress)){
            try{$label.Text="Copie et vérification`r`n"+[IO.File]::ReadAllText($progress)+' octets'}catch{}
        }
        [Windows.Forms.Application]::DoEvents()
    }
    if($p.ExitCode -ne 0){
        $reason=$read.Result.Split([char]10)[0]
        throw "Copie interrompue avant la désinstallation. $reason"
    }
}
$original=Find-CookieProduct $old
if($new -eq $old -or (Test-Path -LiteralPath $new) -or (Test-Path -LiteralPath $env:CC_DATA)){
    throw 'La destination est occupée.'
}
$drive=New-Object System.IO.DriveInfo([IO.Path]::GetPathRoot($new))
if($drive.DriveType -ne 'Fixed' -or $drive.DriveFormat -ne 'NTFS'){throw 'Sélectionne un disque local NTFS.'}
if($env:CC_CHECK -eq '1'){exit 0}
Test-CookieSetup
Add-Type -AssemblyName System.Windows.Forms
$form=New-Object Windows.Forms.Form
$form.Text='Cookie Core · Déplacement'
$form.StartPosition='CenterScreen'
$form.Width=490
$form.Height=150
$form.ControlBox=$false
$label=New-Object Windows.Forms.Label
$label.Dock='Fill'
$label.TextAlign='MiddleCenter'
$form.Controls.Add($label)
$gate=[IO.File]::Open((Join-Path (Split-Path $stage) 'update.lock'),'OpenOrCreate','ReadWrite','None')
$migration=[IO.File]::Open((Join-Path (Split-Path $pointer) 'migration.lock'),'OpenOrCreate','ReadWrite','None')
$previous=if([IO.File]::Exists($pointer)){[IO.File]::ReadAllText($pointer,$utf8)}else{$null}
$removed=$installed=$switched=$committed=$false
$next=$null
try {
    $form.Show()
    Show-CookieStatus 'Fermeture de Cookie Core…'
    [IO.File]::WriteAllText((Join-Path $stage 'ready'),'1')
    $parent=Get-Process -Id ([int]$env:CC_PID) -ErrorAction SilentlyContinue
    if($parent -and !$parent.WaitForExit(90000)){throw 'Le launcher est encore ouvert.'}
    Start-Sleep -Milliseconds 500
    Show-CookieStatus 'Préparation et vérification des données…'
    Start-CookieCopy
    if(![IO.File]::Exists((Join-Path $env:CC_DATA '.cookiecore-data'))){throw 'Copie non confirmée.'}
    Test-CookieSetup
    if(Test-Path -LiteralPath $new){throw 'Destination occupée.'}
    Show-CookieStatus "Transfert de l’installation Windows…"
    Remove-CookieProduct $original
    $removed=$true
    if(Test-Path -LiteralPath (Join-Path $old $exe)){throw "L’ancien exécutable est encore présent."}
    Install-CookieProduct $new
    $installed=$true
    Set-CookieLocation $env:CC_DATA
    $switched=$true
    Show-CookieStatus 'Vérification du nouveau launcher…'
    $env:COOKIECORE_MOVE_HEALTH=Split-Path $stage -Leaf
    $next=Start-Process -FilePath (Join-Path $new $exe) -WorkingDirectory $new -PassThru
    $started=Join-Path $stage 'started'
    $limit=[DateTime]::UtcNow.AddSeconds(120)
    while(!$next.HasExited -and ![IO.File]::Exists($started) -and [DateTime]::UtcNow -lt $limit){
        [Windows.Forms.Application]::DoEvents()
        Start-Sleep -Milliseconds 300
    }
    if($next.HasExited -or ![IO.File]::Exists($started) -or [IO.File]::ReadAllText($started) -ne $version){
        throw 'Démarrage non confirmé.'
    }
    $committed=$true
    Show-CookieStatus 'Nettoyage des anciennes versions de Cookie Core…'
    $desktop=Join-Path ([Environment]::GetFolderPath('DesktopDirectory')) 'Cookie Core.lnk'
    if([IO.File]::Exists($desktop) -and (New-Object -ComObject WScript.Shell).CreateShortcut($desktop).TargetPath -eq (Join-Path $new $exe)){
        $shortcut=[IO.File]::ReadAllBytes($desktop)
    }
    try {
        foreach($other in @(Get-CookieProducts)){
            $folder=$other.InstallLocation.TrimEnd('\')
            if([version]$other.DisplayVersion -lt [version]$version -and
                $folder -eq (Join-Path (Split-Path $old) $other.DisplayName) -and
                (Test-Path -LiteralPath (Join-Path $folder ($other.DisplayName+'.exe')) -PathType Leaf)){
                Remove-CookieProduct $other
            }
        }
    } finally {
        if($shortcut -and ![IO.File]::Exists($desktop)){[IO.File]::WriteAllBytes($desktop,$shortcut)}
    }
    Show-CookieStatus 'Migration terminée.'
    [IO.File]::Delete($setup)
} catch {
    $reason=$_.Exception.Message
    if($committed){$reason="Nouvelle installation active. Nettoyage incomplet. $reason"}
    elseif($next -and !$next.HasExited){$reason="Le nouveau processus est encore actif. Données conservées. $reason"}
    else {
        try {
            if($switched){
                if($previous){Set-CookieLocation $previous}else{[IO.File]::Delete($pointer)}
            }
            if($installed){Remove-CookieProduct (Find-CookieProduct $new)}
            if($removed){Install-CookieProduct $old}
            $migration.Dispose()
            $env:COOKIECORE_MOVE_HEALTH=$null
            if([IO.File]::Exists((Join-Path $old $exe))){
                Start-Process -FilePath (Join-Path $old $exe) -WorkingDirectory $old
            }
        } catch { $reason+=" Réinstallation manuelle nécessaire. Installeur conservé dans $stage" }
    }
    Show-CookieStatus $reason
    [void][Windows.Forms.MessageBox]::Show($reason,'Cookie Core')
    exit 1
} finally {
    $migration.Dispose()
    $gate.Dispose()
    $form.Dispose()
}
