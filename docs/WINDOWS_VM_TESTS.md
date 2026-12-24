# Recette Windows 11 de Cookie Core

## État du 22 décembre 2026

La VM Windows 11 était éteinte. Son instantané courant était CookieCore-Clean et le disque différentiel faisait 2 Mio. Démarrage sans restauration pour protéger tout changement éventuel. VirtualBox 7.2.22, Guest Additions 7.2.22 au niveau 2, 11 252 Mio, 9 processeurs, NAT et 3D désactivée. Le journal local `build/VM-Recette/host-status.txt` confirme la configuration et l'absence de session après le démarrage. La connexion automatique de Windows a échoué avant toute commande dans l'invité. Aucun mot de passe n'a été testé. L'état du service invité ne prouve pas qu'un bureau interactif est disponible.

L’utilisateur a ensuite ouvert la session localement. Windows 11 build 26300.9457, compte administrateur avec jeton filtré. Aucune entrée Java dans les programmes inspectés, ni PATH ni JAVA_HOME. Windows PowerShell était en mode Restricted, conservé tel quel. Les essais ont utilisé les commandes Windows natives via le bureau et la variante vm.cmd. Ce profil contenait déjà un dossier CookieCore avec comptes et instances, sans CookieCore-updates. Le dossier entier a été isolé par renommage au sein de la VM avant toute installation. Aucune donnée existante ne doit servir de témoin. Les scripts réutilisables refusent un profil déjà utilisé, sans déplacement automatique.

## Variante CMD réellement exécutée

Dans un profil de recette vide et après montage, déposer vm.cmd dans CoreIn. Exécuter depuis le bureau invité, dans un terminal ouvert sur le partage, les commandes suivantes séparément. La variante correspond au couple 1.0.192 et 1.0.193. Les preuves sont locales, sous build/VM-Recette. Dans la VM utilisée, le premier essai contrôlait l’empreinte directement. La variante réutilisable lit le fichier .sha256 préparé par l’hôte.

1. `.\vm.cmd inspect` puis vérifier out/inspect.txt. En cas de données préexistantes, utiliser un autre profil de test.
2. `.\vm.cmd seed` crée douze témoins et installe N depuis « Essai été ». Vérifier out/setup.txt et out/check.txt.
3. `.\vm.cmd update` lance N avec le serveur de recette. Accepter la proposition une seule fois. Lancer `.\vm.cmd check` pendant et après l’installation. Comparer les captures offer.png, download.png, committed.png et les marqueurs INSTALLING, COMMITTED et 1.0.193 dans check.txt. Vérifier les produits MSI dans products.txt. Les deux raccourcis versionnés subsistent. Les douze comparaisons binaires doivent indiquer SAME.
4. Fermer puis lancer `.\vm.cmd launch` pour contrôler la redirection de N vers N+1. Après fermeture, `.\vm.cmd offline` simule une panne DNS limitée à la JVM. Fermer puis `.\vm.cmd double` teste deux demandes simultanées en réseau normal. Captures redirect.png, offline.png, double.png et online-again.png.
5. Fermer, exécuter `.\vm.cmd remove next` puis `.\vm.cmd remove n`. Vérifier les codes dans remove.txt et la conservation dans check.txt. Le GUID MSI est reconstitué à partir du code produit compact du registre utilisateur de chaque version. `.\vm.cmd install` réinstalle N. `.\vm.cmd logs` extrait uniquement les lignes Cookie Core des derniers événements MSI.

## Nouvelle campagne

* Contrôler le nom Windows 11 et l'UUID `a2ca459c-9c9c-4477-bc2b-a9b3dc5ef5eb`. Contrôler l'instantané CookieCore-Clean `d4d4cca9-9857-4019-8a45-d04d6b2f6515` par `VBoxManage snapshot <UUID-VM> list --machinereadable`. Une restauration élimine les modifications ultérieures. Ne restaurer qu'après arrêt normal et vérification qu'elles appartiennent toutes à la recette. Conserver l'instantané de référence.
* Archiver les rapports de la campagne précédente et utiliser deux répertoires vides `build/VM-Recette/in` et `out`. Depuis la racine, lancer `./tools/distribution/Start-VMRecipe.ps1`. Le script contrôle ces identifiants, démarre la VM si nécessaire, monte CoreIn en lecture seule et CoreOut en écriture puis attend une session pendant cinq minutes. Le partage historique VMShared reste inchangé. Ne pas exposer le dépôt.
* Placer dans CoreIn uniquement le script invité, CookieCore-Setup-1.0.192-x64.exe, son fichier .exe.sha256 avec l'empreinte en premier, hosts.txt et trust.p12 publics du serveur de recette. Ne jamais copier le magasin serveur ni une clé privée. La VM doit pouvoir joindre le serveur local via NAT sur 10.0.2.2:443. Le script Update limite la résolution et la confiance de recette au processus lancé et à ses descendants. Il ne modifie ni le système ni les certificats Windows.



## Clôture de la campagne

La paire finale de build/RECETTE-UNIQUEMENT a été testée après retrait complet des candidats initiaux et séparation des journaux de la première campagne. Une cible occupée a déclenché la récupération sans écrasement. Une fois le témoin d’obstacle isolé, le client a refusé les deux jeux de métadonnées invalides. La publication valide a produit une activation durable. Le redémarrage normal de l’invité a été demandé à 15 h 58. L’utilisateur a déverrouillé le bureau et le lien Démarrer de 192 a ouvert 193 à 16 h 01 sans serveur de recette.

Après retrait de 192 puis 193 avec codes de retour 0, aucune divergence entre les douze témoins et la référence. Le dossier CookieCore-AvantRecette a retrouvé son nom CookieCore. Le contrôle out/restore.txt confirme paramètres, comptes, instances et runtime. Le jeu de données synthétique, les journaux de test et le répertoire obstacle sont archivés dans %LOCALAPPDATA%\CCRecipe-Completed-20261222 dans la VM. Les deux partages temporaires ont été retirés. Arrêt ACPI normal, état poweroff vérifié à 16 h 02. Aucun retour à l’instantané, qui reste intact. Ne pas réutiliser ce profil comme profil vide.
