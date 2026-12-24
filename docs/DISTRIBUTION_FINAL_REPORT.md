# Cookie Core · Bilan Windows du 22 décembre 2026

> **23 décembre 2026** · Les versions 1.0.195 et 1.0.196 sont publiées. Pour le canal actif, la clé Windows et la recette réussie, voir [Mises à jour automatiques](MISES_A_JOUR_AMIS.md). Les mentions antérieures de clé absente ou de publication en attente sont historiques.

**GO pour le développement et les tests internes isolés. NO-GO pour les amis, le public et la mise à jour de production.** Le parcours d’installation, d’activation et de désinstallation fonctionne dans la VM testée. L’accès au jeu via Microsoft, la compatibilité des instances en jeu et l’identité de production ne sont pas validés.

## Versions de référence

Répertoire C:\Users\kalay\Desktop\core\build\RECETTE-UNIQUEMENT. Chacun des deux sous-dossiers contient un EXE sans signature Authenticode de 53 326 336 octets, sa somme, release.json, la signature Ed25519 de laboratoire release.sig et NOTES.md. Le DER public est lab-public.der. Son empreinte est b082ef4030cc8185bf7627063a1d80789a882feb575326864f0295282fa70684. Clé privée de recette supprimée après signature. Aucune clé de production générée.

| Installateur | SHA-256 |
|---|---|
| 1.0.192/CookieCore-Setup-1.0.192-x64.exe | ffb4dca790a697d1fb58c6c7a3ea2506b705bc5b4c90a6ae25aa134e6217c9c8 |
| 1.0.193/CookieCore-Setup-1.0.193-x64.exe | 21b84c1432b0ae73058f414eaebeea3ee9fd596030e87e83a314f4cc6a04f72d |

Le fichier inventaire.csv distingue les deux livrables des essais et copies techniques. Les numéros ont été réutilisés pour des reconstructions de laboratoire. Identifier les fichiers par empreinte. Les versions initiales lab192 et lab193 présentent un conflit de GUID. Les précédents rc192 et rc193 contiennent deux fonds locaux supplémentaires et précèdent la correction du nettoyage sur échec. Les fichiers sous build sont régénérables et ne sont pas suivis dans Git. Conserver les preuves séparément avant tout nettoyage.

## Résultats

- **168 tests Java réussis**, aucun échec ni test ignoré dans la dernière suite. Les contrôles MSI, 24 contrôles historiques Store, dix vérifications TLS, six transferts et huit fixtures sont détaillés dans [la matrice](DISTRIBUTION_VALIDATION.md). 29 PASS, 0 FAIL, 10 PARTIAL, 1 BLOCKED, 0 NOT RUN.
- Dans Windows 11 sans Java détecté, le launcher installé a proposé 1.0.193, validé le manifeste et téléchargé les 53 326 336 octets. L’auxiliaire a validé le fichier puis installé et relancé le candidat. Journal final COMMITTED et healthy 1.0.193. L’ouverture du lien 192 après redémarrage de Windows a déclenché 193 sans serveur local. Les deux inscriptions MSI sont intentionnelles. Chaque installation conserve son raccourci.
- Douze fichiers synthétiques comparés octet par octet. Aucune divergence après mise à jour, échec, réinstallation, redémarrage et retraits MSI. Les dossiers de mises à jour gardent normalement les états de diagnostic. Les produits ont été retirés dans les deux ordres au cours de la campagne.
- Les données préexistantes de la VM ont été rétablies par renommage après contrôle des témoins. Le dossier de tests est distinct. VM éteinte normalement et instantané conservé. Aucune installation sur le Windows hôte, aucun changement de Prism personnel, aucun transfert externe d’artefacts.
- Risques encore ouverts dans [les prochaines étapes](DISTRIBUTION_NEXT_STEPS.md). Le workflow a été analysé localement, sans exécution GitHub. Les essais de lecture vidéo ont montré une erreur intermittente avant répétition réussie. La lecture en VM avec accélération 3D désactivée a fonctionné. Une configuration minimale pour Minecraft n’est pas établie.

## Inventaire de la mission

- Modifiés dans la chaîne de compilation : build.gradle.kts, gradle/wrapper/gradle-wrapper.jar, gradle/wrapper/gradle-wrapper.properties, .github/workflows/windows-release.yml et tools/store/Test-AppImage.ps1. WiX 3.14.1 portable comme outil de build, PowerShell 7 sur le poste de compilation. Aucune nouvelle bibliothèque applicative.
- Créés dans tools/distribution : Get-Wix.ps1, Package.ps1, Test-Packaging.ps1, New-Candidate.ps1, Complete-Release.ps1, NewLabKey.java, LabTransfer.java, Start-LabServer.ps1, Start-VMRecipe.ps1 et vm.cmd. Modification de LabHttpsServer.java pour l’arrêt contrôlé et les défauts de transport.
- Updater modifié dans LauncherUpdate.java, Release.java, ReleaseClient.java et UpdateInstaller.java. Analyse stricte des métadonnées signées, vérification des longueurs HTTP, retrait ciblé des téléchargements inutilisables, protection du setup encore actif et messages réseau limités. Tests modifiés dans ReleaseClientTest.java, ReleaseTest.java, UpdateInstallerTest.java et PrismRuntimeTest.java.
- Nouveaux documents DISTRIBUTION_AUDIT, DISTRIBUTION_PROGRESS, DISTRIBUTION_VALIDATION, WINDOWS_PACKAGING, WINDOWS_VM_TESTS, WINDOWS_RELEASE_RUNBOOK, UPDATE_SECURITY, DISTRIBUTION_NEXT_STEPS et DISTRIBUTION_FINAL_REPORT sous docs, ainsi que telecharger.html sans lien actif. Le suivi historique CODEX_PROGRESS renvoie à ce bilan.
- Les dix fichiers du travail initial sont identiques aux copies sauvegardées. Voir [l’audit](DISTRIBUTION_AUDIT.md). Aucun commit, push, tag ni changement de branche.


## Suite de la campagne privée

Voir [la recette privée 1.0.194](VALIDATION_AMIS_1.0.194.md) pour le dernier état. 169 tests Java réussis. Le menu Minecraft reste bloqué par OpenGL dans la VM et le lanceur initialement refusé sur l’hôte a réussi les trois tests le 23 décembre avec Smart App Control actif. La réception par téléchargement sur un autre PC reste à vérifier. VM laissée démarrée à la fin de ce nouvel essai, réglages inchangés.
