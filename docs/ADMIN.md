# Cookie Core Admin

Ouvre le raccourci **Cookie Core Admin** du Bureau. Il démarre une application locale dans le navigateur par défaut. Si l’onglet est fermé depuis plus de vingt minutes, rouvre le raccourci. Ne partage pas l’URL. Le programme utilise un port temporaire sur 127.0.0.1. Une seule session de gestion fonctionne à la fois sur le profil Windows.

## Publier une annonce

1. Dans Annonces, clique sur Nouvelle annonce. Saisis le titre, la catégorie et le texte. Laisse le lien externe vide pour ouvrir l’article Cookie Core. Le panneau crée son adresse avec l’identifiant attribué au brouillon. Pour ouvrir un autre site, indique son adresse HTTPS. Efface cette adresse pour revenir au lien automatique. Choisis une image locale JPEG ou PNG de moins de 5 Mio ou utilise l’adresse d’une image du catalogue.
2. Enregistre le brouillon. Relis la fiche, clique sur Publier et vérifie le lien avant de confirmer. L’article automatique devient accessible après publication et mise à jour du site. L’action met à jour le journal du studio pour tous les joueurs. La date affichée sert au classement, sans programmation de l’envoi.
3. Masquer et Démasquer préparent un brouillon à publier. La fiche reste modifiable dans le filtre Masqués et conserve son identifiant. Le champ visible est vrai par défaut. Le dépôt GitHub reste public et les anciens clients peuvent afficher les fiches masquées.

## Gérer un modpack

Pour un pack CurseForge, consulte la [procédure complète avec export Prism, test local et publication](MODPACK_CURSEFORGE.md).

Modpacks → Nouveau modpack ou Modifier. Pour une nouvelle édition, conserve la fiche et augmente sa version. Le ZIP doit être un export Prism OneSix propre, avec instance.cfg et mmc-pack.json. Un import local de moins de 2 Gio renseigne Minecraft, le loader et son numéro, puis calcule le SHA-256. Les fichiers sont analysés sans lancer leurs mods. Le contrôle automatique ne remplace ni la vérification manuelle des données personnelles et des licences, ni un essai d’installation dans la VM.

Une fiche peut aussi référencer un ZIP déjà hébergé avec son lien HTTPS et sa somme SHA-256. Sans ces deux champs, l’enregistrement local reste possible mais la publication est bloquée. Pour compléter une ancienne fiche sans archive, conserve son identifiant et sa version, puis ajoute le premier ZIP via Modifier. En cas de chargement d’un ZIP local, la confirmation rend d’abord l’archive publique sur les Releases de cookie-core-data puis publie la fiche. Si l’écriture du catalogue échoue ensuite, l’archive peut déjà être publique. Un nouvel essai réutilise le fichier de même empreinte.

Le champ facultatif Image Discord Rich Presence contient la clé de l’image importée dans le Discord Developer Portal. Laisse-le vide pour le logo Cookie Core. Consulte [la procédure Discord](DISCORD_RICH_PRESENCE.md).

La publication crée un commit sur main dans cookie-core-data depuis une copie temporaire. Elle ne modifie pas le dossier core-data du Bureau. Pense à synchroniser ce dossier si tu l’utilises aussi. En cas de conflit, actualise, conserve ton texte, annule le brouillon obsolète et réapplique tes modifications. Attends que GitHub Pages actualise les fichiers puis relance le launcher. Masquer un contenu ne supprime ni son historique GitHub, ni les copies déjà distribuées.

## Déployer une nouvelle version du launcher

1. Modifie le code du projet core et vérifie les ressources suivies par Git. Dans Mises à jour, sélectionne une version supérieure, complète les notes et clique sur Compiler et tester. Les résultats restent sur ce PC.
2. Clique sur Dossier. Teste le setup dans la VM et compare son empreinte avec celle affichée. En cas de blocage Windows, conserve les protections, vérifie le journal et ne signe pas un fichier non validé.
3. Clique sur Valider et signer après ces contrôles. La clé privée reste protégée par la session Windows du propriétaire. La signature Ed25519 protège les mises à jour. Windows peut encore bloquer le programme sans signature Authenticode.
4. Relis les notes puis confirme Publier sur GitHub. Cette opération crée la version publique et son tag sur la branche distante. Elle ne pousse pas les modifications locales du code source. Les launchers à partir de la version 1.0.195 vérifient les mises à jour au démarrage.
5. Clique sur Vérifier le canal. La vérification contrôle le téléchargement et la signature sans installation. Réessaie après quelques minutes si les liens GitHub n’ont pas encore été actualisés. Contrôle le redémarrage dans la VM.

Consulte [le guide de signature et de récupération](MISES_A_JOUR_AMIS.md) avant de changer de PC ou de réinstaller Windows.

## Exploitation

Le raccourci utilise Python 3.15 sur ce PC. En secours, lance Cookie Core Admin.cmd à la racine du projet. Les opérations utilisent Git, Git Credential Manager, le JDK Temurin 25 et PowerShell 7.4 ou ultérieur. Si le PowerShell installé avec Codex change d’emplacement, installe PowerShell 7 dans le PATH ou mets à jour powershell.txt dans le dossier du panneau.

Les brouillons, les pièces jointes importées, les fiches masquées, le dernier journal et les références aux candidats se trouvent dans %LOCALAPPDATA%\CookiesStudio\CookieCore-Admin. Les fichiers importés sont conservés localement, même si tu annules le formulaire. Le dossier build du projet contient les candidats. Aucun secret de publication ne doit être ajouté au projet ou aux notes publiques.

Tests isolés depuis la racine du projet avec Python et Git configurés.

~~~powershell
python -B tools/admin/test_admin.py
~~~

Ces tests utilisent un dépôt Git local temporaire et simulent les envois GitHub. Aucune publication de test sur les dépôts publics.
