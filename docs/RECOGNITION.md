# Moteur de Reconnaissance Hybride — PR BOT

## 1. Pipeline multi-signaux

Le moteur (`HybridRecognitionEngine`) ne dépend jamais d'une seule coordonnée fixe ni de la seule couleur d'un bouton :

1. **Accessibilité Android** : extrait texte, `contentDescription`, `viewIdResourceName`, état `isEnabled`/`isClickable`, visibilité, limites (`Rect`) et texte des ancêtres.
2. **OCR ML Kit (FR + EN)** : analyse uniquement si l'écran a changé (empreinte perceptuelle 12×12) et si l'intervalle adaptatif est respecté.
3. **Analyse visuelle (`VisualButtonAnalyzer`)** : classe la forme (`PILL`, `WIDE_PILL`, `ROUNDED_RECT`, `BADGE`), la tonalité couleur (`ORANGE_PRIMARY`, `BLUE_ACTION`, `DARK_MUTED_OR_DONE`, `AMBER_WARNING`, `RED_DANGER`) et marque tout élément situé dans `Comptes à découvrir` / `Suggested for you` comme exclu.
4. **Fusion + Contexte** : combine les scores avec le domaine courant et l'état précédent de `BotStateMachine`, puis journalise l'explication complète.

## 2. Prévention des faux positifs

- **Normalisation (`TextNormalizer`)** : suppression des accents NFD, unification des apostrophes (`’` → `'`), suppression des flèches/icônes (`⌄`, `→`), gestion de la troncature (`...`).
- **Distinction lexicale stricte** :
  - `Follow` ≠ `Following` / `Followed`
  - `Suivre` ≠ `Suivi(e)`
  - `S’abonner` ≠ `Abonné(e)` / `Abonnés`
- **Bouton désactivé / compte à rebours** : `Commencer dans 2s` ou `Commencer · $0.002` atténué en gris sombre force l'état `PAGE_LOADING` (aucun clic).
- **Seuil de confiance configurable** (défaut `72%`) : en dessous du seuil, l'état bascule vers `ACTION_REQUIRES_CONFIRMATION`.
