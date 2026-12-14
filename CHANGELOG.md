# Changelog — PR BOT

Toutes les modifications notables de ce projet sont documentées dans ce fichier.
Séquence de préversions : `b1` → `b2` → `b3` → `b4` → `b++` → `Stable` (uniquement après validation complète sur appareil réel).

## [0.1.0-b1] - 2026-12-14 (Préversion b1)
### Ajouté
- Analyse complète des 16 captures d'écran (`docs/SCREENSHOT_ANALYSIS.md`, `docs/UI_STATES.md`).
- Règles OCR/Accessibilité configurables dans `config/recognition_rules.json` et embarquées dans `app/src/main/assets/`.
- Moteur hybride (`HybridRecognitionEngine`, `VisualButtonAnalyzer`, `TextNormalizer`, `ProfileVerificationEngine`, `MlKitOcrEngine`).
- Machine à états (`BotStateMachine`) avec compteur `0/50`, pause obligatoire de 30 minutes, reprise après interruption et arrêt sûr.
- Application Android Compose (`Accueil`, `Activité`, `Historique`, `Diagnostic`, `Paramètres`), base locale Room, DataStore, `PrBotAccessibilityService`, `PrBotForegroundService` et `LocalDemoServer`.
- Version Web statique locale (`web/`) avec import JSON, testeur de règles OCR et page de démo contrôlée.
- Logo original (`assets/logo/`) et icône adaptative Android.
- Suites de tests unitaires, Robolectric et Node.js ainsi que workflows GitHub Actions (`android-build.yml`, `web-build.yml`, `release.yml`).

### Limites connues (b1)
- Non encore testé sur téléphone réel Google Pixel 4a 4G / Android 13 (tests exécutés en JVM/Robolectric uniquement).
- La signature de release GitHub utilise le keystore de test tant que les secrets persistants `ANDROID_KEYSTORE_BASE64` ne sont pas configurés.
