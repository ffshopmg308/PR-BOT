# PR BOT — Assistant Automatisé de Tâches (Android & Web)

![PR BOT Preview](assets/logo/preview.png)

**PR BOT** est une application Android native en Kotlin (Jetpack Compose) accompagnée d'une console web locale de supervision. Elle analyse l'écran à l'aide d'un moteur hybride (**Accessibilité Android + OCR ML Kit FR/EN + analyse visuelle**) piloté par une **machine à états stricte**, afin d'identifier les pages de tâches, vérifier les profils sans doublon et guider ou exécuter les actions autorisées en toute sécurité.

> **Statut actuel :** Préversion `0.1.0-b1` (non encore déclarée Stable — tests sur appareil réel Pixel 4a 4G / Android 13 à finaliser).

---

## Fonctionnalités principales

- **Reconnaissance hybride multi-signaux (`config/recognition_rules.json`)** :
  - Arbre d'accessibilité Android (`PrBotAccessibilityService`).
  - OCR hors-ligne/léger via Google Play Services ML Kit Text Recognition (français & anglais).
  - Détection visuelle (forme, couleur indicative, état activé/désactivé, filtrage de la zone `Comptes à découvrir`).
  - Raisonnement journalisé expliquant pourquoi chaque élément et action ont été retenus.
- **Machine à états déterministe (`BotStateMachine`)** :
  - Gestion de 25 états (`IDLE`, `TASK_LIST`, `TASK_AVAILABLE`, `TASK_IN_PROGRESS`, `ACTION_VERIFYING`, `TASK_COMPLETED`, `TASK_UNAVAILABLE`, `PAUSED`, `RECOVERY`, etc.).
  - Un clic envoyé n'est **jamais** compté comme tâche terminée sans preuve de transition.
  - Compteur de session `0/50` avec pause automatique de **30 minutes** au plafond, mode Session (remise à zéro à l'arrêt) ou Persistant, et détection d'interruption inattendue.
- **Sécurité & conformité** :
  - Par défaut, le mode **Assisté (`ASSISTED_CONFIRMATION`)** exige une validation humaine avant toute interaction sur plateforme tierce.
  - Le mode **Automatique (`AUTHORIZED_AUTO`)** est réservé aux sites autorisés / site de démonstration local (`127.0.0.1`).
  - Arrêt sûr automatique sur CAPTCHA, session expirée, domaine inconnu ou profil ambigu.
  - Aucun mot de passe ni jeton enregistré dans les journaux (`LogSanitizer`).
- **Taille APK optimisée** :
  - Client léger Play Services ML Kit (sans modèle OCR embarqué volumineux).
  - Dépendances inutilisées désactivées et R8 + suppression des ressources activés en Release.
- **Console Web locale (`web/`) & Site de Démonstration (`LocalDemoServer`)** :
  - Import d'exports JSON Android, testeur interactif des règles OCR, édition de `recognition_rules.json` et page de test locale contrôlée.

---

## Arborescence du dépôt

```text
PR-BOT/
├── app/                     # Application Android Kotlin + Compose + Tests
├── assets/logo/             # Logo PR BOT (PNG, SVG, icône 512px, preview)
├── config/                  # Règles OCR configurables (recognition_rules.json)
├── docs/                    # Analyse des captures, architecture, sécurité, tests, stabilité
├── web/                     # Interface web locale & site de démonstration
└── .github/workflows/       # CI Android, CI Web, Releases uniques b1..b++
```

---

## Démarrage rapide

### Compiler et tester l'application Android
```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

### Tester et compiler la version Web
```bash
cd web
npm run lint
npm test
npm run build
```

Consultez [docs/INSTALLATION.md](docs/INSTALLATION.md) pour la configuration de la signature persistante, de l'accessibilité Android et des secrets GitHub Actions.
