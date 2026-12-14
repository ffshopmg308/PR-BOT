# PR BOT — Interface Web de Supervision

Interface web locale sans serveur obligatoire pour :
- Importer et visualiser un export JSON généré depuis l'application Android PR Bot (état de session `0/50`, statistiques, historique et journaux).
- Consulter et éditer les règles configurables `config/recognition_rules.json` puis télécharger le fichier mis à jour.
- Tester en direct le normaliseur lexical (FR/EN, accents, apostrophes, distinction `S'abonner` vs `Abonné(e)`, `Follow` vs `Following`).
- Accéder aux notes de versions / téléchargements APK et à la documentation complète.
- Ouvrir la page de démonstration locale contrôlée (`demo/index.html`).

> **Transparence sécurité :** Cette interface fonctionne en mode local (lecture d'exports JSON et configuration hors ligne). Elle ne prétend pas piloter le téléphone à distance.

## Commandes

```bash
cd web
npm run lint
npm test
npm run build
```

Le build génère le dossier statique `web/dist/` prêt à être hébergé (GitHub Pages ou navigateur local).
