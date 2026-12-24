param([string]$PreviousApp,[switch]$TestOnly,[Parameter(Mandatory)][string]$Version, [Parameter(Mandatory)][string]$Setup,
      [Parameter(Mandatory)][string]$Metadata, [Parameter(Mandatory)][string]$Output,
      [ValidateSet('normal','corrupt-exe','truncated-exe','http-error','disconnect')][string]$Fault='normal')
$ErrorActionPreference='Stop'
function Invoke-LabJava([string]$Tool, [string[]]$Arguments) {
    & "$env:JAVA_HOME\bin\$Tool.exe" @Arguments
    if ($LASTEXITCODE) { throw "$Tool exit $LASTEXITCODE" }
}
if (!(Test-Path -LiteralPath "$Metadata\release.sig") -or !(Test-Path -LiteralPath $Setup)) { throw 'Missing lab release' }
$tls=New-Item -ItemType Directory -Path "$env:TEMP\CookieCore-TLS-$([guid]::NewGuid())"
$out=New-Item -ItemType Directory -Path $Output
$env:COOKIECORE_LAB_TLS_PASSWORD=[guid]::NewGuid().ToString('N')
try {
    Set-Content "$tls\EPHEMERAL-LAB-TLS.txt" 'COOKIECORE EPHEMERAL LAB TLS' -Encoding ASCII
    $common=@('-storetype','PKCS12','-storepass:env','COOKIECORE_LAB_TLS_PASSWORD','-alias','lab')
    Invoke-LabJava keytool (@('-genkeypair','-keyalg','EC','-dname','CN=CookieCore Lab','-validity','2','-ext','SAN=dns:github.com','-keystore',"$tls\server.p12")+$common)
    Invoke-LabJava keytool (@('-exportcert','-file',"$tls\public.cer",'-keystore',"$tls\server.p12")+$common)
    Invoke-LabJava keytool (@('-importcert','-noprompt','-J-Dkeystore.pkcs12.certProtectionAlgorithm=NONE','-J-Dkeystore.pkcs12.macAlgorithm=NONE','-file',"$tls\public.cer",'-keystore',"$tls\client-trust.p12")+$common)
    Invoke-LabJava javac @('-d',"$out","$PSScriptRoot\LabHttpsServer.java","$PSScriptRoot\LabHttpsServerSelfTest.java")
    Invoke-LabJava java @('-cp',"$out",'LabHttpsServerSelfTest',"$tls","$out\checks")
    Copy-Item "$tls\client-trust.p12" "$out\trust.p12"
    Set-Content "$out\hosts.txt" '10.0.2.2 github.com' -Encoding ascii
    Set-Content "$out\loopback.txt" '127.0.0.1 github.com' -Encoding ascii
    if ($PreviousApp) {
        $cp="$out;$PreviousApp\*"
        Invoke-LabJava javac @('-cp',$cp,'-d',"$out","$PSScriptRoot\LabTransfer.java")
        Invoke-LabJava java @("-Djdk.net.hosts.file=$out\loopback.txt","-Djavax.net.ssl.trustStore=$out\trust.p12",'-cp',$cp,'LabTransfer',"$tls","$out",$Metadata,$Setup,$Version)
    }
    if ($TestOnly) { return }
    Invoke-LabJava java @('-cp',"$out",'LabHttpsServer','127.0.0.1','443',"$tls\server.p12",$Metadata,$Version,$Setup,"$out\requests.log",$Fault)
} finally {
    Remove-Item Env:COOKIECORE_LAB_TLS_PASSWORD
    if (Test-Path -LiteralPath "$tls\server.p12") { Remove-Item -LiteralPath "$tls\server.p12" }
}


