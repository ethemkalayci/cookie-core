# Mise à jour Windows de Cookie Core

> **23 décembre 2026** · Les versions 1.0.195 et 1.0.196 sont publiées. Pour le canal actif, la clé Windows et la recette réussie, voir [Mises à jour automatiques](MISES_A_JOUR_AMIS.md). Les mentions antérieures de clé absente ou de publication en attente sont historiques.

## Périmètre de confiance

- Authenticode identifie l’éditeur Windows lorsqu’une chaîne reconnue valide la signature. Signer l’EXE avant de calculer son empreinte et de signer le manifeste. Une modification ultérieure invalide les artefacts associés.
- Ed25519 authentifie les octets exacts de release.json via release.sig (64 octets). La clé publique X.509 DER est incluse dans l’application. Une clé de recette ne valide aucune publication de production.
- SHA-256 compare le fichier reçu à la valeur couverte par le manifeste. Une empreinte publiée seule ne prouve pas l’identité de l’éditeur.
- La réputation SmartScreen reste une décision de Windows. Aucune exclusion, modification du magasin système ou désactivation de protection ne fait partie de la procédure.

## Préparer une identité publique de production

Décision explicite du responsable de publication, hors recette. Sur une machine de signature déconnectée, créer un dossier vide réservé au signataire sur un volume chiffré, hors dépôt et hors synchronisation. Ouvrir `jshell` du JDK 25 dans ce dossier. Le bloc évite l’affichage de la paire et refuse d’écraser des clés existantes.

```java
{
    var pair = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    Files.write(Path.of("private.pk8"), pair.getPrivate().getEncoded(), StandardOpenOption.CREATE_NEW);
    Files.write(Path.of("public.der"), pair.getPublic().getEncoded(), StandardOpenOption.CREATE_NEW);
}
/exit
```

Le PKCS#8 de cet exemple est en clair **dans le volume chiffré**. Conserver une sauvegarde chiffrée hors ligne, contrôler son accès et tester la restauration. Ne transférer que public.der vers la compilation. Vérifier son empreinte SHA-256 indépendamment sur le poste de signature et le poste de compilation. Fournir `-PrequireUpdatePublicKey=true` et `-PupdatePublicKeyFile=chemin-vers-public.der`. Contrôler aussi les octets réellement intégrés au JAR dans l’image et identifier le signataire prévu avant toute diffusion. Une clé DER valide peut être une clé de laboratoire. L’identité approuvée doit être vérifiée séparément.

## Signer et valider

Employer une copie revue des outils sur le poste hors ligne. Les variables PowerShell représentent uniquement les chemins, les versions et le classpath des JAR applicatifs. Utiliser un répertoire de métadonnées neuf. Ne jamais transmettre la clé privée au build, à la VM ou à GitHub.

Utiliser Complete-Release.ps1 en mode Production avec l’empreinte approuvée et le classpath indépendant décrits dans WINDOWS_RELEASE_RUNBOOK.md. Les utilitaires SignRelease.java et VerifyRelease.java sont des briques internes. L’appel direct au signataire omet les contrôles d’identité de la chaîne.

Vérifier de nouveau avec la clé approuvée sur une seconde machine. Livrer ensemble l’EXE, son fichier .sha256, release.json et release.sig sans transformation de fin de ligne. Le tag attendu est vX.Y.Z. L’outil signe pour 90 jours avec minimumVersion 1.0.0. Avant expiration, prévoir un renouvellement contrôlé ou une version plus récente pour les joueurs restés sur une version antérieure. La rotation exige un installateur de transition validé avec l’ancienne clé et intégrant la suivante. En cas de compromission, suspendre les publications, informer les utilisateurs par un canal indépendant et redistribuer manuellement une version vérifiée. Le client ne révoque pas à distance une clé compromise.

## Contrôles et reprise

Le client installé interroge via HTTPS les fichiers de la dernière publication GitHub. Les redirections restent limitées aux hôtes de ReleaseClient, sans port explicite, identifiants ni fragment. Délais de connexion et lecture de 10 et 15 secondes, échéances contrôlées entre les opérations de 45 secondes par métadonnée et 15 minutes pour la charge utile. Une lecture bloquée peut retarder l’annulation jusqu’au délai réseau. Les erreurs réseau affichées ne reprennent pas les URL temporaires signées.

Après vérification de signature, le lecteur exige du JSON UTF-8 strict, des champs uniques et des nombres entiers pour schema et size. Le client refuse les versions inférieures ou identiques, les origines inattendues, les dates incompatibles, les métadonnées de plus de 16 Kio et les installateurs dépassant 1 Gio. La taille et le condensat sont revérifiés dans le processus auxiliaire.

Les opérations utilisent `%LOCALAPPDATA%/CookiesStudio/CookieCore-updates`. Chaque tentative a un UUID. Avant transfert à l’auxiliaire, une annulation ou un échec entraîne le nettoyage ciblé des téléchargements créés. L’auxiliaire attend le parent et prend le verrou. Il conserve installer-transaction en cas d’état incertain et ne force jamais l’arrêt de Windows Installer. L’EXE temporaire est supprimé après retour de l’installateur si possible. Un arrêt brutal ou un verrou peut laisser des fichiers.

Consulter state et helper.log du répertoire UUID, les événements MsiInstaller et la liste des applications. Masquer avant partage les chemins personnels et toute information d’identification. En cas de transaction orpheline, confirmer la fin de l’installation et l’identité de la version concernée, sauvegarder les journaux, puis faire traiter par le support le seul marqueur associé. Si une version incomplète existe, la désinstaller par Windows après identification. Ne jamais supprimer globalement le dossier des mises à jour ni toucher à CookieCore/prism-data.

Le nouveau launcher doit confirmer l’affichage de son interface dans les 90 secondes. L’activation atomique conserve les métadonnées signées, healthy, state et active. La politique durable-after-health-v1 autorise la redirection locale validée après expiration du manifeste. Elle ne permet aucun nouveau téléchargement expiré. L’ancienne installation reste disponible avec l’argument `--cookiecore-retained`. Cette architecture suppose le compte Windows et les fichiers installés intègres. Elle ne protège pas contre un processus local capable de remplacer les exécutables du même utilisateur.

## Preuves

`./gradlew.bat test --tests 'be.cookies.studio.core.distribution.*' '-PdistributionBuildDirectory=build/sectest'` a réussi les 61 tests ciblés. Voir build/sectest/test-results/test. Les tests simulent notamment les réponses HTTP et les processus d’installation. Ils couvrent les troncatures, annulations, erreurs de signature, conflits d’accès, reprise et activation. Les preuves Windows de bout en bout sont traitées dans DISTRIBUTION_VALIDATION.md.
