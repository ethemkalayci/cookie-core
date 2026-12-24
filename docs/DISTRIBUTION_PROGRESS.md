# Suivi du 22 décembre 2026

> **23 décembre 2026** · Les versions 1.0.195 et 1.0.196 sont publiées. Pour le canal actif, la clé Windows et la recette réussie, voir [Mises à jour automatiques](MISES_A_JOUR_AMIS.md). Les mentions antérieures de clé absente ou de publication en attente sont historiques.

Travail local sur main, base 9f0a43a. La mission Windows autonome remplace les anciennes consignes MSIX pour cette session. Aucun commit ni publication. L’état initial et la sauvegarde sont documentés dans DISTRIBUTION_AUDIT.md.

1. Audit et reproduction des 159 tests réussis, deux intégrations ignorées. Corrections updater, scripts WiX, EXE et vérification automatisée du MSI.
2. Première paire lab192/193 écartée pour collisions de composants. Deuxième paire rc192/193 installée en VM avec succès. Les 12 témoins ont survécu à l’activation et aux désinstallations.
3. Détection d’un EXE temporaire conservé après refus d’un répertoire cible existant. Correction dans UpdateInstaller et test de non-régression. Les installateurs de référence sont ceux de build/RECETTE-UNIQUEMENT, générés dans build/validation-final depuis une archive HEAD complétée par les modifications de distribution, sans les deux fonds personnels. Les deux tests supplémentaires de PrismRuntimeTest ne changent pas les binaires.
4. Le serveur de la dernière campagne utilise build/tls-clean et build/clean-meta. Les captures et rapports sont dans build/VM-Recette. Les modes de défaillance antérieurs sont documentés par build/tls-vm et le premier succès par build/tls-final. Les scripts temporaires du partage sont propres à cette campagne. Ne jamais les relancer aveuglément.
5. Contrôler git status et les empreintes des installateurs avant toute reprise. Ne restaurer aucun instantané si des données invitées antérieures sont présentes. Le nom réservé aux données originales est CookieCore-AvantRecette dans le dossier CookiesStudio de l’invité. Toujours vérifier l’état final dans WINDOWS_VM_TESTS.md.


## Clôture

Campagne terminée. T39 réussi, données originales rétablies, VM éteinte. Les serveurs HTTPS de recette sont arrêtés et les clés privées temporaires supprimées. Les 168 tests Java sont au vert. Pour les preuves, lire DISTRIBUTION_VALIDATION.md et le journal build/check-concurrent.log. Pour les priorités restantes lire DISTRIBUTION_NEXT_STEPS.md. Ne pas relancer les anciens scripts temporaires. Recréer une paire de clés et des candidats dédiés pour une nouvelle campagne.

## Suite de la campagne privée

Voir [la recette privée 1.0.194](VALIDATION_AMIS_1.0.194.md) pour le dernier état. 169 tests Java réussis. Le menu Minecraft reste bloqué par OpenGL dans la VM et le lanceur initialement refusé sur l’hôte a réussi les trois tests le 23 décembre avec Smart App Control actif. La réception par téléchargement sur un autre PC reste à vérifier. VM laissée démarrée à la fin de ce nouvel essai, réglages inchangés.
