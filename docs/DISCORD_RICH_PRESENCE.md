# Discord Rich Presence

Activée dès l'ouverture de Cookie Core, sans connexion ni réglage. Application Discord `1585643192496300065` (identifiant public, aucun secret).

## Solution

Protocole RPC local de Discord, par le canal nommé Windows `\\.\pipe\discord-ipc-0` à `9`. Le client tient dans `discord/DiscordIpc.java`, sans dépendance ni bibliothèque native.

| Solution | Décision |
|---|---|
| Discord Social SDK | Écarté : bibliothèque native C++ à lier et à distribuer, sans intérêt pour une simple présence. |
| Bibliothèques Java IPC | Écartées : une dépendance tierce pour deux messages JSON, que Gson et le JDK savent déjà traiter. |
| IPC direct | Retenu : images, chronomètre et bouton pris en charge. |

Risque : Discord peut faire évoluer ce protocole local. En cas d'échec, la présence disparaît et le launcher continue normalement.

## Fonctionnement

- `DiscordPresenceState` : choix de l'activité. Jeu en cours, puis démarrage, puis installation ou mise à jour, puis navigation. Avec plusieurs jeux, le dernier démarré est affiché.
- `DiscordPublisher` : un seul thread d'arrière-plan. Pas de doublon, une mise à jour toutes les 4 secondes au plus, nouvelles tentatives après 3, 5, 10, 20 puis 30 secondes.
- `MinecraftSessionTracker` et `WindowsGameProbe` : suivi du processus Java du jeu, reconnu par l'identifiant d'instance dans sa ligne de commande. Prism ouvert ne suffit pas. Le chronomètre part du démarrage de ce processus. PowerShell renvoie uniquement le numéro du processus et l'identifiant de l'instance, jamais la ligne de commande.
- Lancement abandonné si Prism est fermé, ou après 10 minutes sans jeu.
- Un crash est distingué d'une fermeture dans le journal technique (`crash-reports`, `hs_err_pid`). Discord revient au launcher dans les deux cas.

## Fermer Cookie Core pendant une partie

L'interface se ferme et libère ses verrous, puis le processus attend la fin du jeu avant de s'arrêter (`DiscordPresenceService.finish`). Aucun service Windows ni second processus. Uniquement si le joueur ferme lui-même la fenêtre : une mise à jour ou un déplacement du launcher attend l'arrêt du processus et n'est jamais retardé. Rouvrir Cookie Core écrit son numéro de processus dans `discord-presence.owner` ; l'ancien processus s'arrête alors et le nouveau reprend la partie avec son chronomètre.

## Ajouter l'image d'un modpack

1. Discord Developer Portal, application Cookie Core, Rich Presence, Art Assets : importer l'image et noter la clé affichée après enregistrement.
2. Cookie Core Admin, Modpacks, Modifier : remplir **Image Discord Rich Presence** avec cette clé.
3. Enregistrer le brouillon, puis publier.

Aucune compilation. Sans clé, le launcher (dès la 1.0.202) essaie l'image qui porte le nom du modpack. Une clé invalide ou une image inconnue de Discord donne le logo `cookies_core`. Discord garde sa liste d'images en mémoire : redémarrer Discord si une nouvelle image n'apparaît pas.

Discord a enregistré l'image « goose world » sous la clé `goose-world`. Le launcher convertit les majuscules et les espaces de la même façon : les deux écritures fonctionnent.

## Limites

- La présence conservée après la fermeture demande que Discord soit connecté à ce moment-là. Sinon, Cookie Core s'arrête tout de suite.
- Pendant ce suivi, un processus CookieCore reste visible dans le Gestionnaire des tâches. Fermer Minecraft avant de désinstaller Cookie Core.
- Discord peut masquer le bouton sur le profil de son propriétaire. À vérifier depuis un autre compte.
- Un mod Discord inclus dans un modpack publie sa propre activité, sous sa propre application. Les deux coexistent et Discord choisit l'ordre. Aucun mod n'est retiré.
- Un jeu qui s'arrête moins de 2 secondes après son démarrage peut ne pas être vu. « Démarrage » reste alors affiché jusqu'à la fermeture de Prism ou 10 minutes.
- La création et l'import d'une instance personnelle n'affichent pas d'activité d'installation.
