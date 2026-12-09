# Vérification OAuth Google — dossier

Projet Cloud : `familyplanner-v2` (n° 647778264499). Un seul scope, **sensible** (pas restreint, donc pas de CASA) :
`https://www.googleapis.com/auth/calendar`.

## 1. Justification du scope (à coller dans la console, en anglais)

> Family planner is a family scheduling app (Android). Each family member signs in with Google; the schedule (day types, notes, shared holidays) is stored **in Google Calendar calendars owned by the family**, because the app has no server. The app therefore needs to manage calendars, not only events. Every call below is triggered by a visible user action.
>
> | Feature (user-facing) | Google Calendar API call |
> |---|---|
> | Create / rename / delete a family planning calendar (admin) | `calendars.insert`, `calendars.patch`, `calendars.delete` |
> | Find the family calendars and subscribe a member to them | `calendarList.list`, `calendarList.insert`, `calendarList.patch` |
> | Show, add, edit and delete day entries and notes | `events.list`, `events.get`, `events.insert`, `events.patch`, `events.delete` |
> | Import school and collective holidays into the shared "holidays" calendar (admin) | `events.insert`, `events.patch` |
> | Display French public holidays | `events.list` on the Google public-holidays calendar (`fr.french#holiday@group.v.calendar.google.com`) |
> | Give or remove a family member's access to a calendar (admin) | `acl.list`, `acl.insert`, `acl.delete` |
>
> **Why narrower scopes are not viable.** The app must (1) create, rename and delete calendars (`calendar.calendars`), (2) list and subscribe to calendars (`calendar.calendarlist`), (3) read and write their events (`calendar.events`), (4) manage who can access them (`calendar.acls`), and (5) read a calendar the app did not create (Google's public-holidays calendar). `calendar.app.created` cannot read the public-holidays calendar. `calendar.events` alone cannot create calendars or manage sharing. The set of granular scopes that covers all of this is equivalent to `calendar`, which is one consent for one coherent feature set rather than four.
>
> The app never reads, exports or transfers calendar data outside the user's device and Google account. There is no developer server.

**Point d'attention** : Google privilégie les scopes granulaires. Si le relecteur insiste, la solution de repli est de demander `calendar.calendars` + `calendar.calendarlist` + `calendar.events` + `calendar.acls` à la place de `calendar` (changement de code dans `AuthService.kt` / `AuthResults.kt` et nouveau consentement des membres). Vérifier d'abord que ces quatre scopes couvrent bien l'agenda des jours fériés.

## 2. Accès de test

À fournir dans la réponse (compte Google de test dédié, sans A2F bloquante) :

1. Installer l'appli (lien Play Store ou APK) sur Android 8.0+ avec les services Google Play.
2. Ouvrir l'appli, toucher **Se connecter avec Google**, choisir le compte de test.
3. Sur l'écran de consentement, **Afficher tous les services** si besoin, puis **Autoriser**.
4. Premier lancement : créer une famille (admin). L'écran Admin donne accès à la création d'agendas, aux congés collectifs et au partage.

Aucune vérification par téléphone ni paiement.

## 3. Script de la vidéo de démonstration (YouTube, non répertoriée)

Sous-titrer en anglais. Enregistrer sur le **vrai client OAuth** (package `io.github.mrlouix.familyplanner`), compte de test, écran de consentement visible.

1. **Consentement** : connexion, écran de consentement avec le scope déroulé et lisible (cliquer « Afficher tous les services »), l'ID client visible. Autoriser.
2. **Création d'agenda** : l'admin crée la famille → montrer l'agenda « FamilyPlanner » qui apparaît dans Google Agenda (web, même compte).
3. **Lecture/écriture d'événements** : ajouter un type de journée et une note dans l'app → les voir dans Google Agenda ; modifier puis supprimer → constater la modification puis la disparition côté Google Agenda.
4. **Renommer / supprimer un agenda** : refléter le changement dans Google Agenda.
5. **Congés collectifs et jours fériés** : importer les vacances scolaires (zone) → événements dans l'agenda « Congés collectifs » ; montrer les jours fériés affichés dans le planning.
6. **Partage** : l'admin ajoute un membre → montrer l'entrée dans *Paramètres et partage* de l'agenda côté Google Agenda, puis le retrait.
7. **Révocation** : retirer l'accès sur myaccount.google.com/permissions (optionnel, rassure sur la suppression).

Rappel « Live Apps » : si l'appli est déjà *En production*, ne pas déployer de scope non vérifié en production ; enregistrer avec le même projet/client sans changer le statut de publication.

## 4. Réponse à l'e-mail de Google

Voir le brouillon fourni dans la conversation ; remplacer les champs `[...]` par le lien de la vidéo, le compte de test et l'URL de la politique de confidentialité.

## 5. Check-list avant envoi

- [ ] Scope de la console = `SCOPE_CALENDAR` dans `AuthResults.kt`, sans scope en plus.
- [ ] Politique de confidentialité publiée avec la version du 9 décembre 2026 et URL identique dans la console (voir `tools/build_site.sh` / GitHub Pages).
- [ ] Vidéo publique ou non répertoriée, consentement lisible, effets visibles dans Google Agenda.
- [ ] Compte de test fonctionnel.
