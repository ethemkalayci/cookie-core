# Recette Windows du 22 décembre 2026

**29 PASS, 0 FAIL, 10 PARTIAL, 1 BLOCKED, 0 NOT RUN.** La matrice décrit les 40 scénarios de la campagne complète. Les statuts ne s’additionnent pas avec les tests Java. La portée de chaque essai figure dans sa dernière colonne.

Les noms de captures sont relatifs à build/VM-Recette, les rapports invités à build/VM-Recette/out. La première paire rc a servi aux essais de panne réseau, de réinstallation et de double lancement. La paire finale isolée sous build/RECETTE-UNIQUEMENT a été recompilée après correction du nettoyage sur échec. La mise à jour, les refus de métadonnées, la récupération, le redémarrage et la conservation des données ont été testés sur cette dernière. Les scénarios partiels ne constituent pas une certification.

| ID | Scénario | Statut | Preuve et portée |
|---|---|---|---|
| T01 | Compilation | PASS | build/final192.log et final193.log, JDK 25.0.5 |
| T02 | Java | PASS | build/last-check/test-results/test, 168 tests dont les deux intégrations, zéro ignoré |
| T03 | Packaging | PASS | build/final-msi.log, 233 composants par MSI sans GUID commun, métadonnées et DLL JavaFX |
| T04 | EXE | PASS | Deux versions vérifiées dans build/RECETTE-UNIQUEMENT |
| T05 | Windows propre | PARTIAL | VM avec données antérieures isolées. Pas une installation Windows vierge certifiée |
| T06 | Sans Java | PASS | inspect.txt, Java absent des emplacements recherchés, exécution native via runtime inclus |
| T07 | Premier lancement | PASS | first-launch.png et valid-current3.png |
| T08 | Raccourcis | PARTIAL | check.txt, un lien par version. Deux entrées coexistent tant que les deux versions sont installées |
| T09 | Ressources | PASS | build/repeat192.log et repeat193.log, six vues, CSS, FXML, thèmes testés par JUnit |
| T10 | Vidéo | PARTIAL | Lecture observée dans la VM et sur les deux EXE en mode image. Un essai à froid a signalé ERROR_MEDIA_INVALID, repli fonctionnel, nouvelle exécution réussie. Cause intermittente non isolée |
| T11 | Repli vidéo | PASS | Smoke sans CoreIntro.mp4 sur les deux images, six écrans puis sortie |
| T12 | Préparation Prism | PASS | PrismRuntimeTest.installsOfficialRuntime, téléchargement 11.1.1 contrôlé, réutilisation et --version sur hôte isolé |
| T13 | Espaces | PARTIAL | setup.txt, setup exécuté depuis Essai été. Destination par utilisateur fixe. Image exécutée depuis Tests été 193 |
| T14 | Accents | PARTIAL | Même essai et copie QA été, pas de compte Windows avec accent dans LOCALAPPDATA |
| T15 | Démarrage hors ligne | PARTIAL | offline.png, DNS du processus limité au localhost, interface accessible. Carte réseau non coupée |
| T16 | Retour réseau | PARTIAL | online-again.png, actualités revenues au démarrage suivant. Retour à chaud non établi |
| T17 | Détection | PASS | offer.png et valid-current3.png, lecture de release.json et release.sig |
| T18 | Mise à jour | PASS | build/tls-clean/requests.log et final-committed.png, mise à jour depuis la fenêtre de N, sans lancer N+1 manuellement |
| T19 | Relance | PASS | check.txt, COMMITTED et healthy 1.0.193, redirect.png depuis l’ancien raccourci |
| T20 | Paramètres | PASS | settings.json fictif identique octet par octet après activation |
| T21 | Instances et sauvegardes | PASS | check.txt, comptes fictifs, instance Essai, monde, mods, shaders, captures, touches et ressources, 12 témoins au total |
| T22 | Interruption | PASS | build/tls-vm/requests.log, interruption après 1 Mio, interrupted-result.png, zéro partiel |
| T23 | Annulation | PASS | slow.png et cancelled.png, Échap pendant le transfert, N conservé |
| T24 | Corruption | PASS | corrupt.png, altération du premier octet, aucune installation. Rejet du hash par LabTransfer |
| T25 | Manifeste invalide | PASS | invalid-json-rejected.png, GET à 14 h 55 min 26 UTC, aucune offre. Rejet confirmé par build/final-faults.log |
| T26 | Signature invalide | PASS | bad-signature-rejected.png, GET à 14 h 56 min 09 UTC sans EXE. VerifyLabFixtures rejette signature et clé erronées |
| T27 | Reprise | PARTIAL | Dossier cible occupé, refus sans écrasement, retour sur N, final-recover3.png. Code MSI 1603 simulé en JUnit, pas de panne réelle à mi-installation |
| T28 | Deux demandes de mise à jour | PASS | concurrentRequestsCannotLaunchTwoInstallers, deux demandes concurrentes dans des dossiers distincts, verrou de fichier réel, un seul installateur simulé. Pas de double installation Windows |
| T29 | Deux lancements | PASS | double.png, deuxième ouverture refusée avec message |
| T30 | Même version | PASS | setup-same.txt, succès et une entrée pour N, reconfiguration dans msi.txt |
| T31 | Désinstallation | PASS | remove.txt et msi.txt, désinstallation MSI utilisateur des deux versions avec code 0 |
| T32 | Données conservées | PASS | check.txt après les deux suppressions, 12 SAME sans CHANGED |
| T33 | Réinstallation | PASS | setup-reinstall.txt et reinstalled.png |
| T34 | Résidus temporaires | PASS | Après correction, aucun .part ni installer.exe dans le dossier du nouvel essai. Métadonnées signées et journaux conservés |
| T35 | Processus | PASS | check.txt après fermeture et retrait, aucun CookieCore, javaw ou Prism restant détecté |
| T36 | Journaux | PARTIAL | Rapports MSI, HTTP et les deux helper.log contrôlés par motifs, données synthétiques. Aucune preuve exhaustive sur les flux authentifiés |
| T37 | Réputation de téléchargement | BLOCKED | Aucun lien public autorisé pour ces builds. Copie depuis CoreIn, provenance navigateur et SmartScreen non validés |
| T38 | Compte standard | PARTIAL | Installation sans élévation, jeton filtré mais appartenance au groupe Administrateurs |
| T39 | Après redémarrage | PASS | reboot.txt et postboot.txt, ouverture du lien de 192 après redémarrage et session déverrouillée. Fenêtre 193 dans postboot-confirmed.png, lancement sans serveur de recette |
| T40 | Reconstruction | PASS | Archive de HEAD complétée par les fichiers de distribution, build/final-clean.log, final192.log et final193.log. Cache Gradle neuf testé séparément dans wrappercheck.log. Pas de garantie binaire bit à bit |

## Éléments de contrôle

- La suite finale est sous build/last-check/test-results/test avec les deux tests d’intégration activés. Les deux builds de la paire finale avaient chacun 165 tests. Deux tests Prism et un test de concurrence ont été ajoutés ensuite sans changer le code applicatif. Les 24 contrôles Store sont distincts.
- build/tls-clean.log contient 10 contrôles TLS et 6 transferts avec le client livré. build/final-faults.log couvre huit manifestes. Le refus de la clé de recette dans le mode Production a été testé. Le serveur local n’a modifié ni DNS système ni certificats Windows.
- Les deux GET sans EXE à 14 h 55 et 14 h 56 UTC ont utilisé respectivement invalid-json et bad-signature. La ligne de journal fault=normal décrit le transport HTTPS. Les fichiers de métadonnées eux-mêmes ont été remplacés dans le dossier séparé build/clean-meta. Les empreintes sont dans build/invalid-json-proof.txt et build/bad-signature-proof.txt.
- La récupération face au répertoire occupé laissait un EXE avant correction. Le contrôle final de 15 h 54 montre RECOVERY, zéro EXE, zéro partiel et le témoin obstacle-after.txt. Le journal de 15 h 57 montre PROBING, puis final-health.txt atteste COMMITTED et 1.0.193. L’ancienne tentative reste visible dans son dossier UUID. Après redémarrage, check.txt retrouve la même activation et les 12 fichiers inchangés.
- Aucune connexion Microsoft, partie Vanilla ou moddée, installation sur PC tiers ou publication GitHub n’est déduite des essais de services. La vérification des journaux cherche des motifs de secrets. Elle ne constitue pas un audit exhaustif.

