# Reconstruire Cookie Core pour Windows x64

Le poste de compilation nécessite Windows x64, PowerShell 7.4 ou ultérieur dans le PATH, le JDK Temurin 25 x64 dans JAVA_HOME et l’accès réseau aux dépendances du Wrapper. Le joueur reçoit un seul EXE. Le runtime de Cookie Core inclut Java 25 et les JAR Windows de JavaFX 25. Prism et les environnements propres à Minecraft restent séparés.

## Raccourcis à partir de la version 1.0.197

L’installation par utilisateur place **Cookie Core** sur le Bureau Windows. Son nom reste fixe pour éviter une icône par version. Le menu Démarrer conserve les entrées versionnées dans Cookies Studio. Le contrôle automatique du MSI vérifie la destination des deux raccourcis et l’activation par défaut du raccourci Bureau.

Lors de la recette Windows, vérifier le lancement depuis le Bureau après une installation neuve, puis après mise à jour et après retrait de l’ancienne version. Les deux installateurs peuvent gérer le même nom sur le Bureau. Si l’icône disparaît, le raccourci versionné du menu Démarrer reste disponible.

## Construire un candidat

Depuis la racine du dépôt, sous PowerShell 7, définir COOKIECORE_PUBLIC_DER sur le chemin absolu de la clé **publique** Ed25519 X.509 DER. Employer un répertoire neuf sous build à chaque essai.

~~~powershell
$v = '1.0.193'
$b = "build/candidate-$([guid]::NewGuid().ToString('N').Substring(0,8))"
if (!$env:COOKIECORE_PUBLIC_DER) { throw 'Clé publique manquante' }
./gradlew.bat test check packageWindowsExe "-PreleaseVersion=$v" "-PdistributionBuildDirectory=$b" "-PupdatePublicKeyFile=$env:COOKIECORE_PUBLIC_DER" '-PrequireUpdatePublicKey=true'
if ($LASTEXITCODE) { throw 'Échec Gradle' }
./tools/store/Test-AppImage.ps1 -Version $v -Jdk $env:JAVA_HOME -ImageDirectory "$b/windows-$v/image/CookieCore-$v" -ExecutableName "CookieCore-$v.exe"
~~~

Les livrables sont dans le sous-dossier windows-X.Y.Z. Ne distribuer aucun MSI intermédiaire ni le contenu de template, template-wix ou wix. Le script refuse un répertoire de sortie existant. Les versions autorisées vont de 1.0.0 à 255.255.65535 sans zéro initial. Le mode packageWindowsAppImage ne requiert pas WiX. La reproductibilité porte sur le processus et les contrôles, les horodatages et les empreintes des EXE pouvant varier.

## Provenance et contrôles

Get-Wix.ps1 télécharge les [binaires officiels WiX 3.14.1](https://github.com/wixtoolset/wix3/releases/tag/wix3141rtm) sous build/toolchain. Empreinte SHA-256 vérifiée sur l’archive et recoupée avec le [manifeste Scoop figé](https://github.com/ScoopInstaller/Main/blob/48b1d15ba8921fd1919aecda54f30f02097a2ce9/bucket/wixtoolset.json), `6ac824e1642d6f7277d0ed7ea09411a508f6116ba6fae0aa5f2c7daa2ff43d31`. Chaque réutilisation compare les fichiers extraits à l’archive. En cas d’écart, isoler le cache et reconstruire dans une copie propre. Aucun changement de politique Windows ou du PATH global. Réexaminer la maintenance de WiX avant diffusion.

Package.ps1 crée l’icône à partir du logo du projet et utilise jlink avec java.se, jdk.crypto.ec, jdk.crypto.mscapi, jdk.management et jdk.unsupported. Le runtime conserve javaw.exe pour l’assistant de mise à jour. Test-Packaging.ps1 vérifie le MSI final en lecture seule via WindowsInstaller, les métadonnées EXE, l’empreinte, les ressources et les DLL JavaFX. Le contrôle complémentaire suivant compare deux versions.

~~~powershell
./tools/distribution/Test-Packaging.ps1 build/rc193/windows-1.0.193 build/rc192/windows-1.0.192
~~~

Chaque version s’installe sous %LOCALAPPDATA%\CookieCore-X.Y.Z. L’assistant de mise à jour s’exécute encore avec le runtime N pendant la validation de N+1. La restauration exige donc de garder N. Le nom de l’éditeur et la règle de calcul des identifiants sont stables. Chaque version conserve son propre ProductCode, son UpgradeCode et son raccourci Démarrer dans Cookies Studio. Deux versions installées créent deux entrées distinctes. Ne jamais placer de données utilisateur dans le répertoire applicatif, supprimé par Windows Installer à la désinstallation.

La génération directe jpackage produisait 230 identifiants de composants MSI communs sur 233 entre lab192 et lab193 malgré les chemins distincts. La première passe crée le modèle WiX. La seconde fournit à jpackage un bundle.wxf dont chaque GUID est dérivé du numéro de version et de l’identifiant du composant. Le contrôle des tables MSI de rc192 et rc193 a confirmé 233 composants par version sans collision. Les essais négatifs ont rejeté l’ancien MSI et une paire formée deux fois du même MSI. Une image applicative a également été construite sous `build/Équipe QA`. Ces contrôles ne prouvent pas le bon déroulement de l’installation dans la VM.

## Essais intermédiaires exclus de la distribution

Tous les EXE ci-dessous sont non signés Authenticode, de 66 052 608 octets chacun. Les deux premiers essais sans clé ont servi à vérifier la chaîne. Les deux versions lab ont été remplacées par les versions rc en raison des collisions MSI.

| Fichier local | SHA-256 |
|---|---|
| C:\Users\kalay\Desktop\core\build\pkgtest2\windows-1.0.189\CookieCore-Setup-1.0.189-x64.exe | bb43d067af0c36371bf1332b36e06186c21a269fc01010bd2c1c479dabb409df |
| C:\Users\kalay\Desktop\core\build\pkgtest\windows-1.0.191\CookieCore-Setup-1.0.191-x64.exe | a02249a25ae551ef864ed5df87ceaeab4ed75cc826d6fa8b112dde6e6641549f |
| C:\Users\kalay\Desktop\core\build\lab192\windows-1.0.192\CookieCore-Setup-1.0.192-x64.exe | 9c4437ec252c63d85c98e439f634673aaa5d10e70487655340c1023eddb272e4 |
| C:\Users\kalay\Desktop\core\build\lab193\windows-1.0.193\CookieCore-Setup-1.0.193-x64.exe | f168888b736a1b2659861be17b5da2980c15aab22856da4e7ec75a9d76cdfb35 |
