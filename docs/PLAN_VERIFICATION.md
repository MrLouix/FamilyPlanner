# Plan de vérification et de debug du code actuel

Date : 2026-10-06 · À lire avec [ETAT_AVANCEMENT.md](ETAT_AVANCEMENT.md) (défauts B01 à B28)
et la [spécification v3](FamilyPlanner_v3.md).

## Objectif et principe

Une bonne partie du code actuel sera réécrite pour suivre la spec v3 : modèle de config,
connexion, feuille du jour. Le debug ne vise donc pas à finir l'ancien code, mais à :

1. **confirmer à l'exécution** les défauts identifiés à la lecture (certains sont seulement
   « probables ») ;
2. obtenir un **socle minimal qui dialogue correctement avec l'API Google** : créer une famille,
   inviter un membre, lire un mois ;
3. s'appuyer sur ce socle pour **trancher les points P1 à P5 de la spec** (§15), dont dépend la
   conception v3.

**Règle de décision.** Un défaut n'est corrigé maintenant que s'il bloque la vérification ou les
prototypes, ou si son correctif survivra à la réécriture. Sinon, on le laisse et on le note.
Chaque correctif s'accompagne d'un test unitaire quand la logique le permet.

---

## Étape 0 — Préparer l'environnement (une fois)

1. **Google Cloud** : suivre le [README](../README.md#configuration-google-cloud-une-seule-fois),
   à savoir projet, API Calendar, écran de consentement « En production », client Android
   (SHA-1 debug) et client Web. Renseigner `WEB_CLIENT_ID` dans `local.properties`.
2. **Comptes de test dédiés.** Ne jamais utiliser de comptes personnels : l'app crée et
   supprime des agendas.
   - **A** : futur administrateur.
   - **B** : membre invité.
   - **C** : compte jamais invité.
3. **Appareils** :
   - un émulateur API 36 avec image **Google Play** (Credential Manager exige les services
     Google), sur lequel on ajoute le compte A ;
   - si possible, un téléphone réel pour B.
4. **Remise à zéro entre deux campagnes** :
   - `adb uninstall io.github.mrlouix.familyplanner` (ou
     `adb shell pm clear io.github.mrlouix.familyplanner`) ;
   - dans Google Agenda (web) du compte A, supprimer les agendas `FamilyPlanner_*` et les
     calendriers de test ;
   - pour retester l'écran de consentement : myaccount.google.com → Sécurité → Applications
     tierces → retirer l'accès de FamilyPlanner.

## Étape 1 — Rendre le comportement observable

1. **Logs applicatifs** (tous les tags du code) :
   ```bash
   adb logcat -v time -s AuthViewModel:V AuthService:V ConfigRepository:V GoogleCalendarRepo:V \
     MonthlyCalendarVM:V SetupWizardVM:V AdminViewModel:V LocalCacheManager:V \
     NavigationViewModel:V BearerTokenInitializer:V DelegatingCallback:V AccessTokenHolder:V \
     HttpTransport:V AndroidRuntime:E
   ```
2. **Trace HTTP du client Google**, en build debug uniquement. Dans
   `FamilyPlannerApplication.onCreate()` :
   ```kotlin
   if (BuildConfig.DEBUG) {
       java.util.logging.Logger.getLogger(HttpTransport::class.java.name).level =
           java.util.logging.Level.CONFIG
   }
   ```
   puis `adb shell setprop log.tag.HttpTransport DEBUG`. On voit alors chaque requête et chaque
   code de réponse, ainsi que le corps des erreurs (ex. `timeRangeEmpty`). Avant de partager des
   logs, vérifier que l'en-tête `Authorization` y est bien masqué.
3. **Voir ce qui est écrit chez Google** :
   - Google Agenda web pour les agendas et événements créés ;
   - l'[API Explorer](https://developers.google.com/calendar/api/v3/reference/events/list)
     (« Try this API », connecté avec le compte de test) pour lire les `extendedProperties`
     des entrées de config et des saisies.
4. **Injecter des données de test** sans passer par l'app (utile tant que B05 empêche la
   saisie) : `events.insert` dans l'API Explorer, sur un calendrier de la famille.
   ```json
   {
     "summary": "Test FamilyPlanner",
     "start": { "date": "2026-10-12" },
     "end":   { "date": "2026-10-13" },
     "extendedProperties": { "private": {
       "app": "familyplanner",
       "calendarId": "<calendarId de la CALENDAR_DEF>",
       "typeId": "<typeId d'un EVENT_TYPE_DEF>",
       "createdBy": "test",
       "note": "injecté pour test"
     } }
   }
   ```
   Les UUID se lisent dans le champ `data` des entrées de l'agenda `FamilyPlanner_Config`.

## Étape 2 — Vérification statique (automatisable)

```bash
./gradlew assembleDebug testDebugUnitTest lintDebug
```

| Contrôle | Aujourd'hui | Cible en fin de phase |
|---|---|---|
| Build | ✅ | ✅ |
| Tests unitaires | 3 tests (`BuildCalendarDaysTest`, B29) | Tests de l'étape 6, tous verts |
| Lint | ❌ 2 erreurs (`AuthService.kt:130`, `HolidayManagementScreen.kt:366`) | 0 erreur |

- `invalidateToken` : remplacer par `GoogleAuthUtil.clearToken`, qui ne demande pas
  `MANAGE_ACCOUNTS`.
- Locale : utiliser `LocalConfiguration.current.locales[0]` dans le composable.

## Étape 3 — Campagne de vérification (confirmer avant de corriger)

On exécute d'abord ces scénarios **sur le code actuel**, sans rien corriger, pour confirmer ou
infirmer chaque hypothèse. On les rejoue ensuite après chaque lot de l'étape 4.

| # | Scénario | Attendu (spec v3) | Résultat probable aujourd'hui | Ce qu'on observe | Défaut |
|---|---|---|---|---|---|
| S1 | App neuve, connexion de A | Écran Créer / Rejoindre | Consentement, puis l'assistant s'ouvre | Log `aucun access token` + 401 dans `findConfigCalendarId` | B02 |
| S2 | Assistant étape 2 | Agendas + admin enregistrés | Agendas créés, puis échec | HTTP 400 `timeRangeEmpty` sur `events.insert` | B01 |
| S3 | S2 puis « Réessayer » | Aucun doublon | 2 agendas supplémentaires | Liste des agendas dans Google Agenda web | B13 |
| S4 | (Après le lot A) assistant complet avec B invité | Config cohérente | OK côté A | API Explorer : entrées `USER_DEF`, `CALENDAR_DEF`, `EVENT_TYPE_DEF`, `ACL_RULE` | – |
| S5 | Connexion de B | B arrive sur la vue mensuelle | B voit l'assistant et devient admin | Partages de `FamilyPlanner_Config` (absents) | B02, B03, B04 |
| S6 | Connexion de C | « En attente d'invitation » | C voit l'assistant | Idem | B02, B03 |
| S7 | Vue mensuelle avec une saisie injectée (étape 1.4) | Pastille au bon jour | Pastille affichée | Date de la pastille, par fuseau | B27 |
| S8 | Tap sur un jour | Feuille du jour | Rien | – | B05 |
| S9 | 5 changements de mois très rapides | Grille = titre | Grille d'un autre mois | Mois du titre et de la grille | B16 |
| S10 | Swipe horizontal | Mois suivant ou précédent | Rien, ou plusieurs mois d'un coup | – | B17 |
| S11 | B privé d'accès à un calendrier (retiré dans Google Agenda) | Les autres calendriers s'affichent | Écran d'erreur | 404/403 dans `GoogleCalendarRepo` | B06 |
| S12 | Mode avion après un premier chargement | Cache affiché + bandeau | Écran d'erreur | `config absente du cache` | B10 |
| S13 | Token invalide (voir étape 5) puis changement de mois | Rafraîchissement transparent | Mois vide ou erreur | 401 puis `refreshToken` dans les logs | B08, B09, B11 |
| S14 | Admin : ajouter un membre, créer un type, ajouter un jour férié | Écritures OK | Échec (B01) ; puis `createdBy` vaut « current » | API Explorer | B01, B07, B21 |
| S15 | Rotation de l'écran pendant l'assistant et pendant un chargement | État conservé | Probablement OK | – | – |

Consigner pour chaque scénario : **confirmé / infirmé / autre comportement**, avec l'extrait de
log, dans un tableau de suivi. Mettre à jour la colonne « Certitude » d'`ETAT_AVANCEMENT.md`.

## Étape 4 — Corrections, par lots ordonnés

Chaque lot se termine en rejouant les scénarios concernés de l'étape 3.

### Lot A — Débloquer les écritures (prioritaire, petit)

> **Sans objet depuis la campagne 1 (2026-10-07)** : B01 et B26 sont infirmés, les écritures
> fonctionnent déjà (voir [SUIVI_VERIFICATION.md](SUIVI_VERIFICATION.md)). `allDayRange` et son
> test restent à écrire avec l'`EventMapper` (étape 6). Le lot B devient le premier.

| Défaut | Correctif | Test |
|---|---|---|
| B01 | Fin d'un événement all-day = lendemain, dans `createEvent` et `insertConfigEvent`. Une seule fonction pure partagée, par exemple `allDayRange(date)`. | Test unitaire de `allDayRange` |
| B26 | `request.headers.authorization = "Bearer $token"` | S2 et S4 passent |

### Lot B — Fiabiliser la connexion

| Défaut | Correctif |
|---|---|
| B02 | Obtenir le token Calendar **avant** de résoudre l'utilisateur dans la config |
| B03 | `isFirstLaunch()` propage les erreurs au lieu de répondre « premier lancement ». L'écran de connexion affiche alors l'erreur et un bouton « Réessayer ». |
| B09 | Déplacer le rafraîchissement du token dans un singleton (`AuthService`) avec l'`ApplicationContext`. Supprimer le délégué porté par le ViewModel. |
| Lint | `invalidateToken` → `clearToken` |

Scénarios à rejouer : S1, S6 et S13.

### Lot C — Rendre la famille partageable

| Défaut | Correctif |
|---|---|
| B04 | À l'invitation (assistant et écran Membres), partager aussi l'agenda de config et celui des jours fériés en **lecture**, et en `owner` pour un admin. C'est le minimum pour que S5 passe ; la v3 remplacera ce mécanisme par Créer / Rejoindre. |

### Lot D — Fiabiliser la lecture

| Défaut | Correctif |
|---|---|
| B08 | Faire passer les appels de config par le même mécanisme de nouvelles tentatives. Concrètement, extraire `executeWithRetry` dans une classe partagée `ApiCallExecutor` : c'est la première brique de la v3 (§12.1). On y ajoute les 403 `rateLimitExceeded` et les 5xx (B20). |
| B11 | Supprimer la détection d'erreurs par le texte. Un 401 non récupéré devient une erreur affichée, jamais un mois vide. |
| B06 | Un calendrier inaccessible est ignoré et signalé, sans faire échouer le mois. |
| B16 | Annuler le chargement en cours (`Job`) quand le mois change. |
| B10 | Appeler `cacheConfig()` après chaque `loadConfig()` réussi. |

Scénarios à rejouer : S7, S9, S11, S12 et S13.

### À ne pas corriger dans l'ancien code

B05 (brancher les anciennes feuilles), B12, B14, B15, B17, B18, B19, B21 à B25 : ces éléments
sont remplacés par la v3 (feuille du jour, `saveDay`, `Session`, multi-sélection,
récapitulatif). Les corriger maintenant reviendrait à travailler deux fois.

## Étape 5 — Écran de diagnostic et prototypes API (spec §15)

Ajouter un **écran de diagnostic, présent uniquement en build debug** (accessible par exemple
depuis le menu de la vue mensuelle). Il exécute chaque vérification avec le vrai client Google
et affiche ✅ ou ❌ avec le détail de la réponse. Il sert aussi pour S13 avec le bouton
« Invalider le token » (`AccessTokenHolder.update("invalide")`).

| Point | Vérification automatisée |
|---|---|
| P1 | Dans un calendrier de test : `insert` avec `id=fp20991231`, `delete`, nouvel `insert`. Attendus : 409, puis `get` qui renvoie `cancelled`, puis `patch status=confirmed` qui restaure l'événement. |
| P2 | Avec le compte B : `calendarList.insert(<id config>)` sans avoir accepté l'e-mail de Google |
| P3 | Lister un an de `fr.french#holiday@group.v.calendar.google.com` et afficher les descriptions : peut-on distinguer jours fériés et observances ? |
| P4 | `AuthorizationClient.authorize()` silencieux : obtient-on un token sans interface ? |
| P5 | Avec le compte B en lecteur : les `extendedProperties.private` d'une saisie sont-ils lisibles ? (**bloquant pour la v3**) |
| P6 | Manuel, en dernier, avec un compte jetable : supprimer le compte créateur et observer ce qui arrive aux agendas |

Reporter chaque résultat dans la spec (§15) et ajuster la conception si un point est infirmé.

## Étape 6 — Tests unitaires à écrire pendant le debug

Ce sont les tests qui survivront à la réécriture :

- **Dates all-day** : `allDayRange`, et lecture de `start.date` comme de `start.dateTime` avec
  fuseau (extraire `parseEventToAppEvent` dans un `EventMapper` pur).
- **`ApiCallExecutor`** (avec `runTest` et temps virtuel) :
  - 401 → rafraîchissement → une seule nouvelle tentative ;
  - 429 / 403 `rateLimitExceeded` / 503 → attentes croissantes, puis abandon ;
  - 404 → aucune nouvelle tentative.
  
  Les exceptions se fabriquent avec
  `GoogleJsonResponseException(HttpResponseException.Builder(code, msg, HttpHeaders()), details)`.
- **`MonthlyCalendarViewModel`** avec un faux repository : un changement de mois rapide affiche
  le dernier mois demandé (B16), et un calendrier en erreur n'empêche pas l'affichage (B06).
- **Lecture de la config** : une entrée mal formée est ignorée sans faire échouer le chargement.

## Étape 7 — Critères de sortie de la phase de debug

- [ ] `./gradlew assembleDebug testDebugUnitTest lintDebug` : vert, 0 erreur de lint.
- [ ] Scénarios S1 à S7 et S9 à S15 conformes à l'attendu. S8 (feuille du jour) relève de la v3.
- [ ] P1 à P5 tranchés et consignés dans la spec §15.
- [ ] `ETAT_AVANCEMENT.md` mis à jour (certitudes, défauts corrigés).

Ensuite, on passe à la réécriture v3, dans cet ordre :
1. modèle, `EventMapper` et `ApiCallExecutor` ;
2. Créer / Rejoindre et session ;
3. feuille du jour (`saveDay`) ;
4. multi-sélection ;
5. administration (partages Google) ;
6. récapitulatif et hors ligne.

## Annexe — Commandes utiles

```bash
./gradlew installDebug                             # installer sur l'appareil connecté
adb shell pm clear io.github.mrlouix.familyplanner # effacer les données de l'app
adb uninstall io.github.mrlouix.familyplanner      # désinstaller
adb shell cmd connectivity airplane-mode enable    # mode avion (disable pour revenir)
adb logcat -b crash                                # derniers crashs
```
