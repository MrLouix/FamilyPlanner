# État d'avancement du code — FamilyPlanner

Date : 2026-10-06, mis à jour le 2026-10-07 après la campagne 1 · Commit de référence : `d7cae57`
· Spécification de référence : [FamilyPlanner_v3.md](FamilyPlanner_v3.md)

## Méthode

- Lecture complète des couches données, auth, DI, navigation et des ViewModels ; lecture
  partielle des écrans.
- Build (`assembleDebug`), tests unitaires et lint exécutés.
- Première campagne d'exécution le 2026-10-07, sur émulateur et smartphone : voir
  [SUIVI_VERIFICATION.md](SUIVI_VERIFICATION.md). Chaque défaut a un indice de certitude :
  - **Confirmé** / **Infirmé** : observé à l'exécution.
  - **Certain** : le comportement se lit directement dans le code.
  - **Probable** : il dépend d'une réponse de l'API Google, à confirmer à l'exécution (voir
    [PLAN_VERIFICATION.md](PLAN_VERIFICATION.md), étape 3).

Sauf mention contraire, les chemins sont relatifs à `app/src/main/java/com/familyplanner/`.

## En bref

1. **Le projet compile.** Côté admin, créer une famille et ajouter un membre fonctionnent
   (observé). **Aucun autre parcours ne fonctionne de bout en bout.**
2. L'interface est largement ébauchée : assistant en 6 étapes, vue mensuelle, 5 écrans d'admin.
   La logique métier suit l'**ancienne spécification**, pas la v3.
3. **5 défauts bloquants**, dont :
   - chaque utilisateur est pris pour l'admin d'une nouvelle famille (B02 à B04, observé) ;
   - taper sur un jour ne fait rien (B05, observé).

   Les écritures dans Google fonctionnent : B01 est infirmé.
4. Les écrans de détail et d'édition d'un événement existent mais ne sont jamais affichés (code
   mort). Le récapitulatif sur 7 jours est un écran vide.
5. Un seul fichier de tests (grille mensuelle). La lint échoue (2 erreurs dans le code).

## Chiffres

| Indicateur | Valeur |
|---|---|
| Fichiers Kotlin | 33 (≈ 11 600 lignes, dont beaucoup de KDoc) |
| Tests unitaires / instrumentés | 3 / 0 (`BuildCalendarDaysTest`) |
| Avertissements de compilation | 8 (dépréciations) |
| Lint | 2 erreurs dans le code + 1 dans `local.properties` (corrigée), 17 avertissements |
| Fonctionnalités de la spec v3 implémentées conformément | Aucune entièrement (voir plus bas) |

Erreurs de lint dans le code :
- `GoogleAuthUtil.invalidateToken` exige `MANAGE_ACCOUNTS` (`data/repository/AuthService.kt:130`).
- Lecture non observable de la locale dans un composable
  (`ui/admin/HolidayManagementScreen.kt:366`).

## État par module

Légende : 🟢 utilisable · 🟠 partiel ou défectueux · 🔴 bloquant · ⚪ vide · ⚫ code mort

| Module | Fichiers | État | Commentaire | Défauts |
|---|---|---|---|---|
| Build | Gradle, wrapper, catalogue | 🟢 | AGP 9.4.1, Kotlin 2.4.20, compile | – |
| DI / token | `di/*` | 🟢 | Le token est conservé dans un holder singleton et injecté à chaque requête. Bon principe, à garder. | B26 |
| Modèles | `data/model/Models.kt` | 🟠 | Modèle de l'ancienne spec (`ACL_RULE`, catégories, `calendarId` UUID, `createdBy`) | v3 |
| Repository Calendar | `data/repository/GoogleCalendarRepositoryImpl.kt` | 🟠 | Lecture, écriture et suppression d'événements, agendas et ACL ; nouvelles tentatives sur 401/429 | B01, B12, B14, B19, B20, B27 |
| Repository Config | `data/repository/ConfigRepositoryImpl.kt` | 🔴 | Config stockée en JSON dans un seul champ ; agenda retrouvé par son nom | B01, B03, B07, B08 |
| Cache | `data/cache/LocalCacheManager.kt` | 🟠 | Bien écrit, mais le repli hors ligne ne marche jamais | B10 |
| Auth | `data/repository/AuthService.kt`, `ui/auth/*` | 🔴 | Credential Manager + `GoogleAuthUtil` ; consentement Calendar géré | B02, B09, B23, B28 |
| Navigation | `navigation/*`, `MainActivity.kt` | 🟠 | Graphe complet, mais aucune session utilisateur après la connexion | B05, B21 |
| Assistant de configuration | `ui/admin/SetupWizard*` | 🟠 | Interface des 6 étapes complète ; fonctionne de bout en bout (observé), mais non reprenable | B04, B13 |
| Vue mensuelle | `ui/calendar/*` | 🟠 | Grille, navigation entre mois, sélection multiple visuelle ; **lecture seule** | B05, B06, B11, B16, B17, B18, B22, B25 |
| Détail / édition d'un événement | `ui/event/*` (4 fichiers, ≈ 1 700 lignes) | ⚫ | Jamais appelés. Remplacés par la feuille du jour dans la v3. | B05, B15 |
| Récapitulatif 7 jours | `ui/summary/WeekSummaryScreen.kt` | ⚪ | Écran « Fonctionnalité à venir », inaccessible | B24 |
| Administration | `ui/admin/Admin*`, `*ManagementScreen.kt` | 🟠 | Membres, calendriers, types, jours fériés : interface complète, dépend de la config ; recharge la config à chaque écran | B04, B07, B21 |
| Thème | `ui/theme/*` | 🟢 | Material 3 clair et sombre, dimensions centralisées | – |
| Tests | `app/src/test/` | 🟠 | 3 tests de `buildCalendarDays` | – |

## Parcours utilisateur

Ce tableau décrit le résultat attendu à l'exécution, déduit de la lecture du code.

| Parcours | Résultat attendu avec le code actuel | Défauts |
|---|---|---|
| Lancer l'app | Écran de connexion à chaque lancement (pas de connexion silencieuse) | B23 |
| 1ʳᵉ connexion, futur admin | Consentement Calendar, puis l'assistant s'ouvre (par chance, voir B02) | B02 |
| Assistant, étape 2 | Agendas, admin et types créés sans erreur (observé). « Réessayer » recrée des agendas en double. | B13 |
| Membre invité qui se connecte | Traité comme un premier lancement : il **devient admin d'une nouvelle famille** (observé) | B02, B03, B04 |
| Admin qui revient | Arrive sur la vue mensuelle avec un utilisateur factice (UUID aléatoire) (observé) | B02, B21 |
| Consulter un mois | Fonctionne si l'utilisateur a accès à **tous** les calendriers ; sinon écran d'erreur | B06 |
| Changer de mois rapidement | La grille peut afficher un autre mois que le titre | B16 |
| Saisir, modifier ou effacer un jour | **Impossible** : le tap ne fait rien (observé) | B05 |
| Multi-sélection | Sélection visuelle seulement ; « Valider » ne fait rien (observé). Mode activé par le bouton « + », sans indication visuelle. | B25 |
| Récapitulatif 7 jours | Inaccessible (stub) | B24 |
| Admin : ajouter un membre | Ajout réussi et e-mail de partage envoyé (observé). Le membre n'a pas accès à la config. | B04, B07 |
| Admin : types et jours fériés | `userId` vaut « current » | B21 |
| Hors ligne | Écran d'erreur (le cache de config n'est jamais écrit) | B10 |
| Après environ 1 h d'utilisation | Échec probable des appels de config ; pas de déconnexion possible pour se reconnecter | B08, B09, B23 |

## Couverture de la spécification v3

| Section v3 | État |
|---|---|
| §4.1 Config : une clé par champ, marqueur, `META` | ❌ JSON dans un seul champ, agenda retrouvé par son nom |
| §4.2 ID déterministe, `saveDay`, règles de lecture | ❌ |
| §4.3 Fériés publics Google + congés collectifs | 🟠 Saisie manuelle de jours fériés d'un seul jour |
| §6 Droits = partages Google | ❌ `ACL_RULE` dans la config, aucun droit appliqué dans l'interface |
| §7 Auth : `AuthorizationClient`, connexion silencieuse | 🟠 `GoogleAuthUtil` ; pas de connexion silencieuse |
| §8 Créer / Rejoindre, assistant reprenable | ❌ `isFirstLaunch()` par nom d'agenda |
| §9.1 Vue mensuelle | 🟠 Grille et navigation ; pas de repères par calendrier, de filtre ni de jours fériés |
| §9.2 Feuille du jour | ❌ (ancien détail et ancienne édition, non branchés) |
| §9.3 Multi-sélection | 🟠 Sélection visuelle uniquement |
| §9.4 Récapitulatif 7 jours | ❌ Stub |
| §9.5 Administration | 🟠 Interface présente, ancien modèle de données |
| §10–11 Rafraîchissement, cache, hors ligne | 🟠 Cache écrit mais inutilisable |
| §12 Erreurs, `If-Match`, conflits | 🟠 401/429 seulement ; pas de conflit détecté |
| §14 Tests | ❌ |

## Catalogue des défauts

Sévérité : **P0** bloque un parcours de base · **P1** perte ou incohérence de données ·
**P2** dégradation ou manque.

La colonne « Devenir » indique si le défaut doit être corrigé maintenant pour pouvoir avancer, ou
s'il disparaît avec la réécriture v3.

| ID | Sév. | Certitude | Emplacement | Défaut et effet | Devenir |
|---|---|---|---|---|---|
| B01 | P1 | **Infirmé** pour les écritures | `GoogleCalendarRepositoryImpl.kt:293-294`, `ConfigRepositoryImpl.kt:440-441` | Événements all-day créés avec `end == start`. Google les accepte (config, membre, jour férié : S2, S14) et les stocke avec une durée nulle. Combiné à B27, **une saisie créée le 1er du mois est invisible dans ce mois** (observé en S7). | v3 (`allDayRange`) ; ne bloque plus les écritures |
| B02 | P0 | **Confirmé** (S1) | `ui/auth/AuthViewModel.kt:374-377` | L'utilisateur est résolu **avant** l'obtention du token. L'appel `calendarList` part sans authentification et prend un 401, interprété comme « premier lancement ». Résultat : utilisateur admin avec un UUID aléatoire. | **Corriger maintenant** (ordre des étapes) |
| B03 | P0 | Certain | `ConfigRepositoryImpl.kt:100-107, 386-394` | Toute erreur (réseau, 401, 403) pendant la recherche de la config devient « premier lancement ». | **Corriger maintenant** (propager l'erreur) ; remplacé par Créer/Rejoindre en v3 |
| B04 | P0 | **Confirmé** (S5) | `SetupWizardViewModel.kt:592-614`, `AdminViewModel.kt:220-235` | Les invités ne reçoivent un partage que sur les calendriers, **pas sur l'agenda de config** (ni sur celui des jours fériés). Ils ne peuvent donc pas lire la config. | Corriger maintenant (partage en lecture) |
| B05 | P0 | **Confirmé** (S8) | `navigation/AppNavigation.kt:219-226` | `onEventTap` et `onEmptyDayTap` ne sont pas fournis : le tap sur un jour ne fait rien, et les feuilles de détail et d'édition ne sont jamais affichées. | Remplacé par la feuille du jour (v3) |
| B06 | P0 | Certain | `ui/calendar/MonthlyCalendarViewModel.kt:250-258, 346` | Un seul calendrier inaccessible (403/404) fait échouer le mois entier. | Corriger maintenant (ignorer ce calendrier) |
| B07 | P1 | Certain | `ConfigRepositoryImpl.kt` (`save*`) | Enregistrement = suppression puis insertion, sans transaction : en cas d'échec entre les deux, l'entrée (membre, calendrier, type) est perdue. | v3 (ID déterministe + `PATCH`) ; corriger si on garde le code |
| B08 | P1 | Certain | `ConfigRepositoryImpl.kt` | Aucune nouvelle tentative ni rafraîchissement du token pour les appels de config. Après environ 1 h, la config ne se charge plus, or elle est rechargée à chaque changement de mois. | Corriger maintenant (passer par `executeWithRetry`) |
| B09 | P1 | Probable | `AuthViewModel.kt:149, 156, 257` | Rafraîchissement du token fragile : le délégué est un ViewModel détruit après la navigation ; il est effacé à la déconnexion et jamais réenregistré ; il garde un contexte d'Activity (fuite signalée par la lint). | Corriger maintenant (rafraîchissement dans un singleton) |
| B10 | P1 | Certain | `data/cache/LocalCacheManager.kt:183, 214` | `cacheConfig()` n'est jamais appelé, alors que la lecture du cache l'exige : le repli hors ligne renvoie toujours une erreur. | v3 §11 ; correction triviale possible |
| B11 | P1 | Certain | `MonthlyCalendarViewModel.kt:315-323` | Un 401 sur la lecture des événements donne un mois **vide** sans message, ce qui incite à ressaisir et crée des doublons. La détection repose sur une recherche de « 401 » dans le texte de l'erreur. | Corriger maintenant |
| B12 | P1 | Certain | `GoogleCalendarRepositoryImpl.kt:290, 362` ; `AdminViewModel.kt:619-626` | Le titre Google est le `typeId` (un UUID) au lieu du libellé. Les jours fériés sont titrés « HOLIDAY ». | v3 §4.2 |
| B13 | P1 | Certain | `SetupWizardViewModel.kt:230-301, 344-400` | Assistant non idempotent : « Réessayer » recrée les agendas. La recherche par nom prend alors le premier `FamilyPlanner_Config` trouvé. | v3 §8.3 |
| B14 | P1 | Certain | `GoogleCalendarRepositoryImpl.kt:343-381` | Mise à jour par lecture puis `PUT` complet, sans `etag` : les modifications concurrentes s'écrasent en silence. | v3 §12.3 |
| B15 | P1 | Certain | `ui/event/EventEditViewModel.kt:288-302` | Aucun contrôle « un type par jour » à la création. | v3 §4.2 |
| B16 | P2 | Certain | `MonthlyCalendarViewModel.kt:218` | Le drapeau `isLoading` ignore les changements de mois rapides : la grille et le titre peuvent diverger. | Corriger maintenant (annuler le chargement précédent) |
| B17 | P2 | **Confirmé** (S10) | `ui/calendar/MonthlyCalendarScreen.kt:221-228` | Swipe déclenché si un seul déplacement dépasse 100 px (pas de cumul) : presque jamais, ou plusieurs fois de suite. | v3 §9.1 |
| B18 | P2 | Certain | 8 appels à `Color.parseColor` | Crash si une couleur de la config est mal formée. | Corriger lors de la réécriture |
| B19 | P2 | Certain | `GoogleCalendarRepositoryImpl.kt:419-441` | Pagination ignorée : le comptage des usages d'un type est plafonné à 250 par calendrier. | v3 §4.4 |
| B20 | P2 | Certain | `GoogleCalendarRepositoryImpl.kt:563-618` | Seul le 429 déclenche une nouvelle tentative ; les 403 `rateLimitExceeded` et les 5xx ne sont pas traités. | v3 §12.2 |
| B21 | P2 | Certain | `AppNavigation.kt:238-244` | Pas de session : `userId = "current"` est transmis aux écrans types et jours fériés. | v3 (`Session`) |
| B22 | P2 | Certain | `MonthlyCalendarScreen.kt:132` | Bouton Administration visible pour tout le monde. | v3 §6 |
| B23 | P2 | Certain | `AuthViewModel.kt:174-181` | Ni connexion silencieuse au démarrage, ni déconnexion depuis l'app. | v3 §7.2 |
| B24 | P2 | Certain | `ui/summary/WeekSummaryScreen.kt` | Récapitulatif non implémenté, et aucun bouton n'y mène. | v3 §9.4 |
| B25 | P2 | **Confirmé** | `MonthlyCalendarScreen.kt:190-192` | Bouton de validation de la multi-sélection en `TODO`. | v3 §9.3 |
| B26 | P2 | **Infirmé** | `di/BearerTokenInitializer.kt:47` | En-tête posé avec `headers["Authorization"] = …`. Il est bien envoyé : tous les appels aboutissent. `headers.authorization = …` reste plus lisible. | Facultatif |
| B27 | P2 | **Confirmé** (S7) | `GoogleCalendarRepositoryImpl.kt:228-229` | Bornes en minuit UTC. Dans un calendrier en Europe/Paris, la requête d'octobre renvoie la saisie du 1er novembre. Combiné à B01, elle perd celle du 1er octobre. | v3 (filtrer par date) |
| B29 | P2 | **Confirmé** (S7) | `ui/calendar/MonthlyCalendarScreen.kt:579-580` | `buildCalendarDays` place les jours du mois précédent dans l'ordre inverse (30, 29, 28 au lieu de 28, 29, 30). | **Corrigé** le 2026-10-08, test `BuildCalendarDaysTest` |
| B28 | P2 | Certain | `AuthService.kt:130`, `AuthViewModel.kt:368, 434` | API dépréciées (`invalidateToken`, `GoogleIdTokenCredential.id`). La lint signale une erreur. | v3 §7 (`AuthorizationClient`) |

## Ce qui est réutilisable pour la v3

- **Token** : `AccessTokenHolder` + `BearerTokenInitializer`. Le principe (un client unique, token
  lu à chaque requête) est bon.
- **Exécution des appels** : la structure de `executeWithRetry`, à étendre et à déplacer dans un
  `ApiCallExecutor` (v3 §12.1).
- **Cache** : structure de `LocalCacheManager` (un fichier par mois, rétention), à porter vers
  kotlinx.serialization.
- **Interface** : écrans d'administration et étapes de l'assistant (formulaires, sélecteurs de
  couleur), thème et `Dimensions.kt`.
- **Grille mensuelle** : `buildCalendarDays` (B29 corrigé, testé) et la structure de
  `DayCell`.

## Code à supprimer lors de la réécriture

- `ui/event/EventDetailSheet.kt`, `EventDetailViewModel.kt`, `EventEditBottomSheet.kt`,
  `EventEditViewModel.kt` (remplacés par la feuille du jour).
- `AclRule`, `AclRole`, `EventCategory`, `ConfigRepository.saveAclRule` et `deleteAclRule`,
  `isFirstLaunch()`.
- La gestion d'erreurs fondée sur le texte des exceptions dans `MonthlyCalendarViewModel`.
