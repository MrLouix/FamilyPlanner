# Spécification — Application Android FamilyPlanner
## Version 3 — Fusion de `FamilyPlanner.md` et `FamilyPlanner_v2.md`, révisée

Date : 2026-10-06

Ce document remplace les deux spécifications précédentes. Il reprend tout leur contenu utile et
intègre les décisions prises lors de la revue (voir §17 « Journal des décisions »).

Principe directeur : **une application robuste qui fait peu de choses mais les fait toujours
bien**, plutôt qu'une application polyvalente. Toute fonctionnalité absente de ce document est
hors périmètre (voir §16).

---

## 1. Contexte et objectif

Application Android native permettant à un groupe familial (ou une petite équipe) de partager
plusieurs calendriers et d'y saisir, pour chaque jour, un **type de journée** (ex. « Matin
travail », « Télétravail », « Congé ») accompagné d'une note facultative.

L'application n'a **ni serveur ni base de données** : toutes les données sont stockées dans des
agendas Google Calendar via l'API Google Calendar REST v3. Les membres peuvent aussi consulter
ces agendas dans l'application Google Agenda habituelle.

---

## 2. Contraintes fondamentales

1. **Google Calendar est la seule source de vérité.** Pas de Room, pas de SQLite, pas de serveur.
   Un cache JSON local existe uniquement pour l'affichage hors ligne (§11) ; il n'est jamais
   considéré comme faisant foi.
2. **Événements de journée entière uniquement** (all-day), jamais à l'heure.
3. **Au plus un type de journée par calendrier et par jour.** Cette règle est garantie par Google
   lui-même grâce à un identifiant d'événement déterministe (§4.2), et non par une simple
   vérification côté application.
4. **Identifiants immuables.** `userId` et `typeId` sont des UUID générés une fois pour toutes.
   Un calendrier est identifié par son `googleCalendarId`, déjà immuable chez Google. Aucun
   identifiant ne change lors d'un renommage.
5. **Les droits sont appliqués par Google, pas par l'application.** Les droits de chaque membre
   sont exactement les partages Google Calendar (ACL). L'application lit ces droits et adapte
   son interface, mais un membre ne peut jamais faire plus que ce que Google lui autorise.
6. **La configuration n'est modifiable que par les administrateurs.** L'agenda de configuration
   est partagé en lecture seule avec les autres membres.
7. **Hors ligne = lecture seule.** Aucune écriture n'est mise en file d'attente.

---

## 3. Glossaire

| Terme | Définition |
|---|---|
| Famille | Ensemble des membres, calendriers et types gérés par un même agenda de configuration. |
| Membre | Personne invitée (compte Google) décrite par une entrée `USER_DEF`. |
| Administrateur | Membre ayant le rôle Google `owner` sur l'agenda de configuration. |
| Calendrier | Agenda Google secondaire géré par l'app. Il peut correspondre à une personne (« Papa ») ou à un thème (« Garde enfants »). |
| Type de journée | Libellé + couleur applicable à un jour (« Télétravail »). Liste commune à tous les calendriers. |
| Saisie du jour | L'événement all-day qui porte le type (et la note) d'un calendrier pour une date. |
| Congé collectif | Période saisie par l'admin dans l'agenda des congés collectifs (fermeture, pont…). |
| Jour férié | Jour férié officiel, lu dans l'agenda public Google du pays. |

---

## 4. Architecture de stockage Google Calendar

### 4.1 Agenda de configuration

- Agenda Google secondaire créé par le premier administrateur.
- Titre : `FamilyPlanner – <nom de la famille> (config)`.
- **Marqueur d'identification** : la description de l'agenda contient la ligne
  `familyplanner:config:v1`. L'application retrouve l'agenda par ce marqueur, **jamais par son
  nom** (un nom peut être modifié ou dupliqué).
- Partage : rôle `owner` pour les administrateurs, `reader` pour les autres membres.
- Masqué dans Google Agenda pour chaque membre (`calendarList.hidden = true`), ce qui évite de
  polluer leur vue.
- Contient des événements all-day techniques datés du **2000-01-01**, transparents et sans
  rappel. Chaque entrée de configuration correspond à un événement.

#### Format des entrées de configuration

Chaque champ est stocké dans **sa propre clé** de `extendedProperties.private`, et non dans un
JSON regroupé. On peut ainsi filtrer côté serveur (`privateExtendedProperty=entry=USER_DEF`) et
respecter la limite de 1024 caractères par valeur.

Clés communes à toutes les entrées :

| Clé | Valeur |
|---|---|
| `app` | `familyplanner` |
| `entry` | `META`, `USER_DEF`, `CALENDAR_DEF` ou `EVENT_TYPE_DEF` |
| `v` | Version du schéma, `1` |

Le titre Google de l'entrée est lisible pour faciliter le diagnostic (ex. `[Config] Membre – Papa`).

**META** : une seule entrée par famille. ID d'événement fixe : `fpmeta`.

| Clé | Exemple | Rôle |
|---|---|---|
| `familyName` | `Famille Martin` | Nom affiché |
| `holidaysCalId` | `xxx@group.calendar.google.com` | Agenda des congés collectifs |
| `publicHolidaysCalId` | `fr.french#holiday@group.v.calendar.google.com` | Agenda public des jours fériés |
| `setupCompleted` | `true` / `false` | Assistant terminé ? |
| `schoolZone` | `A` | Zone de vacances scolaires importée (absente : aucune) |

**USER_DEF** : un membre. ID d'événement : `fpu` + UUID sans tirets.

| Clé | Exemple |
|---|---|
| `userId` | UUID |
| `displayName` | `Papa` |
| `email` | `papa@gmail.com`, **toujours en minuscules** |

Le statut d'administrateur **n'est pas stocké** : il est déduit du rôle Google (§6).

**CALENDAR_DEF** : un calendrier. ID d'événement : `fpc` + 32 premiers caractères hexadécimaux du
SHA-256 du `googleCalendarId`. Cet ID déterministe empêche toute entrée en double.

| Clé | Exemple |
|---|---|
| `googleCalendarId` | `xxx@group.calendar.google.com` |
| `name` | `Calendrier Papa` |
| `color` | `#4285F4` |

**EVENT_TYPE_DEF** : un type de journée. ID d'événement : `fpt` + UUID sans tirets.

| Clé | Exemple |
|---|---|
| `typeId` | UUID |
| `label` | `Matin travail` |
| `color` | `#34A853` (type générique) |
| `active` | `true` / `false` (`false` = archivé) |
| `code` | `TT` : 1 ou 2 caractères visibles (lettre, chiffre, symbole ou emoji), affiché dans la bande de la grille |
| `calendarId` | Absent : type **générique**, commun à tous les calendriers. Sinon, type **propre** à ce calendrier |
| `shade` | Type propre : indice (0 à 5) d'une nuance de la couleur du calendrier, du plus clair au plus foncé. La couleur suit celle du calendrier. |

Un calendrier propose à la saisie ses types propres et les types génériques. La suppression d'un
calendrier supprime ses types propres.

### 4.2 Agendas applicatifs (calendriers)

Chaque calendrier est un agenda Google secondaire distinct, créé par un administrateur. Une
saisie du jour est un événement Google ayant le format suivant :

| Champ Google | Valeur |
|---|---|
| `id` | **`fp` + date au format `yyyyMMdd`** (ex. `fp20260310`). Voir ci-dessous. |
| `start.date` / `end.date` | Date du jour / lendemain (fin exclusive). Jamais de `dateTime`. |
| `summary` | Libellé du type de journée (pour la lecture dans Google Agenda) |
| `description` | Note de l'utilisateur. **Seul emplacement de la note**, 500 caractères maximum. |
| `transparency` | `transparent` : la journée n'apparaît pas comme « occupé » |
| `reminders` | `useDefault = false`, sans rappel : aucune notification parasite |
| `extendedProperties.private` | `app=familyplanner`, `entry=DAY`, `v=1`, `typeId=<UUID>`, `updatedBy=<userId>` |

**Pourquoi un ID déterministe.** Les ID fournis par le client sont acceptés par Google (caractères
`a-v` et `0-9`, 5 à 1024 caractères, uniques dans un agenda). En dérivant l'ID de la date, on
obtient ceci : si deux membres saisissent le même jour au même moment, Google refuse la seconde
création (HTTP 409). La règle « un type par calendrier par jour » est donc garantie par le
serveur, et un traitement par lot interrompu peut être relancé sans créer de doublon.

**Algorithme d'enregistrement d'un jour** (`saveDay(calendrier, date, type, note)`) :

1. Si une saisie existe déjà pour ce calendrier et cette date dans les données chargées : `PATCH`
   avec `If-Match: <etag>`.
   - Réponse 412 : quelqu'un a modifié la saisie entre-temps. On recharge le jour et on affiche le
     conflit (§12.3).
2. Sinon : `INSERT` avec `id = fp<yyyyMMdd>`.
3. Si `INSERT` renvoie 409, on fait un `GET` de cet ID :
   - a. statut `cancelled` (saisie effacée auparavant) : `PATCH` avec `status = confirmed` et
     tous les champs. C'est une restauration.
   - b. statut confirmé, même date : un autre membre vient de saisir ce jour. Conflit (§12.3).
   - c. statut confirmé, autre date (événement déplacé à la main dans Google Agenda) : `INSERT`
     sans ID, Google en génère un.
4. Si la saisie du jour comportait des doublons (règle de lecture ci-dessous), les événements en
   trop sont supprimés après l'enregistrement.

**Règles de lecture** (robustesse face aux modifications faites dans Google Agenda) :

- Les événements sans `app=familyplanner` sont **ignorés**. On peut ajouter d'autres
  événements à la main sans perturber l'application.
- La date d'une saisie est **toujours lue dans `start.date`**, et non déduite de l'ID. Si
  l'événement a été transformé en événement horaire, on prend la date locale de `start.dateTime`.
- S'il y a plusieurs saisies pour le même calendrier et la même date, on affiche la plus récente
  (champ `updated`) avec un indicateur « doublon ». Le prochain enregistrement de ce jour fait le
  nettoyage.
- Un `typeId` inconnu s'affiche comme « Type inconnu » en gris, et l'application ne plante pas.
- Un type archivé s'affiche normalement (libellé et couleur), mais il n'est plus proposé à la
  saisie.
- La note est lue dans `description`. Une note modifiée dans Google Agenda est donc reprise
  telle quelle.

**Partage et abonnement** : quand un membre se connecte, l'application ajoute à sa liste
d'agendas (`calendarList.insert`) chaque calendrier auquel il a accès. Elle les rend visibles
dans Google Agenda et applique la couleur de `CALENDAR_DEF.color`, car la couleur d'une liste
d'agendas est propre à chaque utilisateur.

### 4.3 Jours fériés et congés collectifs

- **Jours fériés officiels** : lus dans l'agenda public Google indiqué par `publicHolidaysCalId`
  (France par défaut). Il n'y a rien à saisir et la liste est toujours à jour. Les
  « observances » (fêtes non chômées) sont filtrées (voir §15, P3).
- **Congés collectifs** : agenda Google secondaire `FamilyPlanner – <nom> (congés collectifs)`,
  géré par les administrateurs et visible des membres en lecture. Chaque congé est un événement
  all-day qui peut couvrir **plusieurs jours** (ex. « Fermeture été », du 3 au 21 août). Clés :
  `app=familyplanner`, `entry=HOLIDAY`, `v=1`. Le titre de l'événement est le libellé du congé.

- **Vacances scolaires** : l'admin choisit la zone (A, B ou C) dans l'assistant ou dans
  l'administration. L'application lit le calendrier officiel (jeu de données
  `fr-en-calendrier-scolaire` de l'Éducation nationale) et importe les périodes de la zone dans
  l'agenda des congés collectifs, avec `kind=SCHOOL`, `zone=<zone>` et un ID déterministe (`fps` +
  hachage) : réimporter ne crée pas de doublon, changer de zone remplace les périodes. Les membres
  ne lisent que Google. Les dates de l'API sont des minuits de Paris ; la fin est le jour de
  reprise, exclu. Seules les lignes « Élèves » (ou sans population) sont retenues.
  Les vacances scolaires sont signalées (repère orange en haut de la case), mais ne sont pas des
  jours chômés : l'option « ignorer fériés et congés » de la multi-sélection ne les saute pas.

Ces sources servent à :
- marquer les jours dans la grille mensuelle et le récapitulatif ;
- afficher leur libellé dans la feuille du jour ;
- proposer l'option « ignorer fériés et congés collectifs » en multi-sélection.

### 4.4 Limites de l'API Google Calendar à respecter

| Limite | Valeur | Conséquence |
|---|---|---|
| Clé de `extendedProperties` | 44 caractères max | Clés courtes |
| Valeur de `extendedProperties` | 1024 caractères max | Une clé par champ ; la note n'y est pas stockée |
| Propriétés par événement | 300 max, 32 ko au total | Sans impact |
| ID d'événement | `[a-v0-9]`, 5 à 1024 caractères | Préfixes `fp…` et hexadécimal uniquement |
| `events.list` | 2500 résultats max par page | Toujours suivre `nextPageToken` |
| Requêtes batch HTTP | Non utilisées | Chaque appel d'un batch compte quand même dans le quota : on envoie des requêtes individuelles, 4 en parallèle au maximum (§9.3) |
| Quotas | Par utilisateur et par minute | Backoff exponentiel (§12.2) |

---

## 5. Modèles de données Kotlin

```kotlin
// Session de l'utilisateur connecté — calculée au démarrage, jamais stockée dans Google
data class Session(
    val user: AppUser,
    val isAdmin: Boolean,                       // owner de l'agenda de configuration
    val access: Map<String, CalendarRole>       // googleCalendarId → droit effectif
)

enum class CalendarRole { READER, WRITER, OWNER }  // reflet de calendarList.accessRole

@Serializable
data class ConfigMeta(
    val familyName: String,
    val holidaysCalId: String,
    val publicHolidaysCalId: String?,
    val setupCompleted: Boolean,
    val schemaVersion: Int = 1
)

@Serializable
data class AppUser(
    val userId: String,           // UUID immuable
    val displayName: String,      // Prénom affiché
    val googleEmail: String       // En minuscules ; sert à faire le lien avec le compte connecté
)

@Serializable
data class AppCalendar(
    val googleCalendarId: String, // Identifiant immuable (fourni par Google)
    val name: String,             // Nom affiché, recopié dans le titre de l'agenda Google
    val color: String             // Couleur hexadécimale, commune à tous les membres
)

@Serializable
data class EventType(
    val typeId: String,           // UUID immuable
    val label: String,
    val color: String,
    val active: Boolean           // false = archivé
)

@Serializable
data class AppEvent(              // Saisie du jour
    val googleEventId: String,
    val googleCalendarId: String,
    val date: LocalDate,          // Lue dans start.date
    val typeId: String,
    val note: String = "",        // Lue dans description
    val updatedBy: String?,       // userId de l'auteur de la dernière modification
    val updatedAt: Instant,       // Champ Google « updated »
    val etag: String,             // Pour If-Match
    val hasDuplicates: Boolean = false
)

@Serializable
data class Holiday(
    val label: String,
    val start: LocalDate,
    val endInclusive: LocalDate,
    val source: HolidaySource
)
enum class HolidaySource { PUBLIC, COLLECTIVE }

@Serializable
data class AppConfig(
    val configCalendarId: String,
    val meta: ConfigMeta,
    val users: List<AppUser>,
    val calendars: List<AppCalendar>,
    val eventTypes: List<EventType>
)

// Multi-sélection : plan calculé AVANT exécution, affiché à l'utilisateur pour confirmation
data class BatchPlan(
    val googleCalendarId: String,
    val action: BatchAction,
    val toCreate: List<LocalDate>,
    val toReplace: List<AppEvent>,
    val toDelete: List<AppEvent>,
    val skipped: List<LocalDate>      // week-ends, fériés, ou jours conservés (SKIP)
)
sealed class BatchAction {
    data class ApplyType(val typeId: String, val conflict: ConflictStrategy) : BatchAction()
    object Clear : BatchAction()
}
enum class ConflictStrategy { REPLACE, SKIP }

sealed class BatchProgress {
    data class Running(val processed: Int, val total: Int) : BatchProgress()
    data class Done(val succeeded: Int, val failed: List<BatchFailure>) : BatchProgress()
}
data class BatchFailure(val date: LocalDate, val reason: String)
```

---

## 6. Droits

### 6.1 Principe

Les droits **sont** les partages Google. L'application ne stocke aucune règle de droits.

| Rôle FamilyPlanner | Rôle Google | Comment l'app le détermine |
|---|---|---|
| Lecteur d'un calendrier | `reader` sur l'agenda | `calendarList.accessRole` |
| Éditeur d'un calendrier | `writer` sur l'agenda | `calendarList.accessRole` |
| Administrateur (global) | `owner` sur l'agenda de config, les congés collectifs et **tous** les calendriers | `accessRole == owner` sur l'agenda de config |
| Aucun accès | Pas de partage | Le calendrier n'apparaît pas |

Tout membre reçoit au minimum `reader` sur l'agenda de configuration et sur celui des congés
collectifs. Sans ces droits, il ne peut pas lire la configuration.

### 6.2 Matrice

| Action | Lecteur | Éditeur | Admin |
|---|---|---|---|
| Voir les saisies d'un calendrier | Oui | Oui | Oui |
| Saisir / modifier / effacer un jour (type + note) | Non | Oui | Oui |
| Multi-sélection (appliquer un type / effacer) | Non | Oui | Oui |
| Gérer les types de journée | Non | Non | Oui |
| Gérer les calendriers (créer, renommer, couleur, supprimer) | Non | Non | Oui |
| Gérer les membres et leurs accès | Non | Non | Oui |
| Gérer les congés collectifs | Non | Non | Oui |

Les droits Lecteur et Éditeur s'appliquent **calendrier par calendrier** : un membre peut être
éditeur d'un calendrier et lecteur d'un autre. Chaque ligne de la matrice est appliquée par
Google, car un membre non admin n'a qu'un accès en lecture à la configuration.

L'interface masque ce que l'utilisateur n'a pas le droit de faire. Si Google refuse malgré tout
(HTTP 403, par exemple parce qu'un droit a été retiré entre-temps), l'application recharge les
droits et affiche « Vos droits sur ce calendrier ont changé ».

### 6.3 Règles de gestion

- Il doit toujours rester **au moins un administrateur**. L'interface interdit de retirer ou de
  rétrograder le dernier.
- Il est recommandé d'avoir **au moins deux administrateurs** : l'assistant le suggère à l'étape
  des membres.
- Promouvoir un admin revient à lui donner le rôle `owner` sur l'agenda de config, sur celui des
  congés collectifs et sur tous les calendriers. Rétrograder fait l'inverse : `reader` sur la
  config et les congés, et des rôles calendrier choisis par l'admin.
- Les droits se définissent **au cas par cas** : à l'invitation, chaque calendrier est réglé sur
  « Aucun accès » au départ, et l'admin choisit Lecteur ou Éditeur. Une invitation doit donner
  accès à au moins un calendrier.

---

## 7. Authentification

### 7.1 Bibliothèques

- **Identité** : Credential Manager (`androidx.credentials` +
  `com.google.android.libraries.identity.googleid`) avec `GetGoogleIdOption`, configuré avec le
  Web Client ID.
- **Accès à l'API Calendar** : API d'autorisation Google Identity
  (`Identity.getAuthorizationClient(...).authorize(...)`, dans `play-services-auth`) avec le scope
  `https://www.googleapis.com/auth/calendar`. Elle renvoie un **access token**.
- Les versions des bibliothèques sont définies dans `gradle/libs.versions.toml` et non dans ce
  document.

> Correction par rapport aux versions précédentes : l'`idToken` renvoyé par Credential Manager
> **ne peut pas** être échangé contre un access token, et rappeler `getCredential()` ne renouvelle
> pas un access token. L'identité et l'autorisation sont deux étapes séparées.

### 7.2 Flux

1. **Connexion silencieuse** au démarrage : `GetGoogleIdOption` avec
   `filterByAuthorizedAccounts = true` et `autoSelectEnabled = true`. En cas d'échec, on affiche
   `AuthScreen` avec le bouton « Se connecter avec Google ».
2. **Autorisation** : `authorize()` avec le scope Calendar.
   - Si `hasResolution()`, on lance le `PendingIntent` de consentement.
     État : `NeedsCalendarPermission`.
   - Sinon, on obtient l'access token, qui est conservé en mémoire uniquement.
3. **Résolution de la famille** (§8).
4. **Renouvellement du token** : un access token expire après environ 1 heure. Sur HTTP 401, on
   rappelle `authorize()` (silencieux si le consentement a déjà été donné) puis on rejoue la
   requête **une seule fois**. Si cela échoue encore, on revient à l'étape 2.
5. **Déconnexion** : depuis le menu avatar en haut à droite. On appelle `clearCredentialState()`,
   on efface le cache local et l'ID de famille mémorisé, puis on revient à `AuthScreen`.

### 7.3 États

```kotlin
sealed class AuthState {
    object Idle : AuthState()
    object Loading : AuthState()
    data class NeedsCalendarPermission(val pendingIntent: PendingIntent) : AuthState()
    data class NoFamily(val email: String) : AuthState()                  // → écran Créer / Rejoindre
    data class WaitingInvitation(val email: String) : AuthState()         // config trouvée mais pas de USER_DEF
    data class SetupIncomplete(val isAdmin: Boolean) : AuthState()        // META.setupCompleted == false
    data class Ready(val session: Session, val offline: Boolean) : AuthState()
    data class Error(val message: String, val retryable: Boolean) : AuthState()
}
```

### 7.4 Distribution et projet Google Cloud

- L'application est distribuée en **APK installé à la main** pour la famille (pas de Play Store).
- Le projet Google Cloud est en statut **« En production » sans vérification**. Chaque membre voit
  une fois l'écran « Application non validée » lors de la connexion (lien « Paramètres avancés »
  puis « Continuer »). Limite : 100 utilisateurs. En mode « Test », les autorisations peuvent
  expirer au bout de 7 jours : ce mode est donc à éviter.
- L'APK est signé avec **une seule clé de release**, conservée en lieu sûr. Le SHA-1 de cette clé
  (et celui de la clé debug pour le développement) doit être enregistré dans le client OAuth
  Android. Sans cela, la connexion échoue avec une erreur peu explicite, et une mise à jour signée
  avec une autre clé ne s'installe pas.

---

## 8. Premier lancement : créer ou rejoindre une famille

**Règle absolue : l'application ne crée jamais de famille sans que l'utilisateur l'ait demandé.**

### 8.1 Résolution au démarrage

1. Si un `configCalendarId` est mémorisé localement (DataStore), on charge la configuration.
2. Sinon, on cherche dans `calendarList` les agendas dont la description contient le marqueur
   `familyplanner:config:v1` :
   - un seul trouvé : on le mémorise et on charge ;
   - plusieurs trouvés : l'utilisateur choisit la famille (une seule famille active par
     installation) ;
   - aucun : écran **Créer / Rejoindre** (`NoFamily`).
3. Configuration chargée, l'adresse e-mail (en minuscules) est recherchée dans les `USER_DEF` :
   - absente : écran **« En attente d'invitation »**, qui affiche l'adresse du compte connecté
     ainsi que les boutons « Vérifier à nouveau » et « Changer de compte » ;
   - présente : on calcule la `Session` (droits via `calendarList`), puis on abonne le membre aux
     calendriers manquants (§4.2).
4. Si `META.setupCompleted == false` : un admin reprend l'assistant à l'étape où il s'était
   arrêté ; un non-admin voit « Configuration en cours par l'administrateur ».

### 8.2 Écran Créer / Rejoindre

- **Rejoindre une famille** :
  1. L'application relance la recherche par marqueur. Si l'invitation a été acceptée par e-mail,
     l'agenda est déjà dans la liste.
  2. Sinon, l'utilisateur colle le **code d'invitation** reçu de l'admin, c'est-à-dire l'ID de
     l'agenda de config. L'application fait `calendarList.insert(code)`.
     - 404 / 403 : « Aucune invitation trouvée pour <email>. Vérifiez avec l'administrateur
       qu'il vous a invité avec cette adresse. »
- **Créer une famille** : un avertissement s'affiche si la recherche par marqueur a trouvé une
  famille (« Vous avez déjà accès à la famille X, voulez-vous plutôt la rejoindre ? »). On lance
  ensuite l'assistant (§8.3).

Le code d'invitation se partage depuis Admin > Membres > « Partager l'invitation », via la feuille
de partage Android, avec un texte prêt à l'emploi.

### 8.3 Assistant de création (`SetupWizardScreen`)

L'assistant est **reprenable et idempotent** : chaque étape vérifie ce qui existe déjà avant de
créer quoi que ce soit, ce qui garantit l'absence de doublon après une interruption (réseau,
fermeture de l'app). `META.setupCompleted` ne passe à `true` qu'à la dernière étape.

| Étape | Contenu | Actions |
|---|---|---|
| 1. Bienvenue | Explication : « FamilyPlanner va créer des agendas dans votre compte Google. Ils seront visibles dans Google Agenda. » Saisie du **nom de la famille**. | [Commencer] |
| 2. Infrastructure | Création de l'agenda de config (avec marqueur) et de l'agenda des congés collectifs, puis de l'entrée `META` et du `USER_DEF` de l'admin. Barre de progression, puis « Agendas créés avec succès ». | Automatique |
| 3. Calendriers | Au moins un calendrier : nom et couleur. Création de l'agenda Google et du `CALENDAR_DEF`. | [Ajouter un autre calendrier] [Continuer] |
| 4. Types de journée | Au moins un type : libellé et couleur. Quelques suggestions modifiables sont proposées (« Travail », « Télétravail », « Congé »). | [Ajouter un autre type] [Continuer] |
| 5. Membres | Pour chaque membre : prénom, e-mail, case « Administrateur », accès par calendrier (Aucun / Lecteur / Éditeur). Création des `USER_DEF` et des partages Google. Étape facultative ; l'assistant suggère un second admin. | [Ajouter un membre] [Passer] [Continuer] |
| 6. Récapitulatif | N agendas créés, N types, N membres invités. Bouton « Partager l'invitation ». | [Accéder à l'application] |

Les formulaires des étapes 3 à 5 **réutilisent les composants des écrans d'administration**, pour
éviter d'avoir deux implémentations des mêmes formulaires.

**Recommandation d'exploitation** : les agendas appartiennent au compte Google qui les a créés.
Pour une famille, il est conseillé que le premier admin soit un compte durable (voir §15, P6).

---

## 9. Écrans

### 9.1 Vue mensuelle (`MonthlyCalendarScreen`), écran principal

- Grille mensuelle commençant le lundi. Navigation par swipe horizontal et par flèches.
  Aujourd'hui est mis en évidence.
- **Carte du jour** : le numéro du jour en haut, sur fond neutre. Le reste de la carte (environ
  les deux tiers) est découpé en **bandes horizontales de même hauteur, une par calendrier
  visible**, remplies de la couleur du type saisi ; une bande sans saisie reste neutre. **Chaque
  calendrier occupe toujours la même bande** (ordre alphabétique). La position indique donc le
  calendrier, et la couleur indique le type. Avec un seul calendrier visible, toute la partie
  basse de la carte prend la couleur. Au-delà de la place disponible, la dernière bande affiche
  « +n ».
- Aujourd'hui, la sélection et les jours fériés se signalent par le numéro du jour ou par la
  bordure de la carte, jamais par le fond des bandes.
- Jours fériés et congés collectifs : numéro du jour marqué (couleur et pastille dédiées).
- Barre d'outils : mois affiché, bouton multi-sélection (§9.3), filtre des calendriers visibles, accès
  admin (admins seulement), avatar (menu : nom, rôle, déconnexion).
- **Filtre** : choix des calendriers affichés. C'est une préférence locale à l'appareil ; par
  défaut, tous les calendriers accessibles sont affichés.
- Bandeau « Hors ligne – données du JJ/MM HH:MM » quand la connexion est absente (§11).
- Tirer vers le bas recharge le mois.

**Interactions** :
- **Tap sur un jour** : ouvre la feuille du jour (§9.2).
- **Appui long sur un jour** : passe en multi-sélection avec ce jour déjà sélectionné (§9.3).

### 9.2 Feuille du jour (`DaySheet`)

Remplace `EventDetailSheet`, `EventEditBottomSheet` et le menu rapide de l'appui long des versions
précédentes.

Bottom sheet affichée au tap sur un jour :
- **En-tête** : date complète (« Lundi 10 mars 2026 ») et, s'il y a lieu, libellé du jour férié
  ou du congé collectif.
- **Une ligne par calendrier visible**, dans le même ordre que dans la grille :
  - nom et couleur du calendrier ;
  - type saisi (pastille + libellé) ou « — » si le jour est vide ;
  - note (si présente) ;
  - « Modifié par Papa le 06/10 » (déduit de `updatedBy` et `updatedAt`). Si l'auteur n'est plus
    membre, on affiche « Ancien membre » ;
  - indicateur « doublon » si nécessaire.
- **Calendrier en écriture** : un tap sur la ligne la déplie en mode édition :
  - choix du type parmi les types **actifs** (puces colorées) ;
  - champ note (OutlinedTextField, 500 caractères max, avec compteur) ;
  - [Enregistrer] [Effacer le jour] [Annuler].
- **Calendrier en lecture seule** : ligne non éditable.
- Si l'utilisateur ferme la feuille avec une modification non enregistrée, l'application demande
  une confirmation.
- **Enregistrement** : l'interface est mise à jour **après** la confirmation de Google ; un
  indicateur s'affiche pendant l'appel. L'algorithme suivi est celui du §4.2.
- **Effacer le jour** : pas de dialogue de confirmation. Un snackbar « Jour effacé – Annuler »
  (5 s) permet de revenir en arrière ; l'annulation réenregistre les valeurs précédentes via
  l'étape 3a du §4.2.

### 9.3 Multi-sélection

- **Accès** : appui long sur un jour, ou bouton de la barre d'outils. Ce bouton porte une icône de
  sélection (cases cochées), et non « + », qui fait penser à un ajout.
- **Mode visible** : tant que la multi-sélection est active, la barre d'outils change d'aspect.
  Elle affiche un bouton ✕, le nombre de jours sélectionnés (« 3 jours sélectionnés ») et, en
  sous-titre, le mois affiché.
- **Sortie** : bouton ✕ ou geste retour. La sélection est abandonnée.
- **Tap** : sélectionne ou désélectionne un jour.
- **Appui long** : sélectionne toute la plage entre le dernier jour touché et ce jour. Aucun
  geste de glisser n'est utilisé, car il entrerait en conflit avec le swipe de changement de mois.
- La sélection peut couvrir plusieurs mois.
- **`MultiDayActionBar`** (bandeau en bas) :
  - calendrier cible (uniquement les calendriers en écriture ; un seul par opération) ;
  - action : **Appliquer un type** (choix parmi les types actifs) ou **Effacer** ;
  - options : ignorer les week-ends, ignorer les jours fériés et congés collectifs ;
  - en cas de jour déjà saisi : **Remplacer** ou **Conserver l'existant**. En cas de
    remplacement, la note existante est conservée.
- **Aperçu obligatoire avant exécution** : « 15 jours sélectionnés : 9 créés, 2 remplacés,
  4 ignorés (week-ends) ». [Confirmer] [Annuler]. Le plan (`BatchPlan`) est calculé par une
  fonction pure et testée (§13).
- **Exécution** : barre de progression, puis rapport final. En cas d'échec partiel : « 13 réussis,
  2 échecs » avec la liste des dates et le bouton **[Réessayer les échecs]**. Grâce aux ID
  déterministes, relancer ne crée jamais de doublon.
- **Mécanique** : une requête individuelle par jour, 4 en parallèle au maximum, chacune passant
  par l'exécuteur commun (§12.1) avec le même algorithme que la feuille du jour (§4.2). On
  n'utilise pas les requêtes batch HTTP de Google : elles n'économisent aucun quota et
  compliquent la gestion des erreurs jour par jour. Pour 30 jours, compter 1 à 2 secondes.
- L'exécution peut être annulée à tout moment ; ce qui a déjà été fait reste fait, et le
  rapport le précise.

### 9.4 Récapitulatif des 7 prochains jours (`WeekSummaryScreen`)

- Liste d'aujourd'hui à J+6. Pour chaque jour : date, mention fériée ou congé collectif, puis une
  ligne par calendrier visible ayant une saisie (type et début de note).
- Un tap sur un jour ouvre la feuille du jour.
- Même bandeau hors ligne et même rechargement par tirer vers le bas que la vue mensuelle.

### 9.5 Administration (admins uniquement)

**Membres** (`UserManagementScreen`)
- Liste des membres : prénom, e-mail, badge admin, résumé des accès.
- Inviter un membre : prénom, e-mail (mis en minuscules, unicité vérifiée), admin oui/non, accès
  par calendrier (Aucun / Lecteur / Éditeur ; au moins un accès requis). L'application crée le
  `USER_DEF` puis les partages Google, avec la notification e-mail de Google : si l'invité
  l'accepte, la détection automatique le trouvera. L'application propose ensuite d'envoyer le
  code d'invitation en secours.
- Modifier : prénom, statut admin (sauf pour le dernier admin), accès par calendrier.
- Retirer un membre : suppression de tous ses partages Google (calendriers, config, congés
  collectifs), puis de son `USER_DEF`. Ses saisies restent ; elles affichent « Ancien membre ».
- « Partager l'invitation » : feuille de partage Android avec le code.

**Calendriers** (`CalendarManagementScreen`)
- Créer : nom et couleur. Création de l'agenda Google et du `CALENDAR_DEF`, partage `owner` aux
  autres admins, puis l'admin règle les accès des membres.
- Renommer : mise à jour du `CALENDAR_DEF` (qui fait foi) et du titre de l'agenda Google.
- Changer la couleur : mise à jour du `CALENDAR_DEF`. Chaque membre voit la nouvelle couleur
  dans Google Agenda à son prochain démarrage de l'app.
- Accès : pour ce calendrier, la liste des membres avec leur rôle (lu via `acl.list`).
- Supprimer : **saisie du nom du calendrier exigée pour confirmer**. Cette action supprime
  définitivement l'agenda Google et toutes ses saisies, puis le `CALENDAR_DEF`. Si un
  `CALENDAR_DEF` pointe vers un agenda introuvable (404), il s'affiche « Calendrier introuvable »
  avec l'action « Retirer ».
- Les agendas techniques (config, congés collectifs) n'apparaissent pas dans cette liste.

**Types de journée** (`EventTypeManagementScreen`)
- Liste : types actifs, puis types archivés (repliés).
- Créer : libellé et couleur. Le `typeId` est généré.
- Modifier : libellé et couleur. **Renommer** met à jour, par lot avec progression, le titre
  Google des saisies de ce type **à partir d'aujourd'hui**, pour que Google Agenda reste lisible.
  Les saisies passées gardent l'ancien titre ; l'application affiche toujours le libellé à jour
  grâce au `typeId`. En cas d'échec partiel, l'action « Réessayer » reste disponible sur le type.
- **Archiver** (action par défaut à la place de « Supprimer ») : `active = false`. Le type n'est
  plus proposé, mais les saisies existantes restent affichées. Il peut être réactivé.
- **Supprimer définitivement** : possible seulement si le type n'est utilisé nulle part. Le
  comptage se fait via `privateExtendedProperty=typeId=<id>` sur tous les calendriers. S'il reste
  des saisies, l'application affiche « Utilisé par N jours, archivez-le plutôt ».

**Congés collectifs** (`HolidayManagementScreen`)
- Liste par année. Créer, modifier ou supprimer une période : libellé, date de début, date de fin.
- Paramètre : agenda public des jours fériés (France par défaut).

---

## 10. Démarrage et rafraîchissement des données

- **Configuration** : chargée au démarrage (une requête `events.list` filtrée sur l'agenda de
  config), puis rechargée par tirer vers le bas dans l'administration et après toute réponse
  403/404 inattendue.
- **Saisies** : chargées par mois affiché, avec une requête par calendrier visible plus une par
  source de jours fériés. Les requêtes partent en parallèle, 4 au maximum simultanément. Les mois
  précédent et suivant sont préchargés.
- **Rechargement** : au retour au premier plan (si le dernier chargement date de plus d'une
  minute), par tirer vers le bas, et après chaque écriture (sur le jour ou la plage concernée).
- Pas de synchronisation en temps réel ni de `syncToken` : la simplicité est préférée à
  l'instantanéité.

---

## 11. Cache local et mode hors ligne

- **Contenu** : la configuration, la session (droits) et les saisies et jours fériés des mois
  chargés, avec pour chacun l'horodatage du dernier chargement réussi.
- **Format** : fichiers JSON (kotlinx.serialization) dans le stockage privé de l'application.
  Ce n'est pas une base de données.
- **Rétention** : un mois non consulté depuis 30 jours est purgé. Le mois courant et le mois
  suivant sont toujours conservés.
- **Hors ligne** :
  - affichage des données en cache avec le bandeau « Hors ligne – données du JJ/MM HH:MM » ;
  - **toutes les actions d'écriture sont désactivées** (boutons grisés, avec un message
    explicatif) ;
  - un mois jamais chargé affiche « Données indisponibles hors ligne ».
- **Reconnexion** : rechargement automatique du mois affiché et retrait du bandeau.
- **Déconnexion du compte** : le cache est effacé.

---

## 12. Gestion des erreurs et de la concurrence

### 12.1 Un seul point de passage pour les appels API

Tous les appels Google passent par un exécuteur commun (`ApiCallExecutor`), qui prend en charge
l'ajout du token, le renouvellement sur 401, les nouvelles tentatives et la conversion des
erreurs. Les repositories renvoient un `Result<T>` scellé ; aucun appel ne lève d'exception non
gérée jusqu'à l'interface.

### 12.2 Politique par code d'erreur

| Erreur | Traitement |
|---|---|
| 401 | Renouvellement du token (§7.2), puis une seule nouvelle tentative |
| 403 `rateLimitExceeded` / `userRateLimitExceeded`, 429 | Backoff exponentiel avec aléa : 1 s, 2 s, 4 s, 8 s, 16 s, puis échec |
| 500, 502, 503, 504 | Même backoff |
| 403 (autre motif) | « Droits insuffisants » ; rechargement des droits |
| 404 / 410 | Ressource supprimée ailleurs : rechargement et message |
| 409 (création d'une saisie) | Algorithme du §4.2, étape 3 |
| 412 (If-Match) | Conflit (§12.3) |
| Absence de réseau | Passage en mode hors ligne (§11) |

Les messages destinés à l'utilisateur sont en français, disent ce qui s'est passé et proposent
une action (« Réessayer », « Recharger »). Ils sont rédigés dans `strings.xml`.

### 12.3 Conflits d'écriture

- Toute mise à jour ou suppression d'une saisie ou d'une entrée de config envoie
  `If-Match: <etag>`.
- Sur 412 (ou 409 cas b) dans la feuille du jour, l'application recharge le jour et affiche :
  « Maman a modifié ce jour entre-temps : Télétravail. [Remplacer par mon choix] [Garder] ».
- En multi-sélection, aucun dialogue n'est affiché : la stratégie choisie s'applique
  (Remplacer → nouveau `PATCH` avec l'etag à jour ; Conserver → jour ignoré et compté dans le
  rapport).

### 12.4 Mises à jour après confirmation

Pour une saisie simple, l'interface n'est modifiée **qu'après** la réponse de Google
(enregistrement pessimiste). C'est un peu plus lent qu'une mise à jour optimiste, mais il n'y a
jamais de retour arrière visible ni de divergence entre l'écran et les données.

---

## 13. Architecture Android

### 13.1 Stack technique

| Catégorie | Technologie |
|---|---|
| Langage | Kotlin, compilé par le support Kotlin intégré d'AGP 9 (pas de plugin `kotlin-android`) |
| Build | Android Gradle Plugin 9.4, Gradle 9.8 (wrapper versionné, somme SHA-256 vérifiée), JDK 17+ |
| Architecture | MVVM + Repository |
| UI | Jetpack Compose + Material 3 ; icônes `material-icons-core` uniquement (le jeu « extended » est trop lourd) |
| Navigation | Navigation Compose 2.x. Navigation 3 n'apporte rien pour une dizaine d'écrans. |
| Injection de dépendances | Hilt, avec **KSP** (kapt est incompatible avec le Kotlin intégré d'AGP 9) |
| Asynchrone | Coroutines + Flow |
| Identité | Credential Manager + Google ID |
| Autorisation API | Google Identity `AuthorizationClient` (play-services-auth) |
| API Google Calendar | v3 via `google-api-services-calendar` (client Java typé), avec le transport `NetHttpTransport`, des requêtes individuelles et l'en-tête `If-Match`. Pas de requêtes batch HTTP. |
| Sérialisation | kotlinx.serialization (cache JSON). `org.json` n'est pas utilisé. |
| Préférences locales | DataStore (ID de famille, filtre des calendriers) |
| Configuration | Le Web Client ID est lu dans `local.properties` (non versionné) et exposé via `BuildConfig.WEB_CLIENT_ID`. Pas de plugin `google-services` ni de `google-services.json`, car l'app n'utilise pas Firebase. |
| SDK | minSdk 26 (`java.time` natif, sans désucrage), targetSdk 36, compileSdk 37.1 (exigé par les bibliothèques AndroidX actuelles) |
| Release | R8 désactivé volontairement. Le client Google API repose sur la réflexion, et des règles de conservation incomplètes provoquent des crashs à l'exécution. Pour un APK familial, la taille importe peu. |
| Tests | JUnit 4 + kotlinx-coroutines-test, avec des fakes plutôt qu'une bibliothèque de mocks |

Les versions sont centralisées dans `gradle/libs.versions.toml`.

Composants volontairement **exclus** : Room, Retrofit/Ktor (le client Java couvre déjà les
appels nécessaires), Firebase, AppCompat et Material Components (la vue XML n'est pas utilisée),
le jeu d'icônes `material-icons-extended`, et `GoogleNetHttpTransport` (déprécié, il plante sur
Android).

### 13.2 Structure du projet

```
app/src/main/java/com/familyplanner/
├── data/
│   ├── model/Models.kt
│   ├── google/
│   │   ├── ApiCallExecutor.kt        # token, 401, backoff, conversion des erreurs
│   │   └── EventMapper.kt            # Event Google ↔ AppEvent / entrées de config (pur, testé)
│   ├── planning/
│   │   └── MultiDayPlanner.kt        # sélection → BatchPlan (pur, testé)
│   ├── repository/
│   │   ├── AuthService.kt            # Credential Manager + AuthorizationClient
│   │   ├── GoogleCalendarRepository.kt / Impl
│   │   ├── ConfigRepository.kt / Impl
│   │   └── BatchOperationsRepository.kt / Impl
│   └── cache/LocalCacheManager.kt
├── di/ (AppModule, AccessTokenHolder, BearerTokenInitializer)
├── navigation/ (AppNavigation, NavigationViewModel)
└── ui/
    ├── auth/      AuthScreen, AuthViewModel, JoinOrCreateScreen, WaitingInvitationScreen
    ├── calendar/  MonthlyCalendarScreen, MonthlyCalendarViewModel, MultiDayActionBar
    ├── day/       DaySheet, DaySheetViewModel
    ├── summary/   WeekSummaryScreen, WeekSummaryViewModel
    ├── admin/     AdminScreen, AdminViewModel, EventTypeViewModel, SetupWizardScreen,
    │              SetupWizardViewModel, UserManagementScreen, CalendarManagementScreen,
    │              EventTypeManagementScreen, HolidayManagementScreen
    ├── common/    BatchProgressDialog, ConflictDialog, OfflineBanner
    └── theme/
```

### 13.3 Interfaces des repositories

```kotlin
interface GoogleCalendarRepository {
    // Agendas
    suspend fun createCalendar(name: String, description: String = ""): Result<String> // googleCalendarId
    suspend fun renameCalendar(googleCalendarId: String, newName: String): Result<Unit>
    suspend fun deleteCalendar(googleCalendarId: String): Result<Unit>
    suspend fun listMyCalendars(): Result<List<CalendarListItem>>      // id, accessRole, description
    suspend fun subscribe(googleCalendarId: String, color: String, hidden: Boolean): Result<Unit>

    // Saisies du jour
    suspend fun getEvents(googleCalendarId: String, from: LocalDate, toExclusive: LocalDate): Result<List<AppEvent>>
    suspend fun saveDay(googleCalendarId: String, date: LocalDate, typeId: String, label: String,
                        note: String, userId: String, existing: AppEvent?): Result<SaveOutcome>
    suspend fun deleteDay(event: AppEvent): Result<Unit>
    suspend fun countEventsByType(googleCalendarIds: List<String>, typeId: String): Result<Int>

    // Jours fériés et congés collectifs
    suspend fun getHolidays(from: LocalDate, toExclusive: LocalDate): Result<List<Holiday>>
    suspend fun saveCollectiveHoliday(holiday: Holiday, googleEventId: String?): Result<Unit>
    suspend fun deleteCollectiveHoliday(googleEventId: String): Result<Unit>

    // Partages
    suspend fun listAcl(googleCalendarId: String): Result<List<AclEntry>>
    suspend fun setAcl(googleCalendarId: String, email: String, role: CalendarRole): Result<Unit>
    suspend fun removeAcl(googleCalendarId: String, email: String): Result<Unit>
}

sealed class SaveOutcome {
    data class Saved(val event: AppEvent) : SaveOutcome()
    data class Conflict(val current: AppEvent) : SaveOutcome()   // 412 ou 409 cas b
}

interface ConfigRepository {
    suspend fun discoverFamilies(): Result<List<FamilyCandidate>>     // recherche par marqueur
    suspend fun joinWithCode(code: String): Result<FamilyCandidate>
    suspend fun createInfrastructure(familyName: String, admin: AppUser): Result<String> // idempotent
    suspend fun loadConfig(configCalendarId: String): Result<AppConfig>
    suspend fun saveMeta(meta: ConfigMeta): Result<Unit>
    suspend fun saveUser(user: AppUser): Result<Unit>
    suspend fun deleteUser(userId: String): Result<Unit>
    suspend fun saveCalendarDef(calendar: AppCalendar): Result<Unit>
    suspend fun deleteCalendarDef(googleCalendarId: String): Result<Unit>
    suspend fun saveEventType(eventType: EventType): Result<Unit>
    suspend fun deleteEventType(typeId: String): Result<Unit>        // refusé si le type est utilisé
}

interface BatchOperationsRepository {
    fun execute(plan: BatchPlan, typeLabel: String?, userId: String): Flow<BatchProgress>
    fun retitleFrom(typeId: String, newLabel: String, from: LocalDate,
                    googleCalendarIds: List<String>): Flow<BatchProgress>
}
```

`isFirstLaunch()` disparaît : il est remplacé par `discoverFamilies()` et par le choix explicite
Créer / Rejoindre.

### 13.4 ViewModels

| ViewModel | Responsabilité |
|---|---|
| `AuthViewModel` | Connexion, autorisation, résolution de la famille, `AuthState` |
| `NavigationViewModel` | Choix de l'écran de départ selon `AuthState` |
| `SetupWizardViewModel` | Assistant reprenable (6 étapes) |
| `MonthlyCalendarViewModel` | Mois affiché, filtre, chargement, multi-sélection et plan |
| `DaySheetViewModel` | Feuille du jour : lecture, édition, conflits, effacement avec annulation |
| `WeekSummaryViewModel` | Récapitulatif sur 7 jours |
| `AdminViewModel` | Membres, calendriers, accès, congés collectifs |
| `EventTypeViewModel` | Types : création, modification et renommage par lot, archivage, suppression si inutilisé |

---

## 14. Règles d'implémentation et critères de validation

### 14.1 Règles

- Kotlin idiomatique : `data class`, `sealed class Result<T>`, `StateFlow` pour l'état d'écran.
- Material 3 pour tous les composants.
- Aucune logique métier dans les Composables.
- **Fonctions pures et testées unitairement** : `EventMapper` (lecture et écriture des
  `extendedProperties`, dates all-day, doublons), `MultiDayPlanner`, conversion des erreurs.
- **Dates** : `LocalDate` de bout en bout. Jamais de conversion via `Instant` ou un fuseau pour une
  date all-day, car c'est la source classique du décalage d'un jour.
- UUID générés avec `java.util.UUID.randomUUID()`.
- Toute pagination Google est suivie (`nextPageToken`).
- Les sections critiques sont commentées : lecture des `extendedProperties`, algorithme
  `saveDay`, opérations par lot et nouvelles tentatives, renouvellement du token.
- Les textes affichés sont dans `strings.xml`.

### 14.2 Scénarios de validation (sur deux appareils réels)

1. Deux membres saisissent le même jour du même calendrier en même temps : il n'y a qu'un seul
   événement dans Google, et le second membre voit le dialogue de conflit.
2. Coupure réseau au milieu d'une multi-sélection de 30 jours : le rapport liste les échecs, et
   « Réessayer » termine sans aucun doublon.
3. Un invité qui n'a pas ouvert l'e-mail de Google rejoint la famille grâce au code, sans qu'une
   seconde famille soit jamais créée.
4. Un compte non invité arrive sur « En attente d'invitation » sans erreur technique.
5. Un type utilisé est archivé : les jours existants restent affichés, et le type n'est plus
   proposé.
6. Saisie déplacée ou note modifiée dans Google Agenda : l'application l'affiche à la bonne date
   et avec la note modifiée.
7. Après plus d'une heure d'utilisation, le token est renouvelé sans que l'utilisateur s'en
   aperçoive.
8. Mode avion : les données en cache s'affichent avec le bandeau, et l'écriture est impossible.
9. L'assistant est interrompu à l'étape 3, puis l'app est relancée : il reprend sans créer
   d'agenda en double.
10. Retrait d'un membre : depuis son compte, Google refuse désormais l'accès aux agendas.
11. Téléphones réglés en UTC-10 et en UTC+12 : les deux affichent les saisies aux mêmes dates.
12. Un éditeur dont le droit a été retiré entre-temps reçoit le message « Vos droits ont changé »
    et l'interface se met à jour.

---

## 15. Points à valider par un prototype avant d'écrire le reste

Ces comportements de l'API Google conditionnent la conception. Ils doivent être vérifiés par un
petit prototype en premier.

| # | Point | Solution de repli si invalide |
|---|---|---|
| P1 | Après suppression d'un événement `fpYYYYMMDD`, un `INSERT` avec le même ID renvoie 409, `GET` renvoie l'événement avec le statut `cancelled`, et un `PATCH status=confirmed` le restaure. | Effacer = `PATCH` vers un état « vide » au lieu d'une suppression, ou ID suffixé |
| P2 | `calendarList.insert(id)` fonctionne pour un agenda partagé via l'API ACL, sans que l'invité ait cliqué dans l'e-mail. | Le code ne suffit plus : l'invité doit d'abord accepter l'e-mail de Google |
| P3 | Les événements de l'agenda public des jours fériés permettent de distinguer les fériés chômés des « observances ». | Liste locale des fériés français calculée (dates fixes + Pâques) |
| P4 | `AuthorizationClient.authorize()` renouvelle le token sans interface, avec un projet en production non vérifié. | `GoogleAuthUtil.getToken` (implémentation actuelle) |
| P5 | Un membre `reader` lit bien les `extendedProperties.private` des événements d'un agenda partagé. | (Bloquant : à vérifier en premier) |
| P6 | Ce qu'il advient des agendas secondaires si le compte Google créateur est supprimé alors que d'autres `owner` existent. | Recommander un compte Google dédié à la famille comme premier admin |

---

## 16. Hors périmètre (v1)

Les éléments suivants sont volontairement exclus pour privilégier la robustesse :

- écriture hors ligne et file de synchronisation ;
- notifications et rappels ;
- widget d'écran d'accueil ;
- statistiques (compteurs de congés, etc.) ;
- plusieurs familles actives en même temps sur une installation ;
- événements à l'heure ;
- catégories de types de journée ;
- export ou sauvegarde des données ;
- publication sur le Play Store.

---

## 17. Journal des décisions

### 17.1 Décisions prises lors de la revue

| # | Sujet | Décision | Raison |
|---|---|---|---|
| D1 | Rejoindre une famille | Écran Créer / Rejoindre, détection par marqueur, code d'invitation en secours | Dans l'ancien comportement, un invité qui n'avait pas encore accès à la config devenait admin d'une seconde famille. |
| D2 | Droits | Partage Google comme seule source ; `ACL_RULE` et le rôle `admin` par calendrier sont supprimés ; admin = `owner` de la config | Les droits sont réellement appliqués, et deux sources ne peuvent plus diverger. |
| D3 | Types de journée | Communs à tous les calendriers, gérés par les admins seuls | Cela permet de partager la config en lecture seule et donc de la protéger. |
| D4 | Hors ligne | Lecture seule | Aucun conflit de synchronisation possible. |
| D5 | Usage de Google Agenda | Les membres l'utilisent : titre = libellé, note dans la description, renommage propagé à partir d'aujourd'hui, pas de rappels, agendas visibles et colorés | L'application et Google Agenda restent cohérents. |
| D6 | Suppression d'un type | Archivage ; suppression définitive seulement si le type est inutilisé | On ne perd plus jamais d'historique. |
| D7 | Jours fériés | Agenda public Google, plus un agenda admin pour les congés collectifs | Rien à saisir chaque année. |
| D8 | Calendriers | Libres (une personne ou un thème), droits au cas par cas ; `ownerId` supprimé | Choix utilisateur. |
| D9 | Interaction | Une feuille du jour unique ; appui long = multi-sélection ; pas de glisser | Plus fiable sur téléphone, et moins de code en double. |
| D10 | Catégories | Supprimées | Aucune fonctionnalité ne les utilisait. |
| D11 | Distribution | APK, projet Google Cloud en production non vérifié | Évite l'expiration à 7 jours et la vérification Google. |
| D12 | Opérations par lot | Requêtes individuelles en parallèle (4 max) ; requêtes batch HTTP abandonnées | Le batch n'économise aucun quota, complique la gestion des erreurs jour par jour, et le respect de `If-Match` à l'intérieur d'un batch n'est pas garanti. |
| D14 | Types propres à un calendrier (2026-10-08) | Types génériques conservés ; un type peut être propre à un calendrier, sa couleur est une nuance de celle du calendrier ; chaque type a un code de 2 caractères affiché dans la bande | Lisibilité de la grille, besoins différents selon les calendriers |
| D15 | Vacances scolaires (2026-10-08) | Zone A/B/C choisie par l'admin, périodes importées dans l'agenda des congés collectifs depuis l'open data de l'Éducation nationale | Rien à saisir ; Google reste la seule source lue par les membres |
| D13 | Stack | Mise à niveau et allègement (§13.1, §17.4) | Projet qui ne compilait plus, versions vieilles de 2 ans, dépendances inutiles. |

### 17.2 Corrections techniques apportées aux versions précédentes

| Ancien texte | Problème | Correction |
|---|---|---|
| « Échange du idToken contre un access_token » | Techniquement impossible | `AuthorizationClient` (§7) |
| Refresh par `getCredential()` silencieux | Renvoie un idToken, pas un access token | `authorize()` (§7.2) |
| Config trouvée par le nom `FamilyPlanner_Config` | Nom modifiable ou dupliqué ; un invité ne voit pas encore l'agenda | Marqueur, ID mémorisé, Créer / Rejoindre (§8) |
| Note dans `private.note` **et** `description` | Deux copies qui divergent si la note est modifiée dans Google Agenda ; limite de 1024 caractères | `description` seule, 500 caractères (§4.2) |
| JSON regroupé dans `extendedProperties.private` | Limite de 1024 caractères par valeur, filtrage impossible | Une clé par champ (§4.1) |
| « Un seul type par calendrier par jour » non garanti | Doublons en cas d'écritures simultanées | ID déterministe + 409 (§4.2) |
| Seul le 429 était géré | Google renvoie aussi 403 `rateLimitExceeded` et des erreurs 5xx | Politique complète (§12.2) |
| Aucune gestion des conflits | Dernière écriture gagnante silencieuse | `If-Match` + dialogue (§12.3) |
| Cache des « 30 derniers jours » | On consulte surtout l'avenir | Mois chargés, mois courant et suivant toujours conservés (§11) |
| `calendarId` UUID + `googleCalendarId` | Double identifiant, sans bénéfice | `googleCalendarId` seul |
| `createdBy` | Trompeur après modification par un autre membre | `updatedBy` + `updatedAt` |
| Rappels et disponibilité non précisés | Notifications parasites, membres affichés « occupé » | `reminders` désactivés, `transparent` |
| Batch sans reprise | Échec partiel sans issue | Rapport + « Réessayer les échecs » idempotent |
| Assistant non reprenable | Agendas en double après une interruption | Étapes idempotentes, `setupCompleted` |
| Droit « Renommer son calendrier » pour les éditeurs | Incompatible avec une config en lecture seule et des calendriers libres | Réservé aux admins |
| Versions des bibliothèques dans la spec | Deviennent vite obsolètes | `libs.versions.toml` |

### 17.3 Éléments supprimés

`ACL_RULE`, `AclRole.ADMIN`, `AppUser.isAdmin` (désormais déduit), `EventCategory`,
`AppCalendar.ownerId`, `AppCalendar.calendarId` (UUID), `EventType.ownerId`, `AppEvent.createdBy`,
`private.note`, `DeletionProgress`, `DeleteTypeConfirmationDialog` (remplacé par l'archivage),
`EventDetailSheet` et `EventEditBottomSheet` (remplacés par `DaySheet`), le menu rapide de l'appui
long, la sélection par glisser, `isFirstLaunch()`, et la section « Prochaine étape » de la v2.

### 17.4 Mise à niveau de la stack (2026-10-06)

| Avant | Problème | Après |
|---|---|---|
| Marqueurs de conflit git dans `build.gradle.kts` et `gradle-wrapper.properties` | Le projet ne compilait pas | Conflits résolus |
| Versions contradictoires (AGP 8.7 / 9.3, Kotlin 2.1 / 1.9) | Build incohérent | AGP 9.4.1, Kotlin 2.4.20, Gradle 9.8.0 |
| `gradle-wrapper.jar` absent du dépôt | `./gradlew` inutilisable après un clone | Wrapper complet, distribution vérifiée par SHA-256 |
| Plugin `kotlin-android` et kapt | Incompatibles avec le Kotlin intégré d'AGP 9 | Kotlin intégré + KSP |
| Java 11 / JVM cible Kotlin 17, `composeOptions`, syntaxe Groovy dans un `.kts` | Erreurs de build | JVM 17 partout, options obsolètes retirées |
| `GoogleNetHttpTransport.newTrustedTransport()` | Déprécié, plante sur Android | `NetHttpTransport()` |
| Plugin `google-services` + `google-services.json` factice versionné | Inutile sans Firebase ; build dépendant d'un fichier | Retirés ; Web Client ID dans `local.properties` |
| AppCompat + Material Components pour le seul thème XML | Dépendances inutiles, flash blanc en mode sombre | Thème de la plateforme, avec une variante `values-night` |
| Icônes du jeu « extended » | Le jeu complet pèse plusieurs Mo, et R8 est désactivé | 6 icônes remplacées par des équivalents du jeu « core » |
| targetSdk 34 / compileSdk 35 | Obsolète | targetSdk 36 (bord à bord), compileSdk 37 |
| `hiltViewModel` de `hilt-navigation-compose` | Déprécié | `hilt-lifecycle-viewmodel-compose` |
| kotlinx.serialization, DataStore, coroutines-test absents | Exigés par la spec | Ajoutés. La migration de `org.json` vers kotlinx.serialization se fera lors de la réécriture du cache et de la config. |
