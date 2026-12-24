# Cookie Core 1.0.194 · Recette privée du 22 décembre 2026

**GO pour la recette interne du launcher. NO-GO pour distribuer à des amis en vue de jouer.** Le bouton Jouer a démarré le processus du jeu via Prism. Le pilote de la VM a empêché l’ouverture du menu principal. Le refus du lanceur sur l’hôte le 22 décembre ne s’est pas reproduit le 23 décembre.

## Fichier évalué

C:\Users\kalay\Desktop\core\build\Prive-1.0.194\CookieCore-Setup-1.0.194-x64.exe

53 378 048 octets. SHA-256 ac8dee659f608c406e7a79b2fd566cce516627054e39e76c13805c4fd29f0fc6. Pas de signature Authenticode. Candidat privé à mise à jour manuelle, sans clé de laboratoire ni clé de production. La politique de vérification des versions signées reste inchangée. Aucune publication ou transmission à un tiers. Conserver cette empreinte pour identifier la version testée.

## Travail terminé

- Construction depuis une copie isolée de main 9f0a43a avec les corrections locales, sans les deux fonds non suivis. Java 25 et JavaFX 25 inclus. Les avis de JavaFX 25+29, fxsvgimage, Gson et Error Prone sont intégrés dans app/notices. Provenance des textes dans tools/distribution/notices/SOURCES.txt. Le test de packaging compare chaque avis à sa source locale.
- Introduction vidéo protégée contre une exception de création, un lecteur bloqué et les fins multiples. Délai de secours de 25 secondes. Le runtime de l’image a passé les essais vidéo, repli et six écrans. Lancement de l’EXE natif de l’image bloqué sur l’hôte à 16 h 13, événements Code Integrity 3077 et 3033. Le setup n’a jamais été exécuté sur l’hôte. Voir build/amis194-integrity.txt. Les deux certificats locaux de signature de code observés étaient autosignés et expirés. Aucune tentative de contournement.
- Prism 11.1.1 est contrôlé à l’extraction et à la réutilisation. Le marqueur seul ne suffit plus. Empreintes de prismlauncher.exe, Qt6Core, Qt6Gui, Qt6Widgets et qwindows vérifiées contre le ZIP officiel déjà épinglé par SHA-256. Ce sous-ensemble ne couvre pas toutes les DLL.
- 169 tests Java, 169 réussites et zéro ignoré avec les intégrations réseau activées. 247 composants MSI contrôlés. Rapports dans build/amis194/build/test-results/test, build/amis194.log et build/amis194-smoke.log. Ces résultats ne transforment pas l’échec du test natif hôte en réussite.

## Essai réel

Windows 11 x64 build 26300.9457 dans VirtualBox. Le SID Administrateurs était présent, malgré l’intitulé de session de test. La validation d’un compte réellement standard reste ouverte. L’ancienne application CookieCore.exe a été fermée et conservée. Installation privée par utilisateur avec code 0, sans Java dans le PATH. Contrôle du SHA-256 du setup avant installation et du JAR installé après lancement. Empreinte du JAR identique à la compilation, 9c65cfc861fe6e767808a5b39a34203b8e36c277737fb75a2ba87bce2702d71b.

Le raccourci de 1.0.194 a ouvert le launcher, l’introduction a été lue et le compte déjà connecté a été reconnu. Avec l’autorisation du propriétaire, création de Test Core, Vanilla 1.20.1. Le clic sur Jouer a lancé Prism, le téléchargement des ressources Mojang puis javaw.exe. Minecraft a affiché GLFW 65542, pilote sans prise en charge OpenGL. Aucun monde ouvert et aucun serveur rejoint. Les paramètres de la VM sont restés à 11 252 Mio, 9 processeurs, 128 Mio de mémoire vidéo et accélération 3D désactivée selon la demande du propriétaire. La [documentation VirtualBox](https://docs.oracle.com/en/virtualization/virtualbox/7.2/user/guestadditions.html) décrit la prise en charge 3D par les Guest Additions. Le test ne démontre ni une insuffisance de RAM ni une réussite de jeu sur PC physique.

Les processus du jeu et de Prism se sont arrêtés. La VM reste démarrée avec Cookie Core 1.0.194 et l’instance de test. Le setup temporaire a été retiré de la VM après contrôle de son empreinte. Les deux partages temporaires sont détachés. Aucun changement de l’instantané. Les relevés sont dans build/VM-Amis194/out et les captures locales dans build/VM-Recette/private-*.png. Garder ces fichiers locaux, certaines captures affichent le pseudo du joueur.

## Contrôle Windows du 23 décembre 2026

**GO pour un essai privé du lanceur sur un PC témoin.** La réception par téléchargement et le lancement sur un autre PC protégé restent à tester. Ce verdict ne couvre pas le jeu.

Le 22 décembre à 16 h 13, l’événement 3077 de Code Integrity identifie VerifiedAndReputableDesktop et le SHA-256 complet DCC22DEAB739B6015C88FAA20D2275463011865A6CE01BFCE28342E95EA2366E. Il s’agit du lanceur CookieCore-1.0.194.exe de 530 944 octets. L’empreinte est identique à celle du lanceur extrait avec WiX du MSI de 52 754 869 octets présent à l’octet 617752 du setup privé. Le setup lui-même a été installé dans la VM avec le code de sortie 0. Il n’a pas été exécuté sur l’hôte.

Le 23 décembre à 15 h 51, Smart App Control était actif avant et après le test isolé de l’image inchangée. Vidéo, repli sans vidéo et lancement natif avec six écrans et fermeture propre ont réussi. Voir build/review-194-c2260953-95ed-4ddc-b70f-5475df5f0266 et build/VM-Amis194/out/install.txt. La raison du changement de décision est inconnue. Les deux EXE restent non signés.

### Essai gratuit limité

Conserver le setup d’origine et communiquer sa somme par un autre canal. Sur un PC Windows 11 x64 de test, télécharger le fichier par le canal prévu, comparer son SHA-256 puis suivre INSTALLATION_AMIS.md. Garder les protections actives. En cas d’alerte, arrêter et relever le nom précis du fichier et le message sans données personnelles. Distinguer une alerte SmartScreen sur le téléchargement du refus du lanceur par Smart App Control.

Si le même lanceur est refusé, le dossier local build/Reexamen-Microsoft-1.0.194 contient le fichier et un texte pour le [portail Microsoft](https://www.microsoft.com/en-us/wdsi/filesubmission). Aucun envoi effectué. Le setup dépasse la limite de 50 Mo du formulaire. Un examen du lanceur ne couvre pas le setup. [Microsoft explique la décision de Smart App Control](https://learn.microsoft.com/en-us/windows/apps/develop/smart-app-control/overview).

Pour les prochaines versions, [SignPath Foundation](https://signpath.org/terms) propose une signature gratuite sous conditions pour des projets open source déjà diffusés. Aucune licence générale OSI identifiée à la racine du dépôt. Si une signature est obtenue, traiter le lanceur avant son intégration au setup puis le setup final, recalculer les empreintes et refaire la recette.

## Décisions restantes

1. Sur un Windows x64 disposant d’un pilote OpenGL adapté et d’un compte standard, valider avec le même fichier la première connexion Prism et l’arrivée au menu Vanilla. Contrôler une instance moddée représentative avant de la promettre. Aucun compte d’ami ni ordinateur tiers n’est accessible ici. Ne pas utiliser le Windows hôte pour la recette.
2. Sur un PC qui refuse le binaire, respecter le blocage. Faire examiner le fichier exact par le fournisseur de protection après accord du propriétaire, ou préparer une signature Authenticode reconnue si nécessaire. Toute signature ou reconstruction modifie l’empreinte et impose un nouvel essai. Aucun achat ni envoi autorisé à ce stade.
3. Ne transmettre que le setup validé, sa somme et le guide après décision du propriétaire. Aucun partage d’archive du projet, de profil Prism ou de journaux.

