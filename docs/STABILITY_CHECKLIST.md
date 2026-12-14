# Checklist de Stabilité — PR BOT

> **Règle d'honnêteté :** Le projet ne passe à **Stable** qu'après exécution des tests essentiels sur appareil Android réel (Pixel 4a 4G / Android 13). La seule compilation Gradle ne suffit pas.

## État de la préversion `0.1.0-b1`

- [x] Le repository contient tout le code source Android, Web, règles et documentation.
- [x] Le README explique l'installation et l'utilisation en français.
- [x] Le logo est exporté (`assets/logo/`) et intégré aux icônes adaptatives Android.
- [x] L'APK compile en Debug & Release (vérifié dans l'environnement CI/conteneur).
- [x] Les tests unitaires JVM & Robolectric passent.
- [x] La version Web passe lint, tests Node et build statique.
- [x] Les règles OCR sont documentées dans `config/recognition_rules.json` et `docs/RECOGNITION.md`.
- [x] Les variantes de boutons, tailles, couleurs et zones exclues sont testées.
- [x] Les transitions de tâches, compteur `0/50`, pause `30 min` et reprise après interruption sont testés.
- [x] Le système distingue clic envoyé et action confirmée.
- [x] Les erreurs, domaines inconnus et écrans de sécurité déclenchent un arrêt sûr.
- [x] Les workflows de releases uniques (`b1`, `b2`, `b3`, `b4`, `b++`) sont configurés sans écraser les précédentes.
- [x] La signature persistante par Secrets GitHub est documentée (`docs/INSTALLATION.md`).
- [x] Les tests sur appareil réel sont explicitement distingués des tests CI/Robolectric.
- [ ] **Validation sur appareil physique (Google Pixel 4a 4G / Android 13)** : test Accessibilité + ML Kit réel en conditions réseau mobiles.
- [ ] **Passage à Stable** : bloqué tant que la validation sur appareil réel ci-dessus n'est pas cochée.
