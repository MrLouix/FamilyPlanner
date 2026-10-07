# Suivi de la campagne de vérification

Scénarios : [PLAN_VERIFICATION.md](PLAN_VERIFICATION.md), étape 3 · Défauts :
[ETAT_AVANCEMENT.md](ETAT_AVANCEMENT.md).

Verdicts : **confirmé** (le défaut prévu se produit) · **infirmé** (le défaut prévu ne se produit
pas) · **autre** (comportement imprévu) · **non joué**.

## Campagne 1 — 2026-10-07 (code `10849b8`, sans correctif)

- Émulateur API 36 avec Google Play : compte A, administrateur.
- Smartphone : compte B, membre invité par A depuis l'écran Membres.
- Trace HTTP (`HttpTransport`) active à partir de 23:48. L'en-tête `Authorization` y apparaît
  masqué (`<Not Logged>`), mais les corps de réponse contiennent des adresses e-mail et des
  identifiants d'agendas : ne pas commiter les logs bruts.

| # | Verdict | Ce qu'on a observé | Défauts | Preuve |
|---|---|---|---|---|
| S1 (variante : admin qui revient) | **Confirmé** | Après un `force-stop`, A se reconnecte. La config est cherchée sans token, et le 401 est pris pour un premier lancement : A reçoit un **utilisateur factice** (UUID aléatoire, admin). Le token est obtenu ensuite. `decideNavigation` revérifie avec le token et envoie A sur la vue mensuelle, mais avec cet utilisateur factice. | B02, B03 | `aucun access token disponible`, `401 … CREDENTIALS_MISSING` sur `calendarList`, `resolveAppUser: premier lancement détecté`, puis `getCalendarAccessToken` (23:44:01 à 23:44:02). Rejoué avec la trace HTTP à 23:48 : premier `calendarList` **sans en-tête `Authorization`** → 401 ; le même appel avec l'en-tête → 200. |
| S2 | **Infirmé** | L'assistant crée l'agenda de config, l'agenda de la famille, l'admin et 2 types, sans erreur. Il retrouve l'agenda des jours fériés. | B01 | `loadConfig: 1 users, 1 calendars, 2 types, 0 acl` |
| S3 | Non joué | – | B13 | – |
| S4 | Partiel | Config cohérente côté A. Les entrées n'ont pas été inspectées dans l'API Explorer. | – | – |
| S5 | **Confirmé** | Sur le smartphone, B arrive sur l'assistant et **crée une nouvelle config** au lieu de rejoindre la famille. | B04 (B02 possible aussi) | Pas de logs du smartphone |
| S6 | Non joué | – | – | – |
| S7 | **Conforme**, avec une perte de donnée liée à B01 + B27 | Rejoué à 22:11 UTC, calendrier en Europe/Paris, 3 saisies injectées. **Saisie normale du 12** : pastille verte le 12. **Saisie du 1er novembre** : renvoyée par la requête d'octobre et affichée dans la case grisée du 1er novembre (B27, sans effet visible ici). **Saisie de durée nulle du 1er octobre** (comme l'app les crée) : **absente**. En Europe/Paris, elle commence et finit le 30 septembre à 22:00 UTC, donc avant `timeMin`. | B27 confirmé, B01 | Réponses `events.list` de 22:11:05 et 22:12:30 ; captures d'écran de l'émulateur |
| S8 | **Confirmé** | Taper sur un jour ne fait rien. | B05 | – |
| S9 | Non joué | – | B16 | – |
| S10 | **Confirmé** | Le swipe ne change de mois que sur un geste très rapide. Mesuré par `adb shell input swipe` sur 750 px : en 60 ms, un mois ; en 150, 400 ou 1 500 ms, rien. Un seul mois par geste (pas de saut multiple observé). D'où les résultats contradictoires selon les essais. | B17 | – |
| S11 à S13 | Non joués | – | – | – |
| S14 | Partiel | Ajout d'un membre réussi ; Google envoie l'e-mail de partage du calendrier. Seul le calendrier de la famille est partagé, pas la config. Ajout d'un jour férié réussi (`createEvent`, durée nulle). Types non testés. | B01 infirmé, B04 confirmé | `saveUser … sauvegardé`, `saveAclRule … (WRITER)`, un seul `setAcl` (calendrier famille) ; jour férié « Test » du 7 octobre, `typeId HOLIDAY` |
| S15 | Non joué | – | – | – |

### Autres constats

- **B26 infirmé** : tous les appels aboutissent, et la trace HTTP montre l'en-tête
  `Authorization` sur chaque requête faite après l'obtention du token.
- **B01 + B27 : perte des saisies du 1er du mois.** Google enregistre les événements toute la
  journée avec une fin égale au début (durée nulle), et une requête bornée les renvoie s'ils sont
  à l'intérieur de la plage (jour férié du 7 octobre, lu par l'admin). Mais `timeMin` est une
  borne exclusive sur la fin, calculée à minuit UTC. Dans un calendrier à l'est d'UTC, une saisie
  de durée nulle le 1er du mois finit avant `timeMin` : **toute saisie créée par l'app le 1er du
  mois est invisible dans ce mois** (saisie 2 de S7). Corriger l'un ou l'autre des deux défauts
  suffit (fin au lendemain, ou bornes calculées dans le fuseau du calendrier).
- **Nouveau défaut B29 : jours du mois précédent inversés.** La première ligne d'octobre 2026
  affiche 30, 29, 28 au lieu de 28, 29, 30 (`buildCalendarDays`, `MonthlyCalendarScreen.kt:579-580`
  : `minusDays(startDayOfWeek - 1 - i)` au lieu de `minusDays(i - 1)`). Or cette fonction est
  listée comme réutilisable pour la v3. **Corrigé le 2026-10-08**, avec le test
  `BuildCalendarDaysTest` (48 mois, dont un février bissextile).
- **Pas de bouton « mois suivant »** : la barre d'outils n'a que « mois précédent » et
  « Aujourd'hui ». Avec un swipe qui ne réagit qu'aux gestes très rapides (B17), les mois futurs
  sont difficiles d'accès.
- **L'émulateur est en UTC** : à 00:11 en France le 8 octobre, l'app marque le 7 comme
  aujourd'hui. Régler l'émulateur sur Europe/Paris pour les prochains tests.
- **Agendas du compte A** (`calendarList`, 23:48:33) : un seul `FamilyPlanner_Config`, un seul
  `FamilyPlanner_Holidays`, un calendrier de famille, et l'agenda public des jours fériés français.
  Pas de doublon : l'assistant n'a tourné qu'une fois.
- **Les agendas étaient en UTC**, y compris l'agenda principal : c'était le fuseau du compte de
  test. Ils ont été passés en Europe/Paris avant de rejouer S7.
- **`calendarList` appelé 3 fois en une seconde** à la connexion (`isFirstLaunch` dans
  `resolveAppUser`, puis dans `decideNavigation`, puis recherche de la config). Non bloquant ;
  disparaît avec Créer / Rejoindre (v3).
- **B10 cohérent** : de nombreux `loadConfig`, jamais de ligne `cacheConfig:`.
- **Multi-sélection, B25 confirmé** : le bouton « + » active ou désactive le mode multi-sélection
  (`MonthlyCalendarScreen.kt:126`). Une fois le mode actif, on sélectionne plusieurs jours, sur
  l'émulateur comme sur le smartphone ; « Valider » ne fait rien. Ergonomie : l'icône « + » fait
  penser à un ajout, et rien n'indique que le mode est actif. L'échec du premier essai sur le
  smartphone venait de là.
- **Rechargements de la config** : chaque écran d'administration crée son propre `AdminViewModel`
  (`hiltViewModel()` dans 5 écrans), qui recharge tout dans son `init`, soit environ 3 appels à
  l'API par écran ouvert. Non bloquant, à éviter dans la v3.
- **Signal 3 à 22:56:08** (`Wrote stack traces to tombstoned`) : blocage de l'app (ANR) possible,
  non vérifié (filtre `tag:ActivityManager message:ANR` sans `package:mine`).
- **Hors app** : le Layout Inspector d'Android Studio plante sur les métadonnées Kotlin 2.4
  (`maximum supported version is 2.3.0`). L'app n'est pas en cause.

### À faire avant la campagne 2

1. Après chaque démarrage à froid de l'émulateur, réactiver la trace HTTP :
   `adb shell setprop log.tag.HttpTransport DEBUG`, puis `force-stop`. Pour vérifier,
   `adb shell getprop log.tag.HttpTransport` doit afficher `DEBUG`.
2. Régler l'émulateur sur le fuseau Europe/Paris (Paramètres → Système → Date et heure).
3. **Nettoyer le compte B** : supprimer dans Google Agenda web les agendas `FamilyPlanner_*` créés
   à S5. Sinon, B verra deux `FamilyPlanner_Config` une fois B04 corrigé.
4. Jouer S1 sur une app neuve (`adb uninstall`), puis S3, S6, S9, S11 à S13 et S15.
