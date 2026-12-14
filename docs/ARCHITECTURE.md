# Architecture Technique — PR BOT

## 1. Vue d'ensemble modulaire

PR BOT adopte une architecture MVVM modulaire à responsabilités strictes :

- **`domain/model/`** : états machine (`BotState`), commandes (`BotCommand`), modèles de reconnaissance (`ScreenSnapshot`, `RecognitionMatch`, `VisualButtonCandidate`).
- **`engine/recognition/`** :
  - `TextNormalizer` : normalisation Unicode NFD, unification des apostrophes, tolérance de troncature et séparation stricte (`Follow` ≠ `Following`, `S’abonner` ≠ `Abonné`).
  - `RuleRepository` : chargement de `recognition_rules.json`.
  - `VisualButtonAnalyzer` : classification de forme, couleur indicative et exclusion de `Comptes à découvrir`.
  - `HybridRecognitionEngine` : fusion multi-signaux + journalisation explicative.
  - `ProfileVerificationEngine` : vérification du `@handle`, détection de pages indisponibles et anti-doublon local.
- **`engine/ocr/`** : `MlKitOcrEngine` (Play Services ML Kit Text Recognition Latin) avec cache perceptuel sur trame inchangée et mise à l'échelle dynamique.
- **`engine/statemachine/`** : `BotStateMachine` garantissant l'invariant *clic envoyé ≠ tâche confirmée* et les limites `50 tâches / 30 min`.
- **`engine/performance/`** : `DeviceTelemetryMonitor` mesurant RAM, batterie, statut thermique (API 29+ avec fallback), réseau et latence OCR pour ajuster la cadence.
- **`engine/browser/`** : `BrowserManager` (découverte sans `QUERY_ALL_PACKAGES` via `<queries>`) et `LocalDemoServer` (serveur loopback `127.0.0.1`).
- **`data/`** : Room (`task_history`, `verification_records`, `bot_logs`), DataStore (`SettingsRepository`) et `LogSanitizer`.
- **`service/`** : `PrBotAccessibilityService`, `PrBotForegroundService` (`dataSync`) et `BotCoordinator`.
- **`ui/`** : Compose Material 3 adaptatif (`NavigationBar` sur mobile, `NavigationRail` sur grands écrans).
- **`web/`** : interface web locale autonome sans serveur backend obligatoire.
