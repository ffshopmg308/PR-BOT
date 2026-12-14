# Confidentialité, Sécurité & Conformité — PR BOT

## 1. Principes de sécurité appliqués

- **Validation humaine sur plateformes tierces** : le mode par défaut (`ASSISTED_CONFIRMATION`) exige une confirmation utilisateur explicite avant toute interaction sur un domaine tiers. Le mode automatique (`AUTHORIZED_AUTO`) est réservé aux sites possédés ou au serveur de démonstration local (`127.0.0.1` / `localhost`).
- **Arrêts sûrs obligatoires** : arrêt immédiat en cas de CAPTCHA, demande de connexion, session expirée, domaine non reconnu, profil ambigu ou confiance OCR insuffisante.
- **Aucune collecte de secrets** : aucun mot de passe, cookie ou jeton n'est collecté. `LogSanitizer` masque automatiquement les motifs sensibles (`password`, `token`, `bearer`, `secret`, `cookie`) avant écriture dans Room ou export JSON.
- **Permissions minimales** :
  - Pas de `QUERY_ALL_PACKAGES` : découverte des navigateurs via `<queries>` (`ACTION_VIEW` HTTPS/HTTP).
  - Pas de `SYSTEM_ALERT_WINDOW` : contrôle rapide via notification `ForegroundService` (`dataSync`) et interface Compose.
  - Pas de root, ADB, injection ni contournement de CAPTCHA ou de limites de plateforme.
- **Interface Web locale** : aucune commande à distance non authentifiée vers le téléphone ; fonctionne hors ligne sur exports JSON.
