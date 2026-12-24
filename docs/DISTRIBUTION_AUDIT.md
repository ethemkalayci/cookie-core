# Audit Windows du 22 décembre 2026

## Point de départ

Dépôt local C:\Users\kalay\Desktop\core, main 9f0a43a, parent 362009f, origin/main identique au démarrage, origin https://github.com/ethemkalayci/cookie-core.git. Autre branche locale fix/msix-20261115 à 0f0a30d. Aucun stash ni commit inaccessible signalé par git fsck. Aucun commit sur les scripts PowerShell sous tools/distribution dans l’historique local toutes branches. Les anciens résultats du dossier build et le packaging MSIX ne fournissaient pas la chaîne EXE demandée.

Sauvegarde vérifiée fichier par fichier avant modification dans C:\Users\kalay\AppData\Local\Temp\CoreBackup-79d7fcfb-c3c7-4154-b370-6122ab0594d8. Les dix fichiers préexistants sont .idea/.name, Theme.java (fin de ligne), .idea/cssdialects.xml, CODEX_PROMPT.md, les deux PNG default-background-1 et -2 sous images/banners, tools/MontDino-Prism-1.0.1-nettoye.zip, tools/preparer_montdino.py et les deux noms inhabituels « ' » et « erskalayDesktopcore' ». Les deux PNG non suivis sont inclus par Gradle dans les candidats locaux rc, absents des reconstructions propres. Aucun contenu de compte personnel requis.

## Écarts et priorités

- AGENTS.md, CODEX_PROMPT.md et les anciens documents de migration privilégient MSIX. La mission du 22 décembre donne priorité à l’EXE autonome. Les tâches Store restent distinctes. Absents au départ : README.md racine, docs/README.md, docs/PROGRESS.md, docs/DISTRIBUTION_NEXT_STEPS.md, docs/DISTRIBUTION_VALIDATION.md et gradle.properties. Le précédent suivi est docs/CODEX_PROGRESS.md.
- Le workflow appelait Get-Wix.ps1, Gradle attendait tools/distribution/Package.ps1 et le test natif ignorait le nom versionné. Les huit utilitaires Java étaient présents. Aucun WiX utilisable dans le PATH. Reconstruction avec cache local vérifié, sans installation globale.
- JAVA_HOME manquant dans le processus initial. Temurin 25.0.5 x64 trouvé sous .jdks. Gradle 9.3.0 charge native-platform via System.load. Avertissement non bloquant, aucune option ajoutée au Wrapper pour le masquer. Le JAR du Wrapper était différent de la référence Gradle 9.3.0, ce qui ne prouve pas une altération. Remplacement par le JAR officiel contrôlé et épinglage du ZIP. Voir [empreinte du Wrapper](https://services.gradle.org/distributions/gradle-9.3.0-wrapper.jar.sha256) et [empreinte du ZIP](https://services.gradle.org/distributions/gradle-9.3.0-bin.zip.sha256).
- Le premier check isolé a reproduit 159 réussites et deux tests réseau ignorés. Les 24 contrôles historiques sont ceux du Store. Les contrôles MSI, JavaFX et HTTPS sont séparés. Une copie avec accents a révélé une ClassNotFoundException dans le worker Gradle. Le script de candidature utilise le codage natif du fichier d’arguments sur ces chemins, avec sources Java explicitement UTF-8.
- 230 GUID MSI communs sur 233 entre les deux premiers prototypes. La chaîne finale isole les composants par version et vérifie les tables MSI produites. L’activation conserve la version de secours. Les deux entrées Démarrer restent un point ergonomique à traiter.
- La VM contenait des données antérieures. L’instantané n’a pas été restauré. Consulter WINDOWS_VM_TESTS.md pour les mesures d’isolation et les limites.

## Couverture fonctionnelle

PackagedLauncher, CookieCoreApp, LauncherUpdate, ReleaseClient, Release, Activation et UpdateInstaller portent le démarrage et le remplacement du programme. SettingsService, LauncherSession, PrismRuntime, PrismLauncherService, PrismAccountService et InstanceManager gardent les responsabilités du profil et du jeu. La validation porte sur le binaire Prism portable 11.1.1 contrôlé par empreinte, les fichiers de test, le catalogue, les vues et la chaîne EXE. Une partie réelle avec compte Microsoft reste à valider. Les tests de données synthétiques ne démontrent pas la compatibilité de chaque modpack.

