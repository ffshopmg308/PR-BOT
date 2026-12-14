# Guide d'Installation et de Configuration — PR BOT

## 1. Installation de l'APK sur Android

1. Téléchargez l'APK correspondant à la dernière préversion (`PRBot-<version>.apk`) depuis l'onglet **Releases** de GitHub.
2. Activez l'installation depuis cette source dans les paramètres Android si nécessaire.
3. Installez l'application puis ouvrez **PR Bot**.
4. Dans l'onglet **Accueil** ou **Diagnostic**, appuyez sur **Activer** pour ouvrir les *Paramètres d'accessibilité Android* et autoriser **PR Bot** (optionnel pour tester le simulateur et la démo locale).
5. Sous Android 13+, acceptez la notification de service lorsque vous lancez une session afin d'afficher la progression `0/50` et le bouton d'arrêt rapide.

## 2. Mise à jour sans désinstallation (Signature persistante)

Pour que les APK publiées par GitHub Actions puissent être installées en mise à jour directe par-dessus la version précédente :
1. Générez ou utilisez votre keystore local (`.jks` / `.keystore`) — **ne le committez jamais dans Git**.
2. Encodez le keystore en Base64 :
   ```bash
   base64 -w 0 mon-keystore.jks
   ```
3. Ajoutez les 4 secrets suivants dans **GitHub → Settings → Secrets and variables → Actions** :
   - `ANDROID_KEYSTORE_BASE64`
   - `ANDROID_STORE_PASSWORD`
   - `ANDROID_KEY_ALIAS`
   - `ANDROID_KEY_PASSWORD`

> **Attention :** Si ces secrets ne sont pas définis, le workflow génère une **APK de test** signée avec le keystore de débogage temporaire/CI. La mise à jour sans désinstallation n'est garantie qu'avec un keystore persistant configuré.

## 3. Compilation locale (Développeurs)

```bash
# Tests unitaires et Robolectric
./gradlew :app:testDebugUnitTest

# APK Debug & Release
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease

# Interface Web
cd web && npm run lint && npm test && npm run build
```
