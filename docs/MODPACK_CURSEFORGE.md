# De CurseForge à Cookie Core

Guide Windows pour le launcher 1.0.196 et le panneau Cookie Core Admin. Le catalogue des modpacks est indépendant des mises à jour du launcher. Ajouter un pack ne demande pas de compiler Cookie Core.

## 1. Choisir le mode de diffusion

**Pour toi seul**, suis les étapes 2 à 5. L’import crée une instance personnelle.

**Pour tes joueurs**, suis également les étapes 6 à 9. Le bouton Publier du panneau met le ZIP local sur un dépôt GitHub public. Toute personne ayant le lien pourra le télécharger. Masquer la fiche plus tard ne retire pas le ZIP déjà publié.

Avant de préparer une diffusion, relève la page du pack, son auteur, la version exacte, les conditions de réutilisation et les crédits à conserver. Vérifie que tu peux réhéberger sur GitHub le pack, les fichiers JAR qu’il contient, ses éventuels scripts, ressources, shaders et illustrations. Si les conditions sont ambiguës, demande les autorisations ou garde le pack en local. L’option de distribution de [CurseForge](https://support.curseforge.com/support/solutions/articles/9000207877) concerne l’accès par des outils tiers. Ne la prends pas pour une autorisation générale de réhébergement.

**Si la redistribution n’est pas autorisée ou reste incertaine**, publie plutôt une annonce avec la page CurseForge dans le champ Lien externe HTTPS. Chaque joueur peut installer le pack depuis la source dans Prism, puis suivre les étapes d’import personnel. Un lien de fiche CurseForge ne fonctionne pas dans le champ de téléchargement du ZIP du catalogue.

## 2. Sélectionner la bonne version

1. Sur CurseForge, ouvre la fiche du modpack Minecraft Java puis Files ou Fichiers.
2. Choisis une version client précise. Évite les archives Server Pack, destinées aux serveurs. Note la version du pack, celle de Minecraft, le loader et les besoins en mémoire indiqués par l’auteur.
3. Vérifie le loader. Le panneau actuel reconnaît Forge, NeoForge, Fabric et Vanilla. Quilt et LiteLoader ne sont pas pris en charge. Ne remplace pas un loader par un autre pour faire passer la validation.
4. Si tu rejoins un serveur existant, utilise la version client demandée par son administrateur.

## 3. Installer dans Prism Launcher

Utilise une instance neuve dans [Prism Launcher](https://prismlauncher.org/), de préférence dans une installation réservée à la préparation des packs. Cela évite de toucher au profil Prism géré par Cookie Core.

1. Clique sur **Ajouter une instance** puis **CurseForge** dans la colonne de gauche.
2. Recherche le nom exact, vérifie l’auteur, sélectionne la version client souhaitée et valide.
3. Si Prism demande des téléchargements manuels, suis les liens fournis, enregistre les fichiers dans le dossier indiqué et attends leur détection. Ne remplace pas un fichier absent par une autre version au hasard.
4. Si tu as déjà le ZIP CurseForge, passe par **Ajouter une instance → Importer** et sélectionne ce ZIP compatible. Attends que Prism termine l’installation complète.
5. Ouvre **Modifier → Version** sur l’instance puis vérifie Minecraft et le loader. Contrôle les mods activés. Si possible, utilise une copie pour tester le lancement jusqu’au menu principal, puis quitte le jeu. Garde l’instance destinée à l’export sans données de jeu.

Le [format CurseForge](https://support.curseforge.com/support/solutions/articles/9000197908-exporting-a-modpack-for-curseforge-project-submission) utilise un manifeste et des fichiers de personnalisation. De nombreux mods sont référencés et téléchargés pendant l’installation. Cookie Core attend un export Prism complet. [Installation de modpacks dans Prism](https://prismlauncher.org/wiki/getting-started/download-modpacks/) et [téléchargements manuels](https://prismlauncher.org/wiki/help-pages/flame-platform/).

## 4. Exporter une instance propre

1. Dans Prism, sélectionne l’instance préparée, puis **Exporter** ou **Exporter l’instance** dans le menu de l’instance.
2. Choisis **Prism Launcher (.zip)** ou le format compatible MultiMC, selon la version. Évite les formats CurseForge ZIP et Modrinth MRPACK pour cet export.
3. Inclus les fichiers de l’instance, les mods nécessaires et les configurations qui font partie du pack. Conserve les dossiers de scripts et de ressources requis, par exemple kubejs, scripts, defaultconfigs ou resourcepacks.
4. Décoche les éléments personnels ci-dessous. Si nécessaire, prépare une copie de travail et réexporte-la. Ne supprime rien de ton profil de jeu habituel.
5. Enregistre le ZIP dans un dossier de préparation, par exemple MonPack-Prism-1.0.0.zip. Ouvre-le dans 7-Zip pour vérifier sa structure.

### Exemple pour un pack moddé

~~~text
MonPack-Prism-1.0.0.zip
├── instance.cfg
├── mmc-pack.json
└── minecraft/
    ├── mods/
    │   ├── premier-mod.jar
    │   └── autre-mod.jar
    ├── config/
    ├── defaultconfigs/    (si nécessaire)
    └── kubejs/            (si nécessaire)
~~~

Le nom .minecraft est aussi accepté. Le ZIP doit contenir une seule instance. Dans instance.cfg, le type attendu est InstanceType=OneSix. Un pack moddé doit inclure les vrais JAR dans le dossier mods. Renommer le ZIP CurseForge ne réalise aucune conversion.

### À exclure avant l’import dans le panneau

- Comptes et données de profil — accounts.json, launcher_accounts.json, launcher_profiles.json, prismlauncher.cfg, usercache.json, username-cache.json et player-volumes.properties.
- Données de jeu — saves, screenshots, logs, crash-reports, options.txt et servers.dat. Le panneau refuse aussi les dossiers saves prévus pour certaines cartes d’aventure. Vérifie que le pack peut fonctionner sans eux.
- Secrets et réglages locaux — resourceful-config-web.json, .env, private.dpapi, fichiers de gestion .cookiecore, mots de passe, clés API, webhooks, chemins personnels et commandes de lancement personnalisées. Inspecte les configurations des mods, y compris les cartes du monde et les marqueurs personnels.
- Ne joins pas le dossier global de Prism, le jeu Minecraft, les comptes ou une installation Java.

Le contrôle automatique ne détecte pas tous les secrets. Le panneau conserve localement les fichiers importés, même si tu annules le formulaire. Fais le tri avant de sélectionner l’archive.

### Limites du panneau

ZIP strictement inférieur à 2 Gio, au maximum 4 Gio décompressés et 30 000 entrées. Pas de ZIP chiffré, de liens symboliques ni de chemins en double. Les fichiers instance.cfg et mmc-pack.json sont limités à 256 Kio chacun. Image PNG ou JPEG de moins de 5 Mio.

## 5. Tester le ZIP sans rien publier

1. Ouvre Cookie Core puis **Instances → Mes instances → Importer ou gérer → Importer un export Prism**.
2. Choisis le ZIP exporté et donne-lui un nom distinct, par exemple Test MonPack 1.0.0.
3. Lance cette nouvelle instance avec ton compte Minecraft Java. Vérifie le menu, la version du jeu, le loader et la présence des mods attendus. Pour tester une quête, un script ou une génération de terrain, utilise uniquement un monde de test neuf.
4. Vérifie que le résultat fonctionne sans dépendre d’un fichier de ton ancienne instance. Ferme le jeu puis relance une seconde fois.
5. Si tu modifies le ZIP après ce test, recommence le test avec l’archive définitive. Garde le ZIP original testé à part. Ne réexporte pas la copie qui vient de servir à jouer.

## 6. Créer une fiche dans Cookie Core Admin

Ouvre le raccourci Bureau **Cookie Core Admin**, clique sur **Actualiser**, puis **Modpacks → Nouveau modpack**.

| Champ | Action |
|---|---|
| Nom | Nom public du pack, en respectant les conditions de l’auteur |
| Version du modpack | Numéro de l’édition proposée, par exemple 1.0.0. Tu peux reprendre la version amont si tu distribues le pack à l’identique |
| Export Prism | Choisis le ZIP final testé. Attends « Fichier prêt sur ce PC » |
| Version Minecraft, loader et version du loader | Valeurs extraites du ZIP. Compare-les à celles de Prism |
| Adresse HTTPS du ZIP et SHA-256 | Remplis automatiquement pour un ZIP local. L’adresse prévue devient utilisable après publication |
| Illustration | Choisis une image autorisée ou l’adresse d’une image du catalogue Cookie Core |

Clique sur **Enregistrer le brouillon**. La fiche reste locale. Si le pack est déjà hébergé avec autorisation, tu peux aussi renseigner ensemble le lien HTTPS direct de l’export Prism et le SHA-256 exact de ce fichier. Une fiche sans lien ni empreinte peut rester en brouillon, mais la publication est bloquée. Si une ancienne fiche est déjà en ligne sans archive, clique sur Modifier pour ajouter le premier ZIP en conservant la même version.

Contrôle facultatif dans PowerShell pour comparer la somme de ton fichier à celle du panneau, en remplaçant le chemin par le tien.

~~~powershell
Get-FileHash -Algorithm SHA256 -LiteralPath 'C:\Packs\MonPack-Prism-1.0.0.zip'
~~~

## 7. Publier et vérifier

1. Vérifie une dernière fois l’archive, l’image, les crédits, le droit de redistribution et la version.
2. Dans **Modpacks → Brouillons**, clique sur **Publier** puis confirme. Pour un ZIP local, le panneau envoie l’archive sur les Releases publiques de cookie-core-data, vérifie l’empreinte puis actualise le catalogue. Si le catalogue échoue après l’envoi, l’archive peut déjà être publique.
3. Attends la mise à jour de GitHub Pages. Ouvre le [catalogue public](https://ethemkalayci.github.io/cookie-core-data/instances/instances.json) et recherche le nom et la version. Vérifie que downloadUrl et sha256 sont renseignés.
4. Ferme puis rouvre Cookie Core. Dans **Instances**, sélectionne le pack dans la liste des instances officielles, clique sur **Installer** puis **Jouer**. Vérifie cette installation officielle séparément de ton import personnel.
5. Si possible, reproduis ce dernier test sur un autre PC. L’installation du modpack ne publie pas automatiquement d’annonce dans le journal du studio.

## 8. Mettre à jour la même fiche

Prépare et teste un nouvel export propre. Dans **Modpacks**, ouvre la fiche existante avec **Modifier**. Change la version, par exemple de 1.0.0 à 1.0.1, puis choisis le nouveau ZIP. Vérifie les champs et publie le brouillon. Tu conserves ainsi l’identifiant associé aux installations des joueurs. Un nouveau modpack créerait une autre fiche.

Le joueur voit **Mettre à jour** pour le pack officiel installé. Sauvegarde les mondes avant un changement de version, surtout en cas de changement de Minecraft ou de loader. La mise à jour du pack est distincte de celle du launcher.

## 9. Résoudre les erreurs courantes

| Symptôme | Vérification |
|---|---|
| mmc-pack.json ou instance.cfg absent | Refaire l’export depuis Prism au format Prism Launcher |
| Aucun mod JAR | Vérifier les téléchargements manuels, les fichiers cochés et minecraft/mods |
| Données personnelles détectées | Retirer les fichiers signalés de la copie de préparation et refaire l’export |
| Pack visible mais indisponible | Vérifier la présence conjointe du lien direct et du SHA-256 |
| Échec de contrôle d’intégrité | Comparer les empreintes du ZIP testé et du fichier réellement hébergé. Ne pas ignorer cette erreur |
| Pack absent du launcher | Vérifier le brouillon, le catalogue public et le délai GitHub Pages. Relancer en ligne |
| Le jeu se ferme | Comparer Java, mémoire, Minecraft, loader, mods et scripts aux exigences de la fiche du pack. Ne pas partager les journaux bruts s’ils contiennent des données personnelles |

Voir aussi le [guide du panneau](ADMIN.md) et les [Releases des contenus](https://github.com/ethemkalayci/cookie-core-data/releases).
