# Tests hors installation. Les appels MSI, le lancement de processus et le Bureau sont simulés.
$ErrorActionPreference='Stop'
$root=Join-Path $PSScriptRoot '..\..'
$text=[IO.File]::ReadAllText((Resolve-Path "$root\src\main\resources\migration.ps1"))
$tokens=$null
$errors=$null
$null=[Management.Automation.Language.Parser]::ParseInput($text,[ref]$tokens,[ref]$errors)
if($errors){throw $errors[0]}
$location=$text.Substring($text.IndexOf('function Set-CookieLocation'),$text.IndexOf('function Show-CookieStatus')-$text.IndexOf('function Set-CookieLocation'))
$transaction=$text.Substring($text.IndexOf('$gate='))
$transaction=$transaction.Replace('$form.Show()','').Replace('$form.Dispose()','')
$transaction=$transaction.Replace("[Environment]::GetFolderPath('DesktopDirectory')",'$stage')
$transaction=$transaction.Replace("[void][Windows.Forms.MessageBox]::Show("+'$reason'+",'Cookie Core')",'')
$transaction=$transaction.Replace('exit 1','return').Replace('Start-Sleep -Milliseconds 500','')
if($transaction -match 'msiexec|DesktopDirectory|MessageBox|Get-ItemProperty'){throw "External Windows call"}
function Test-Scenario($scenario) {
    $base=(New-Item -ItemType Directory -Path "$root\build\mock-$([guid]::NewGuid())").FullName
    $stage=(New-Item -ItemType Directory -Path "$base\stage").FullName
    $old=(New-Item -ItemType Directory -Path "$base\old").FullName
    $new="$base\new"
    $version="1.0.199"
    $exe='fixture.txt'
    $pointer="$base\pointer"
    $setup="$base\setup.txt"
    $original=$old
    $utf8=New-Object System.Text.UTF8Encoding($false)
    $env:CC_PID='2147483647'
    $env:CC_DATA="$base\data"
    [IO.File]::WriteAllText($pointer,"original")
    [IO.File]::WriteAllText("$old\$exe","test")
    $events=New-Object Collections.ArrayList
    function Show-CookieStatus($msg){[void]$events.Add($msg)}
    function Get-CookieProducts {return @()}
    function Test-CookieSetup {}
    function Start-CookieCopy {
        if($scenario -eq "copy"){throw "copy failed"}
        $null=[IO.Directory]::CreateDirectory($env:CC_DATA)
        [IO.File]::WriteAllText("$env:CC_DATA\.cookiecore-data",'ok')
    }
    function Find-CookieProduct($folder){$folder}
    function Remove-CookieProduct($product) {
        if($product -notin @($old,$new)){throw "external product"}
        [IO.File]::Delete("$product\$exe")
    }
    function Install-CookieProduct($folder) {
        if($scenario -eq "install" -and $folder -eq $new){throw "install failed"}
        $null=[IO.Directory]::CreateDirectory($folder)
        [IO.File]::WriteAllText("$folder\$exe","test")
    }
    function Start-Process($FilePath,$WorkingDirectory,[switch]$PassThru){
        if($PassThru){
            [IO.File]::WriteAllText("$stage\started",$version)
            return [pscustomobject]@{HasExited=($scenario -eq 'startup')}
        }
    }
    & ([scriptblock]::Create($location+$transaction))
    $ok=$scenario -eq "success"
    if(([IO.File]::ReadAllText($pointer) -eq $env:CC_DATA) -ne $ok -or [IO.File]::Exists("$old\$exe") -eq $ok -or [IO.File]::Exists("$new\$exe") -ne $ok){
        throw "Unexpected state $scenario - $events"
    }
    Write-Output "PASS $scenario"
}
foreach($scenario in 'success','copy','install','startup'){Test-Scenario $scenario}
