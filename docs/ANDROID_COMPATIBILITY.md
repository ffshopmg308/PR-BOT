# Compatibilité Android — PR BOT

## 1. Configuration SDK & Outils

| Paramètre | Valeur actuelle | Justification |
|---|---|---|
| `minSdk` | `24` (Android 7.0) | Couvre largement la cible Android 8.0+ (API 26+) et les appareils modestes |
| `targetSdk` | `36` | Conforme aux dernières exigences Android |
| `compileSdk` | `36` (minor 1) | Support complet des API modernes |
| Kotlin | `2.4.21` / Compose BOM `2024.09.00` | Aligné avec AGP `9.1.1` |
| OCR | `play-services-mlkit-text-recognition:19.0.1` | Empreinte APK minimale (modèle géré par Google Play Services) |

## 2. Limitations documentées par version Android

| Version Android | Comportement / API | Fallback implémenté |
|---|---|---|
| **Android 8.0 – 9 (API 26–28)** | `PowerManager.getCurrentThermalStatus()` absent ; `AccessibilityService.takeScreenshot()` absent | Température lue via `BatteryManager.EXTRA_TEMPERATURE` ; analyse basée sur l'arbre d'accessibilité |
| **Android 10 (API 29)** | `getCurrentThermalStatus()` disponible ; `takeScreenshot()` encore absent | Surveillance thermique active ; OCR via captures fournies ou arbre d'accessibilité |
| **Android 11+ (API 30+)** | `AccessibilityService.takeScreenshot()` disponible | Capture d'écran asynchrone limitée par `DeviceTelemetryMonitor` + cache perceptuel |
| **Android 13+ (API 33+)** | Permission runtime `POST_NOTIFICATIONS` requise | Demandée au démarrage de session ; le service fonctionne même si refusée |

## 3. Cible prioritaire & honnêteté de test

- **Appareil prioritaire ciblé :** Google Pixel 4a 4G sous Android 13 et appareils à mémoire modeste (mode **Économie** et baisse automatique d'échelle si RAM libre < 350 Mo ou température élevée).
- **État actuel des vérifications :** Compilé et testé sous JVM/Robolectric (`sdk = 36`) ; **aucun test sur appareil physique Pixel 4a 4G ni Android 8.0 réel n'a encore été exécuté dans ce conteneur sans émulateur ADB**.
