# Parcours des Tâches & Machine à États — PR BOT

## 1. Machine à états (`BotState`)

States gérés : `IDLE`, `APP_OPENING`, `BROWSER_OPENING`, `PAGE_LOADING`, `LOGIN_REQUIRED`, `TASK_LIST`, `TASK_DETAILS`, `TASK_AVAILABLE`, `TASK_RESERVED`, `TASK_IN_PROGRESS`, `ACTION_REQUIRES_CONFIRMATION`, `ACTION_EXECUTED`, `ACTION_VERIFYING`, `ACTION_CONFIRMED`, `TASK_COMPLETED`, `TASK_ALREADY_DONE`, `TASK_EXPIRED`, `TASK_UNAVAILABLE`, `NAVIGATION_ERROR`, `NETWORK_ERROR`, `CAPTCHA_OR_SECURITY_CHECK`, `SESSION_EXPIRED`, `PAUSED`, `STOPPED`, `RECOVERY`.

## 2. Parcours nominal observé

1. `IDLE` → `BROWSER_OPENING` → `PAGE_LOADING` → `TASK_LIST` (`pr.social/tasks`).
2. Ouverture d'une fiche (`TASK_DETAILS`) :
   - Si `Commencer dans 2s` ou bouton gris → attente bornée (`PAGE_LOADING`).
   - Si `Toutes les places sont prises` → `TASK_UNAVAILABLE` → bouton `Tâche suivante →`.
   - Si `Commencer · $0.002` actif → `TASK_AVAILABLE` (validation humaine requise sur domaine tiers).
3. Tâche réservée (`TASK_IN_PROGRESS` avec badge `En cours` et lien `www.instagram.com...`) :
   - Vérification du profil cible (`ProfileVerificationEngine`) :
     - Si `Abonné ⌄` / `Following` ou déjà dans Room → `TASK_ALREADY_DONE` (retour vérification sans doublon).
     - Si `S’abonner` / `Follow` → `ACTION_REQUIRES_CONFIRMATION` (confirmation utilisateur).
4. Retour navigateur → `Vérifier mon abonnement` → `ACTION_VERIFYING` (`Vérification...`) → confirmation visible → `TASK_COMPLETED`.
5. **Compteur `0/50` et pause de 30 min** :
   - Seul `confirmTaskCompleted()` incrémente le compteur.
   - À `50/50` (ou si le site affiche `Limite horaire atteinte: 50.`), passage forcé en `PAUSED` pour 30 minutes (impossible de reprendre avant la fin du minuteur ; `Arrêter` reste toujours disponible).
   - En mode **Session**, `STOP` remet le compteur de session à `0/50` tout en préservant l'historique permanent.
