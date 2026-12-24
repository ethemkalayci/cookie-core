# Préparer une version Windows

> **23 décembre 2026** · Les versions 1.0.195 et 1.0.196 sont publiées. Pour le canal actif, la clé Windows et la recette réussie, voir [Mises à jour automatiques](MISES_A_JOUR_AMIS.md). Les mentions antérieures de clé absente ou de publication en attente sont historiques.

La chaîne ne publie rien. Utiliser une copie revue, sans ressources personnelles, sous Windows x64, Temurin 25 dans JAVA_HOME et PowerShell 7.4+. Le compte de compilation doit pouvoir joindre Gradle, Maven, JitPack et GitHub. Vérifier les droits de redistribution des dépendances, contenus du catalogue, images, polices et vidéos avant toute diffusion.

## Candidat

Choisir une version stable supérieure à la précédente. Réserver 1.0.189, 1.0.191, 1.0.192 et 1.0.193 aux essais. Depuis la racine, avec le chemin du DER public et le numéro souhaité définis dans les variables correspondantes, lancer

~~~powershell
./tools/distribution/New-Candidate.ps1 -Version $version -PublicKey $publicPath -OnlineTests
~~~

Cette commande exécute check, les intégrations Prism et images, les contrôles du MSI, la création de l’EXE, les essais du runtime avec et sans vidéo et le test du lanceur natif. Lire les résultats dans build/candidate-*/test-results/test et smoke. Rejeter une sortie incomplète même si un EXE a été produit. L’option OnlineTests est requise pour une décision de diffusion. Conserver le répertoire windows-X.Y.Z. Contrôler deux versions avec Test-Packaging.ps1 en donnant les deux répertoires, puis refaire la recette VM.

GitHub Actions utilise uniquement workflow_dispatch et contents en lecture. Définir la variable publique COOKIECORE_UPDATE_PUBLIC_KEY_BASE64 avec le DER X.509 encodé en Base64. Le workflow demande une version, exécute la commande et conserve les candidats avec rapports et JAR nécessaires à l’inspection. Aucune clé privée dans Actions. L’archive CI doit être extraite en conservant image/CookieCore-X.Y.Z/app à côté du rapport. Ne jamais distribuer cette archive technique.

## Laboratoire

Créer une seule paire pour N et N+1, dans un répertoire temporaire privé neuf hors dépôt. Les commandes suivantes utilisent la même variable $lab dans la session. N’exécuter que les outils relus. Pour les vérifications hors ligne, utiliser une machine indépendante pour établir l’empreinte publique.

~~~powershell
$lab="$env:TEMP\CookieCore-Lab-$([guid]::NewGuid())"
& "$env:JAVA_HOME\bin\java.exe" tools/distribution/NewLabKey.java $lab
if ($LASTEXITCODE) { throw 'Clé non créée' }
$publicPath="$lab\a-public.der"
$privatePath="$lab\ephemeral-test-private.der"
foreach ($v in '1.0.192','1.0.193') {
    ./tools/distribution/New-Candidate.ps1 -Version $v -PublicKey $publicPath -OnlineTests
}
~~~

Pour chaque version, utiliser le chemin windows-X.Y.Z annoncé pour $candidate. Indiquer 1.0.191 puis 1.0.192 pour $previous. La vérification de la première version avec 1.0.191 est un contrôle de politique, sans installation de 1.0.191.

~~~powershell
./tools/distribution/Complete-Release.ps1 -Candidate $candidate -Previous $previous -Channel Lab -PublicKey $publicPath -PrivateKey $privatePath
~~~

La sortie Lab-verified contient EXE, somme, release.json, release.sig et NOTES.md. La clé privée ne doit jamais être transférée. Pour reproduire la recette, $n et $next désignent les deux dossiers windows-X.Y.Z. Démarrer le serveur depuis un terminal réservé.

~~~powershell
./tools/distribution/Start-LabServer.ps1 -Version 1.0.193 -Setup "$next\CookieCore-Setup-1.0.193-x64.exe" -Metadata "$next\Lab-verified" -PreviousApp "$n\image\CookieCore-1.0.192\app" -Output build/tls-session
~~~

Un répertoire neuf et le port local 443 libre sont nécessaires. Le serveur écoute sur 127.0.0.1. Les dix contrôles TLS et six transferts réels du client précédent précèdent l’écoute permanente. Utiliser -TestOnly pour s’arrêter à ces vérifications. Le fichier hosts.txt et le magasin public trust.p12 sont réservés au processus de recette de la VM via NAT. Ne modifier ni les hôtes système ni les autorités Windows. Le certificat local de deux jours sert uniquement à ce labo. Copier seulement les deux fichiers publics, l’EXE N et sa somme dans CoreIn avec les scripts de recette. Voir WINDOWS_VM_TESTS.md.

Pour changer de scénario entre deux lancements, écrire en ASCII dans le fichier fault.txt du répertoire de sortie l’une des valeurs normal, slow-exe, corrupt-exe, interrupted-exe, truncated-exe, http-error ou disconnect. Remettre normal après l’essai. Arrêter en créant STOP dans ce même répertoire et attendre la sortie du processus, qui retire le magasin privé TLS. Détruire la clé privée de recette une fois tous les essais signés. Les fixtures négatives de Create-LabFaults.java utilisent une copie de release.json et release.sig de N+1 sous $lab/metadata. VerifyLabFixtures.java contrôle les huit variantes avec le classpath de N.

## Préparation de production

1. Obtenir l’autorisation du responsable, créer une identité dédiée hors ligne selon UPDATE_SECURITY.md et faire vérifier son empreinte sur deux postes. Ajouter uniquement l’empreinte SHA-256 du DER public approuvée dans tools/distribution/production-public.sha256. Son absence actuelle bloque la préparation de production.
2. Recompiler avec cette clé publique. Valider l’empreinte du JAR avec InspectTrustAnchor.java. Si un certificat Authenticode reconnu est disponible, signer le lanceur avant l’encapsulation, signer ensuite le setup avec horodatage, puis vérifier les signatures Windows. Il faut alors recalculer la somme du setup et actualiser les champs SHA256 et Signed du rapport avant la recette et l’approbation du fichier final. Cette étape facultative reste manuelle et non testée.
3. Faire approuver l’empreinte exacte de l’EXE testé en VM, après contrôle de la matrice et des licences. Sur le poste hors ligne, utiliser du code revu et un classpath indépendant avec Release et Gson. Ne pas exécuter un JAR provenant d’un candidat non vérifié sur le poste de signature. Fournir uniquement des chemins et des empreintes.

~~~powershell
./tools/distribution/Complete-Release.ps1 -Candidate $candidate -Previous $previous -Channel Production -PrivateKey $privatePath -PublicKey $publicPath -ApprovedSetupSHA256 $approvedHash -ReviewedVerifierClasspath $reviewedClasspath
~~~

4. Vérifier indépendamment Production-verified. Relire NOTES.md, joindre les mentions tierces et les instructions de support. Le format impose un numéro précédent au moins égal à 1.0.0. Choisir une première version publique au-dessus de ce minimum. Les versions de laboratoire ne constituent pas une base publique.
5. Avec une validation de publication distincte uniquement, prévoir une release stable vX.Y.Z du dépôt et les quatre assets exacts. Vérifier les URLs latest/download/release.json, latest/download/release.sig et download/vX.Y.Z/CookieCore-Setup-X.Y.Z-x64.exe. Ne rendre le bouton actif qu’après contrôle du téléchargement et des octets publiés. Dans telecharger.html, copier le logo avec le site, ajuster son URL et remplacer le bouton désactivé par un lien HTTPS versionné de classe download et une empreinte visible. Ne pas héberger le reste du dépôt ni les rapports de test.
6. Si un contrôle échoue, interrompre la diffusion, conserver les journaux expurgés et préparer une version corrective supérieure. Les postes déjà activés ne rétrogradent pas automatiquement.

## Support et distribution

Le parcours testé concerne Windows 11 x64, sans Java système requis pour Cookie Core. Aucune configuration minimale GPU, RAM ou version antérieure de Windows n’a été certifiée. Pour une alerte, relever version Windows, nom du produit de sécurité, message exact, empreinte et provenance. Suspendre la diffusion du fichier, reproduire sur une machine isolée et comparer aux artefacts signés. Ne soumettre un éventuel faux positif à Microsoft qu’après validation de l’éditeur et autorisation d’envoi. Ne jamais désactiver de protection.

Conserver les avis et licences du runtime Temurin et de JavaFX, de Gson, Error Prone annotations et fxsvgimage. Vérifier les obligations de chaque composant et l’accès aux sources concernées avant publication. Le setup ne fournit ni Minecraft ni les identifiants Microsoft ni les fichiers d’un joueur. Prism Launcher 11.1.1 est téléchargé séparément depuis son dépôt officiel et contrôlé par empreinte. Prévoir la connexion interactive dans Prism, les environnements Java propres aux instances, les téléchargements de jeu et leurs licences. Les comptes, réglages, instances et mondes sont séparés du programme. Le journal de mise à jour peut survivre à la désinstallation.

