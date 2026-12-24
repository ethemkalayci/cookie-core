# Cookie Core — maintenance de la distribution Microsoft Store

Appliquer AGENTS.md et docs/STORE_MSIX_MIGRATION.md. La distribution du programme est désormais MSIX ; ne pas réintroduire l’ancien updater GitHub, le superviseur Bootstrap, les ZIP d’installation ou Ed25519.

Lire docs/PROJECT_MAP.md, docs/CODEX_PROGRESS.md, docs/STORE_TEST_MATRIX.md et docs/STORE_RELEASE_RUNBOOK.md. Préserver JavaFX, thèmes, intro/fallback, Prism officiel, authentification Microsoft, instances, Vanilla, mises à jour des modpacks et données utilisateur.

Session autorisée exclusivement locale : ne pas utiliser GitHub, réseau distant, gh, push/pull/fetch, commit, changement de branche ou reset. Ne pas effacer les modifications préexistantes. Le propriétaire décide de la revue, du commit, du push et de la soumission Store.

Les builds utilisent packageMsix / packageWindowsAppImage, et non packageWindows. Les outils et l’identité réelle sont dans tools/store/. Les tests JavaFX de runtime sont séparés de la preuve d’installation MSIX et de la certification Store. Ne jamais transformer BLOCKED/NOT RUN en PASS.