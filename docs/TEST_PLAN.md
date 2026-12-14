# Plan de Test — PR BOT

## 1. Tests unitaires JVM & Robolectric (`app/src/test/`)

- **Normalisation & anti-confusion** (`TextRecognitionAndRulesTest`) :
  - Accents, apostrophes typographiques (`’`), espaces multiples, libellés tronqués (`...`).
  - Séparation `Follow` / `Following`, `Suivre` / `Suivi(e)`, `S’abonner` / `Abonné(e)`.
  - Boutons de taille et couleur variables, éléments OCR absents de l'arbre d'accessibilité.
  - Exclusion stricte des boutons dans `Comptes à découvrir`.
  - Détection CAPTCHA/sécurité et bouton désactivé `Commencer dans 2s`.
- **Machine à états & profils** (`StateMachineAndVerificationTest`) :
  - Invariant *clic envoyé ≠ tâche comptée*.
  - Plafond `0/50` → pause `30 min` → blocage reprise anticipée → reprise après échéance.
  - Reset de session sur `STOP` tout en conservant l'historique permanent.
  - Reprise après interruption inattendue.
  - Timeouts, retries, doublons et profils indisponibles.
  - Assainissement des logs (`LogSanitizer`).
- **UI Compose & Serveur Démo Local** (`ExampleRobolectricTest`) :
  - Vérification du nom `PR Bot`, navigation entre écrans et réponses HTTP de `LocalDemoServer`.

## 2. Tests Web (`web/tests/web.test.mjs`)

- Exécutés via `node --test` : normalisation, distinction lexicale et évaluation de `config/recognition_rules.json`.

## 3. Tests sur appareil réel (à exécuter manuellement hors CI)

- Google Pixel 4a 4G / Android 13 (et appareil Android 8.0–15) : activation manuelle du service d'accessibilité, test ML Kit sur captures réelles avec Brave/Chrome/Firefox, mesure réelle batterie/RAM/thermique.
