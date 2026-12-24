# Conditions avant diffusion

Les deux versions actuelles sont exclusivement réservées à la recette. Ne pas envoyer leurs EXE à des joueurs. Les clés de laboratoire ne constituent pas une identité publique.

1. **Profil de test isolé.** Préparer une VM sans données personnelles et un utilisateur Windows standard absent du groupe Administrateurs. Refaire installation, activation, reprise, redémarrage et désinstallation. Tester un nom de profil accentué, des coupures réseau réelles et la reprise sans redémarrage. Vérifier les performances vidéo à froid, en particulier le premier ERROR_MEDIA_INVALID observé sur l’hôte, et traiter l’affichage simultané des deux raccourcis. Le mécanisme de retour exige que l’ancien runtime reste disponible.
2. **Jeu réel.** Un propriétaire de compte de test autorisé doit se connecter lui-même à Microsoft dans Prism, sur une machine graphique compatible et sans fichier hosts ni truststore de laboratoire. Ne jamais transmettre son mot de passe au support. Vérifier détection du profil, lancement Vanilla, instance officielle et modloaders employés, Java choisi par Prism, processus, RAM, sauvegarde puis réouverture après mise à jour. Aucun achat requis pour un compte équipé. Sans ce test, ne pas annoncer un parcours Jouer validé.
3. **Support et sécurité.** Tester sur copie isolée les erreurs MSI, verrouillage réel et manque de disque, puis la récupération. Le verrou durable après arrêt brutal peut nécessiter un diagnostic manuel. Confirmer les avis et droits tiers, la provenance des ressources et le support des systèmes ciblés. Ne couper aucune protection. Les essais d’alertes depuis un vrai lien de téléchargement sont en attente d’une autorisation de diffusion contrôlée.
4. **Décision de l’éditeur.** Désigner un responsable des clés. Créer puis sauvegarder l’identité Ed25519 hors ligne, approuver son empreinte et la clé publique du workflow. Aucun achat obligatoire pour Ed25519. Authenticode est facultatif et son tarif dépend du fournisseur. Une identité payante n’a pas été créée. Sans clé approuvée, la préparation Production reste bloquée.
5. **Version publique distincte.** Revoir les changements, autoriser séparément l’intégration Git, l’exécution distante et toute mise en ligne. Relire WINDOWS_RELEASE_RUNBOOK.md, reconstruire et tester les octets définitifs. Valider le site, la somme et le mécanisme de renouvellement avant expiration du manifeste. Aucun tag ou envoi automatique.


## Suite de la campagne privée

Voir [la recette privée 1.0.194](VALIDATION_AMIS_1.0.194.md) pour le dernier état. 169 tests Java réussis. Le menu Minecraft reste bloqué par OpenGL dans la VM et l’image native de test a été refusée sur l’hôte. VM laissée démarrée à la fin de ce nouvel essai, réglages inchangés.
