# Run on host. No automatic snapshot restore, password handling or guest login.
[CmdletBinding()]
param([string]$VBox="$env:ProgramFiles\Oracle\VirtualBox\VBoxManage.exe")
$ErrorActionPreference='Stop'
$id='a2ca459c-9c9c-4477-bc2b-a9b3dc5ef5eb'
$snapshot='d4d4cca9-9857-4019-8a45-d04d6b2f6515'
function Invoke-VBoxCommand {
    & $VBox @args
    if ($LASTEXITCODE) { throw "VBoxManage error $LASTEXITCODE" }
}
$vm=Invoke-VBoxCommand showvminfo $id --machinereadable
$snaps=Invoke-VBoxCommand snapshot $id list --machinereadable
if ($vm -cnotcontains 'name="Windows 11"' -or $vm -cnotcontains "UUID=""$id""" -or
    $snaps -cnotcontains "CurrentSnapshotUUID=""$snapshot""" -or
    $snaps -cnotcontains 'CurrentSnapshotName="CookieCore-Clean"') { throw 'Unexpected VM / snapshot' }
$path=[IO.Path]::GetFullPath("$PSScriptRoot\..\..\build\VM-Recette")
foreach ($d in 'in','out') {
    $dir=[IO.Directory]::CreateDirectory("$path\$d")
    if ($dir.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Unexpected link' }
    if (Get-ChildItem -LiteralPath $dir.FullName -Force) { throw "Need empty staging directory $dir" }
}
if ($vm -contains 'VMState="poweroff"') { Invoke-VBoxCommand startvm $id --type headless }
elseif ($vm -notcontains 'VMState="running"') { throw 'Unexpected VM state' }
Invoke-VBoxCommand sharedfolder add $id --name CoreIn --hostpath "$path\in" --readonly --transient
Invoke-VBoxCommand sharedfolder add $id --name CoreOut --hostpath "$path\out" --transient
Copy-Item "$PSScriptRoot\vm.cmd" "$path\in"
$end=(Get-Date).AddMinutes(5)
do {
    if ((Invoke-VBoxCommand guestproperty get $id /VirtualBox/GuestInfo/OS/LoggedInUsers) -match '^Value: [1-9]') {
        Invoke-VBoxCommand guestproperty get $id /VirtualBox/GuestAdd/Version
        return
    }
    Start-Sleep 5
} while ((Get-Date) -lt $end)
throw 'No interactive guest session. Open the VM and log into the test account.'

