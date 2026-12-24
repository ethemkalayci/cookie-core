# Cookie Core · Mises à jour automatiques Windows x64

## Pour les joueurs

Fermer la 1.0.194 et installer [Cookie Core 1.0.196](https://github.com/ethemkalayci/cookie-core/releases/download/v1.0.196/CookieCore-Setup-1.0.196-x64.exe). Ouvrir **CookieCore-1.0.196** dans Démarrer. Le raccourci de 1.0.194 reste manuel. Sauvegarder les mondes avant tout changement.

Au démarrage, une nouvelle version vérifiée déclenche un compte à rebours de dix secondes. Installer maintenant lance le téléchargement. Annuler reporte la mise à jour au prochain lancement. Pendant le téléchargement, il est encore possible d’annuler avant la transmission au programme d’installation. Laisser le launcher redémarrer. Si le réseau est indisponible ou si GitHub propage encore les fichiers, relancer quelques minutes plus tard.

Le setup est sans signature Authenticode. Respecter les éventuels blocages Windows. Ne jamais désactiver les protections. Les signatures Ed25519 servent à vérifier les mises à jour depuis une version déjà installée.

## Résultat du 23 décembre 2026

**GO pour le mécanisme de mise à jour testé dans la VM Windows 11.** Les deux versions sont publiques sur [GitHub Releases](https://github.com/ethemkalayci/cookie-core/releases). Les tags pointent sur le commit distant 9f0a43ad180d8e214612e60e731be4ae19b901b7. Aucun code local poussé. Les archives de sources automatiques ne reproduisent pas ces binaires.

| Version | SHA-256 du setup |
|---|---|
| 1.0.195 | f796cadcb0d6e5141279d07f8aa6b9c025ab3fbd811e850b57968686916a939e |
| 1.0.196 | 933767485ecb9d87e1d42a0361d5283a27c2758e5c08c75f641f51982cc7a8a0 |

Chaque version a réussi 169 tests Java, les contrôles du MSI et les essais du runtime avec et sans vidéo. Les deux tests natifs sur l’hôte ont été bloqués par la politique Windows. Les validations natives ont donc été réalisées dans la VM, avec le programme 195 installé et le test isolé de l’image 196. Aucun changement de politique.

Après publication, les liens publics de GitHub ont temporairement renvoyé la version précédente, puis deux versions différentes pour le manifeste et la signature. Le contrôle final avec les URL ordinaires a vérifié la signature et les 53 382 144 octets de la 196. Dans la VM, relance de 195, compte à rebours, installation depuis GitHub sans clic, retour à l’accueil de 196. État healthy pour 196 et COMMITTED. Un autre démarrage de l’exécutable 195 a ouvert 196. Les deux partages temporaires et l’image de test invitée sont retirés. Voir build/VM-Update195/out et build/live-196.txt. La validation du jeu reste distincte.

## Prochaine mise à jour

Depuis la racine du projet dans PowerShell 7.4 ou ultérieur avec le JDK 25 dans JAVA_HOME. Exemple pour la prochaine version.

~~~powershell
./Preparer-Update.ps1 -Version 1.0.197
~~~

Relire les ressources avant diffusion. Seules les ressources suivies par Git sont incluses. La commande compile les modifications locales et exécute les tests dans un dossier isolé. En cas d’échec, examiner le résultat et valider sur une machine de recette avant de signer. Tester le setup dans la VM. Utiliser le dossier windows-1.0.197 et la somme du fichier effectivement approuvé.

~~~powershell
$candidat = Read-Host 'Chemin du dossier windows-1.0.197 testé'
$somme = Read-Host 'SHA-256 du setup approuvé'
$params = @{ Candidate=$candidat; Previous='1.0.196'; ApprovedSetupSHA256=$somme }
./Signer-Update.ps1 @params
$notes = Read-Host 'Notes publiques de la version'
./Publier-Update.ps1 @params -Notes $notes -WhatIf
~~~

Après autorisation de diffusion, retirer -WhatIf pour charger un brouillon sur GitHub. Avec les mêmes paramètres et -Publish, le script vérifie les quatre fichiers et publie le brouillon. Une publication directe avec -Publish crée le brouillon au besoin. Elle utilise la session Git Credential Manager du propriétaire. Aucun push de code.

~~~powershell
./Publier-Update.ps1 @params -Notes $notes -Publish
& "$env:JAVA_HOME\bin\java.exe" -cp "$candidat\image\CookieCore-1.0.197\app\*" tools/distribution/CheckPublishedUpdate.java 1.0.196 1.0.197 tools/distribution/production-public.der
~~~

Attendre un résultat PASS avec les URL ordinaires puis contrôler la mise à jour dans la VM. Une réponse périmée peut durer plusieurs minutes. Un manifeste est valide 90 jours après signature. Pour ces deux versions, cette période se termine le 23 mars 2027. Une version déjà activée continue à fonctionner. Une publication plus récente avec la même clé peut être reçue même si le manifeste précédent a expiré.

## Clé de signature et futur panneau

La clé a été créée une seule fois avec accord du propriétaire. Le fichier privé est chiffré par Windows pour la session courante dans %LOCALAPPDATA%\CookiesStudio\CookieCore-Signing. Le dépôt ne contient que la clé publique et son empreinte. Ne pas transférer la clé privée dans le panneau, le dépôt, les fichiers de version ni GitHub Actions. Un processus agissant sous cette session peut signer. Avant réinstallation du PC ou suppression du profil, prévoir une sauvegarde chiffrée récupérable et tester sa restauration. Une copie isolée du fichier DPAPI ne suffit pas pour garantir la reprise sur un autre PC. Une perte de la clé impose une nouvelle installation manuelle.

Le futur panneau peut distinguer préparation, approbation de l’empreinte sur le PC signataire, publication et vérification. Les annonces et les modpacks doivent rester des contenus distincts du canal de mise à jour du programme.
