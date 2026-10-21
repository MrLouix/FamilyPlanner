# Synchronisation FamilyPlanner → Google Sheet

Script **Google Apps Script** attaché à un Google Sheet, qui exporte les saisies de
l'application FamilyPlanner vers une feuille mensuelle, dans un **sens unique** :
des agendas Google Calendar (source de vérité) vers la feuille. Aucune modification
de la feuille n'est renvoyée vers les agendas.

Utile pour produire des **extraits PDF** (Fichier → Télécharger → PDF depuis la feuille).

## Contenu

- `Code.gs` : le script complet (lecture des agendas, décodage de la configuration,
  écriture de la feuille mensuelle avec couleurs, week-ends, jours spéciaux, légende).

## Installation (une seule fois, aucune infra)

1. Créez un Google Sheet vide.
2. Dans le Sheet : **Extensions → Apps Script**.
3. Copiez le contenu de `Code.gs` dans `Code.gs` de l'éditeur, puis enregistrez.
4. Ajoutez le service **Calendar** : dans l'éditeur, icône « Services » à gauche
   → **+** → *Google Calendar API* → Ajouter.
5. Fermez et rouvrez le Sheet : le menu **FamilyPlanner** apparaît.

## Utilisation

1. Onglet **Paramètres** (créé automatiquement) :
   - **Id agenda config** : détecté automatiquement si vous avez accès à l'agenda
     « FamilyPlanner – \<famille\> – config ». Sinon, ouvrez [Google Agenda](https://calendar.google.com),
     paramètres de l'agenda de config → « Intégrer l'agenda » → copiez l'ID (…@group.calendar.google.com).
   - **Mois (AAAA-MM)** : le mois à exporter.
   - **Id agenda jours fériés (facultatif)** : par défaut, celui de la configuration FamilyPlanner.
   - **Afficher les notes / codes de type** : `oui` ou `non`.
2. Menu **FamilyPlanner → Synchroniser le mois**.
3. La feuille **Mois AAAA-MM** est reconstruite : un jour par ligne, une colonne par
   agenda de membre, fond de la couleur du type de journée, week-ends grisés,
   jours fériés et congés dans la colonne « Spécial », légende des types actifs.

## Autorisations

Au premier lancement, Google demande l'autorisation de lecture de vos agendas
(scope `https://www.googleapis.com/auth/calendar.readonly` pour la config et les
saisies — le script n'écrit jamais dans Calendar). Comme l'application, le script
ne voit que les agendas partagés avec le compte Google connecté.

## Limites

- La synchronisation est **à la demande** (menu), pas continue. Une saisie faite
  dans l'appli n'apparaît qu'après un nouveau « Synchroniser le mois ».
- Un agenda de membre, de congés ou de jours fériés **illisible** (supprimé, ou non
  partagé avec le compte du script : Google répond « Not Found » dans les deux cas) est
  ignoré : sa colonne porte la mention « (inaccessible) » et il est listé à la fin de la
  synchro. Menu **FamilyPlanner → Vérifier les accès** pour le diagnostic. Seul l'agenda
  de config reste indispensable.
- La feuille mensuelle est **écrasée** à chaque synchronisation : n'y stockez rien.
- Les quotas Apps Script (6 min/exécution, volumes d'appels) sont largement
  suffisants pour un mois et quelques agendas.

## Dépannage : « Not Found » sur un agenda que vous voyez

Google répond « Not Found » quand **le compte qui exécute le script** n'a pas accès à
l'agenda. Avec plusieurs comptes Google connectés dans le navigateur, Apps Script
s'exécute sous le compte **par défaut** (le premier connecté), même si le Sheet est
ouvert depuis un autre compte. Le message d'erreur indique ce compte et les agendas
de config qu'il voit. Solution : ouvrez le Sheet dans une fenêtre de navigation
privée connectée uniquement au bon compte, puis relancez (et réautorisez) le script.
