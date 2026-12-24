package be.cookies.studio.core.distribution;

import java.nio.file.*;
import java.util.concurrent.TimeUnit;

/** Seul le nouveau processus peut retirer le MSI après libération de l'ancien runtime. */
final class PreviousInstallation {
    static boolean committed(Path root,String token,String version) throws Exception {
        if(!Activation.validId(token))return false;
        Path stage=root.resolve(token);
        return Files.readString(root.resolve("active")).equals(token)
                && Files.readString(stage.resolve("state")).equals("COMMITTED")
                && Files.readString(stage.resolve("healthy")).equals(version);
    }

    static void cleanup(Path root,String token,Path helper,Path current,String version) throws Exception {
        if(!helper.endsWith(Path.of("runtime","bin","javaw.exe")) || !committed(root,token,version))return;
        Path old=helper.getParent().getParent().getParent();
        if(Files.isSameFile(old,current.getParent()) || !Files.isSameFile(old.getParent(),current.getParent().getParent()))return;
        // Aucun chemin ni nom de produit ne provient du manifeste réseau.
        String script="""
            $ErrorActionPreference='Stop'
            $old=$env:CC_PREVIOUS
            $items=@(Get-ItemProperty 'HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\*','HKLM:\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\*' |
              Where-Object { $_.Publisher -eq 'Cookies Studio' -and $_.WindowsInstaller -eq 1 -and
                $_.PSChildName -match '^\\{[0-9A-Fa-f-]{36}\\}$' -and $_.InstallLocation -and
                $_.InstallLocation.TrimEnd('\\') -eq $old -and $_.DisplayName -eq ('CookieCore-'+$_.DisplayVersion) -and
                $_.DisplayVersion -match '^\\d+\\.\\d+\\.\\d+$' -and [version]$_.DisplayVersion -lt [version]$env:CC_VERSION })
            if($items.Count -ne 1){exit 2}
            $product=$items[0]
            if(!(Test-Path -LiteralPath (Join-Path $old ($product.DisplayName+'.exe')) -PathType Leaf)){exit 3}
            $link=Join-Path ([Environment]::GetFolderPath('DesktopDirectory')) 'Cookie Core.lnk'
            if((Test-Path -LiteralPath $link) -and (New-Object -ComObject WScript.Shell).CreateShortcut($link).TargetPath -eq $env:CC_CURRENT){
                $shortcut=[IO.File]::ReadAllBytes($link)
            }
            $result=Start-Process -FilePath "$env:SystemRoot\\System32\\msiexec.exe" -ArgumentList @('/x',$product.PSChildName,'/qn','/norestart') -WindowStyle Hidden -Wait -PassThru
            if($shortcut -and !(Test-Path -LiteralPath $link)){[IO.File]::WriteAllBytes($link,$shortcut)}
            exit $result.ExitCode
            """;
        var builder=new ProcessBuilder(Path.of(System.getenv("SystemRoot"),"System32","WindowsPowerShell","v1.0","powershell.exe").toString(),
                "-NoProfile","-NonInteractive","-WindowStyle","Hidden","-EncodedCommand",
                java.util.Base64.getEncoder().encodeToString(script.getBytes(java.nio.charset.StandardCharsets.UTF_16LE)));
        builder.environment().put("CC_PREVIOUS",old.toString());
        builder.environment().put("CC_CURRENT",current.toString());
        builder.environment().put("CC_VERSION",version);
        var process=builder.redirectErrorStream(true).redirectOutput(root.resolve(token).resolve("cleanup.log").toFile()).start();
        if(!process.waitFor(5,TimeUnit.MINUTES)||process.exitValue()!=0)
            System.err.println("Ancien MSI conservé : vérifier les applications installées.");
    }
}
