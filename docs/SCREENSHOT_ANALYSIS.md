# Analyse des Captures d'Écran — PR BOT

Ce document recense l'analyse exhaustive des 16 captures d'écran fournies (`pr.social/tasks`, profils Instagram cibles et aperçu HUD de contrôle). Toutes les règles de reconnaissance de PR BOT s'appuient sur ces observations réelles sans supposer de positions fixes.

---

## 1. Inventaire des captures et regroupement par écran

| # | Fichier source | Écran / État observé | Langue | Plateforme / Contexte |
|---|---|---|---|---|
| 1 | `Screenshot_20261215-013227_bc0e3d79.png` | Liste des tâches filtrée (`Type: Abonnements`, `Tri: Les mieux payées`) | FR | Brave (`pr.social/tasks`) |
| 2 | `Screenshot_20261215-013419_208e0ea3.png` | Liste des tâches (`Type: Tous`) avec bandeau supérieur **Tâche en cours** | FR | Brave (`pr.social/tasks`) |
| 3 | `1797284043727_2ea9d4f6.jpg` | Liste des tâches (`Commentaire`, `Commenter`, `Abonnement`) + HUD flottant `PR SOCIAL` | FR | Overlay + `pr.social/tasks` |
| 4 | `Screenshot_20261215-013231_4a78b29f.png` | Modale détail tâche disponible (`Commencer · $0.002` orange actif) | FR | Brave (`pr.social/tasks`) |
| 5 | `Screenshot_20261215-013317_bdb4517e.png` | Modale détail tâche (`Commencer · $0.002` gris/sombre atténué) | FR | Brave (`pr.social/tasks`) |
| 6 | `Screenshot_20261215-013346_e85e93f7.png` | Modale détail tâche en compte à rebours (`Commencer dans 2s`) | FR | Brave (`pr.social/tasks`) |
| 7 | `Screenshot_20261215-013235_58d00756.png` | Modale tâche indisponible (`Toutes les places sont prises` / `Tâche suivante →`) | FR | Brave (`pr.social/tasks`) |
| 8 | `Screenshot_20261215-013401_dfa7b5c6.png` | Modale tâche indisponible sur `@jonasbellachristine` (`Tâche suivante →`) | FR | Brave (`pr.social/tasks`) |
| 9 | `Screenshot_20261215-013240_c500377b.png` | Modale tâche `En cours` avec toast **`Tâche commencée`** | FR | Brave (`pr.social/tasks`) |
| 10 | `Screenshot_20261215-013307_ab50ec7d.png` | Modale tâche `En cours` prête à vérifier (`Vérifier mon abonnement` orange) | FR | Brave (`pr.social/tasks`) |
| 11 | `Screenshot_20261215-013309_3d6d0fe9.png` | Modale tâche `En cours` pendant vérification (`Vérification...` gris) | FR | Brave (`pr.social/tasks`) |
| 12 | `Screenshot_20261215-013337_aa9a733d.png` | Modale tâche `En cours` avec confirmation d'annulation (`Annuler cette tâche ?` / `Oui, annuler` / `Garder la tâche`) | FR | Brave (`pr.social/tasks`) |
| 13 | `Screenshot_20261215-014308_56b63a43.png` | Pause horaire atteinte (`Limite horaire atteinte: 50.` / `17 min` / `Une pause pour protéger vos comptes`) | FR | Brave (`pr.social/tasks`) |
| 14 | `Screenshot_20261215-013251_922f48f8.png` | Profil cible Instagram non suivi (`@camerndlaz`, bouton bleu **`S’abonner`**) | FR | Application Instagram |
| 15 | `Screenshot_20261215-013255_1a632532.png` | Profil cible Instagram déjà suivi (`@camerndlaz`, bouton gris **`Abonné ⌄`**) | FR | Application Instagram |
| 16 | `Screenshot_20261215-013305_bf998e33.png` | Sélecteur d'applications récentes Android (retour entre Instagram et Brave) | FR | Système Android |

---

## 2. Analyse détaillée par famille d'écrans

### A. Liste des tâches (`pr.social/tasks`)
- **En-tête persistant** : badge `PR`, titre `Tâches`, pilule solde (`$0.31`, `$0.40`, `$0.19`), icône statistiques orange, aide `?`, support chat.
- **Carte plateforme active** : icône Instagram, nom `Instagram`, compteur `56 tâches · @joh_nah_308` (ou `72 tâches`, `75 tâches`, `53 tâches`).
- **Filtres** : `Type` (`Tous` ou `Abonnements`) et `Tri` (`Les mieux payées`).
- **Bandeau optionnel de reprise** (capture `013419`) : fond brun-ambre, icône horloge, titre `Tâche en cours`, sous-titre `Abonnement sur Instagram · @a...`, bouton blanc `Continuer`.
- **Éléments de liste** :
  - Titre : `Abonnement sur Instagram` (ou `Commentaire sur Instagram`, `Commenter sur Instagram` en mode `Tous`).
  - Sous-titre : `@nom_utilisateur · places : N` (ex: `@sieanaaa.johnss · places : 300`).
  - Montant à droite : `$0.002`, `$0.0021`, `$0.0023`, `$0.0057`.
- **Navigation inférieure du site** : `Accueil`, `Tâches` (pilule orange active), `Mes tâches`, `Portefeuille`, `Plus`.

### B. Feuille modale de détail d'une tâche (`Bottom Sheet`)
Éléments communs :
- Poignée de modale, icône réseau, titre `Abonnement sur Instagram`, cible `@handle`, bouton de fermeture `×`.
- Grille à 3 colonnes : `RÉCOMPENSE` | `COMPTE` | `PLACES RESTANTES` (remplacé par `DÉBUT` + `Aujourd'hui HH:mm` une fois commencée).
- Carte étape 1 : `Ouvrez le profil et suivez-le`.
  - Avant démarrage : `"Le lien apparaît une fois la tâche commencée."`
  - En cours (coche verte) : champ lien `www.instagram.com...` + icône ouverture externe `↗` + icône copier.
- Carte étape 2 : `Confirmez votre abonnement` (`"Nous vérifions nous-mêmes. Aucune capture d'écran n'est nécessaire."`). Encadrée en orange lorsque la tâche est `En cours`.

**Variantes d'état du bouton principal et du pied de modale :**
1. **Disponible (`TASK_AVAILABLE`)** : bouton orange vif `#EA580C`/`#F97316` affichant `Commencer · $0.002`.
2. **Bouton atténué / initialisation** : bouton gris sombre affichant `Commencer · $0.002` (capture `013317`) ou compte à rebours `Commencer dans 2s` (capture `013346`). Ne pas cliquer tant que le bouton est désactivé ou en compte à rebours.
3. **Toutes les places prises (`TASK_UNAVAILABLE`)** : encart d'avertissement ambre `Toutes les places sont prises` / `Quelqu'un vient de prendre la dernière place.`, suivi du bouton orange `Tâche suivante →`.
4. **Tâche réservée / en cours (`TASK_IN_PROGRESS`)** : pilule `En cours` sous le titre, toast bref `Tâche commencée`, bouton orange `Vérifier mon abonnement`, et liens inférieurs `Annuler la tâche` / `Le lien ne fonctionne pas`.
5. **Vérification côté serveur (`ACTION_VERIFYING`)** : bouton gris sombre `Vérification...` (attente requise, ne pas recliquer).
6. **Confirmation d'annulation** : remplacement des liens inférieurs par `Annuler cette tâche ?`, `Oui, annuler`, `Garder la tâche`.

### C. Écran de pause horaire (`Limite horaire atteinte`)
- Titre de carte : `Instagram` / `Aucune tâche en ce moment`.
- Icône centrale : carré orange avec horloge blanche.
- Message principal : `Une pause pour protéger vos comptes`.
- Explication : `Les réseaux sociaux restreignent les comptes qui en font trop en une heure. Les tâches s'ouvrent par lots, et les suivantes s'ouvrent à la fin du minuteur.`
- Encadré compteur : `Abonnements · Instagram` | `Limite horaire atteinte: 50.` | minuteur jaune `17 min`.
- Suggestion de réseaux alternatifs verrouillés : `TikTok (206)`, `MAX (42)`, `Snapchat (12)`.

### D. Profil Instagram cible (Application native ou navigateur)
- **En-tête du profil** : flèche retour, nom d'utilisateur en gras (ex. `camerndlaz`), compteur `publications / abonnés / abonnements`, bio et lien éventuel.
- **Barre d'action principale du profil** (juste sous la bio, à gauche de `Envoyer un message`) :
  - **Non abonné** : bouton bleu `#3B5BFF`/`#4150F7` pleine largeur relative avec texte blanc `S’abonner` (variantes : `Suivre`, `Follow`, `Subscribe`).
  - **Déjà abonné** : bouton gris foncé `#262626` avec texte blanc `Abonné ⌄` (variantes : `Abonnée`, `Abonné(e)`, `Suivi(e)`, `Following`, `Followed`, `Subscribed`).
- **Attention critique (piège identifié sur captures 14 & 15)** : sous le bloc `Comptes à découvrir`, des cartes de suggestions affichent aussi des boutons bleus `S’abonner` (`nikingu_`, `lawjeffory`). Le moteur de reconnaissance **ne doit jamais** prendre un bouton d'une carte `Comptes à découvrir` pour le bouton principal du profil cible ! Il doit vérifier la position relative au-dessus de `Comptes à découvrir` / à côté de `Envoyer un message` et valider le `@handle` affiché dans l'en-tête.

---

## 3. Hypothèses explicites et paramètres configurables

Les éléments suivants ne sont pas directement visibles dans les captures et sont modélisés comme paramètres configurables dans l'application :
1. **Durée exacte du compte à rebours initial (`Commencer dans Ns`)** : observé à `2s`, configurable via délai d'attente de stabilisation (défaut `2500 ms` à `5000 ms` max).
2. **Délai de vérification serveur (`Vérification...`)** : durée non affichée, timeout configurable (défaut `15000 ms`).
3. **Comportement après `Limite horaire atteinte: 50.`** : le minuteur observé indique `17 min` restantes ; le plafond par défaut de PR BOT est configuré à **50 tâches confirmées** suivi d'une pause configurable de **30 minutes** (modifiable dans Paramètres).
4. **URL complète Instagram** : tronquée visuellement (`www.instagram.com...`), le moteur extrait le `@handle` depuis l'en-tête de la tâche ou le presse-papiers si l'utilisateur copie le lien, et vérifie la correspondance sur le profil ouvert.
5. **Mode d'exécution sur plateformes tierces** : conformément aux règles de sécurité, le mode par défaut sur domaines tiers (`pr.social`, `instagram.com`) requiert une confirmation humaine avant clic ; le mode entièrement automatique est réservé au site de démonstration local ou aux environnements autorisés.
