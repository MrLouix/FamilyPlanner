# Fiche Play Console — Family planner

Aide-mémoire pour créer et publier l'appli. Les réponses déduites du code sont marquées
**(à vérifier)** : relisez-les dans la Console avant de valider. Les textes de la fiche Store sont
dans [fastlane/metadata/android/](../fastlane/metadata/android/).

Sources analysées : `app/src/main/AndroidManifest.xml`, `gradle/libs.versions.toml`, le code
réseau (`GoogleCalendarRepositoryImpl`, `AuthResults.kt`) et [PRIVACY.md](../PRIVACY.md).
Le manifeste **fusionné** n'a pas pu être généré (pas de SDK Android dans l'environnement de
rédaction) : lancez `./gradlew :app:processReleaseMainManifest` puis ouvrez le fichier
`AndroidManifest.xml` sous `app/build/intermediates/` pour confirmer l'absence de
`com.google.android.gms.permission.AD_ID` (voir « Identifiant publicitaire »).

## Faits relevés dans le code

| Élément | Valeur |
|---|---|
| `applicationId` | `io.github.mrlouix.familyplanner` (le `namespace` du code reste `com.familyplanner`) |
| Permissions déclarées | `INTERNET`, `ACCESS_NETWORK_STATE` |
| Services de premier plan | aucun |
| Micro, caméra, localisation, contacts, SMS, stockage | aucun |
| SDK de pub, Firebase, Crashlytics, Analytics, Sentry | aucun (d'après `libs.versions.toml`) **(à vérifier)** |
| Réseau | API Google Calendar (`googleapis.com`), authentification Google (Credential Manager) |
| Scope OAuth | `https://www.googleapis.com/auth/calendar` (**sensible**) |
| Sauvegarde Android | désactivée (`allowBackup=false`, règles d'extraction vides) |
| Achats intégrés | aucun |

## 1. Checklist, dans l'ordre de la Console

- [ ] **Compte développeur** (25 $, une fois). Compte personnel récent : test fermé obligatoire (étape 6).
- [ ] **Clé d'envoi** créée sur votre machine et sauvegardée hors du PC ([README](../README.md#publier-sur-le-play-store)).
- [ ] **Créer l'appli** : nom « Family planner », langue par défaut français (France), type *Application*, *Gratuite*.
- [ ] **Google Cloud : écran de consentement OAuth.** Le scope `calendar` est sensible. Publier l'écran en
      production, renseigner la politique de confidentialité et le domaine, et déposer la demande de
      **vérification** (vidéo de démonstration, justification du scope). Sans vérification : écran
      « Application non validée » et limite de 100 utilisateurs. À lancer tôt, la validation prend du temps.
- [ ] **Contenu de l'appli** : toutes les déclarations de la section 2.
- [ ] **Fiche Store principale** : copier titre, description courte, description complète, icône 512,
      feature graphic et captures depuis `fastlane/`. Ajouter la fiche en anglais (en-US), en
      précisant que l'appli n'existe pour l'instant qu'en français.
- [ ] **Test interne** : tout premier AAB envoyé à la main (`tools/release.sh v1.0`, puis dépôt dans la Console).
- [ ] **Client OAuth Android** : après le premier envoi, relever le SHA-1 de *Intégrité de l'application >
      Signature d'application* et l'enregistrer dans la Google Cloud Console. Sans lui, la connexion Google
      échoue sur les installations du Store.
- [ ] **Test fermé** : au moins **12 testeurs** inscrits pendant **14 jours d'affilée** (compte personnel récent).
      Créer une liste d'e-mails ou un groupe Google, envoyer le lien d'inscription.
- [ ] **Demande d'accès à la production** (questions de la section 3).
- [ ] **Production**.

## 2. Réponses aux déclarations

### Politique de confidentialité
URL : `https://<utilisateur>.github.io/FamilyPlanner/privacy/` (page générée par le bloc site ; tant
qu'elle n'existe pas, utiliser l'URL brute de `PRIVACY.md` sur GitHub).

### Accès à l'appli
Une **connexion Google est nécessaire** : tout le contenu est derrière. Choisir « Tout ou partie des
fonctionnalités est restreint » et fournir un **compte Google de test** (adresse + mot de passe) avec
une famille déjà créée, pour que le relecteur voie la vue mensuelle. Prévoir une authentification
sans double facteur sur ce compte. **(à vérifier)**

### Annonces
**Non**, l'appli ne contient pas de publicité.

### Identifiant publicitaire
**Non**, l'appli n'utilise pas d'identifiant publicitaire. Aucune dépendance de publicité ou de mesure
n'est déclarée, mais `play-services-auth` et les bibliothèques Google tirent des dépendances
transitives : confirmer dans le manifeste fusionné (voir plus haut) que `AD_ID` est absent. Si elle
apparaît, la déclarer, ou la retirer avec
`<uses-permission android:name="com.google.android.gms.permission.AD_ID" tools:node="remove" />`.
**(à vérifier)**

### Classification du contenu (questionnaire IARC)
Catégorie : *Utilitaire / Productivité*. Réponses attendues : **non** à violence, sexualité, langage
grossier, drogues, jeux d'argent, contenu généré par les utilisateurs partagé publiquement, partage de
position, achats numériques et accès libre à Internet. Les membres d'une famille se partagent des
agendas : si le questionnaire demande si des utilisateurs *peuvent interagir ou échanger du contenu*,
répondre **oui** (notes dans un agenda partagé avec des personnes choisies). **(à vérifier)**

### Public cible
**18 ans et plus** (choix retenu). L'appli ne doit pas « attirer les enfants » : ne pas cocher les
tranches d'âge inférieures, ce qui évite le programme Familles.

### Sécurité des données
| Donnée | Collectée ? | Partagée ? | Chiffrée en transit | Suppression |
|---|---|---|---|---|
| Adresse e-mail, nom, photo de profil (compte Google) | Oui, fournie via Google Sign-In | Non | Oui (HTTPS) | Déconnexion, ou retrait de l'accès sur myaccount.google.com |
| Événements du calendrier (type de journée, notes) | Oui, stockés dans Google Calendar de l'utilisateur | Avec les membres choisis par l'utilisateur | Oui (HTTPS) | Suppression des agendas dans Google Agenda |
| Adresses e-mail des membres de la famille | Oui, saisies par l'utilisateur et stockées dans l'agenda de configuration | Avec les membres de la famille | Oui | Idem |
| Cache local | Non « collecté » : reste sur l'appareil | Non | Sans objet | Effacé à la déconnexion |

Les données sont **traitées dans le compte Google de l'utilisateur** : le développeur n'a aucun serveur
et ne reçoit rien. Si le formulaire exige une catégorie, déclarer *Infos personnelles > Adresse e-mail*
et *Activité dans l'appli* comme « collectées, non partagées avec des tiers, fonctionnalité de l'appli,
facultatif : non ». Cocher « Les données sont chiffrées en transit » et « Les utilisateurs peuvent
demander la suppression ». **(à vérifier)**

### Services de premier plan
Aucun : ne rien déclarer.

### Autorisations sensibles
Aucune (`INTERNET` et `ACCESS_NETWORK_STATE` sont des autorisations normales).

### Applis gouvernementales, fonctionnalités financières, santé, actualités
**Non** à chacune.

### Catégorie, tags, contact, site
- Catégorie : *Productivité* (ou *Style de vie*). Tags : *Calendrier*, *Famille*, *Planification*.
- E-mail de contact public : `2ee3m3x0v@mozmail.com`.
- Site web : `https://<utilisateur>.github.io/FamilyPlanner/` (bloc site).

## 3. Journal du test fermé

À remplir pendant les 14 jours, la demande d'accès à la production pose ces questions.

| Date | Testeurs inscrits | Retours reçus | Corrections faites |
|---|---|---|---|
| | | | |

Questions habituelles : comment avez-vous recruté vos testeurs ? quels retours avez-vous reçus ?
qu'avez-vous corrigé ? en quoi l'appli est-elle prête pour la production ?

## 4. Mises à jour

1. Augmenter `versionCode` et `versionName` dans `app/build.gradle.kts`.
2. Ajouter `changelogs/<versionCode>.txt` en fr-FR et en-US.
3. Fusionner, puis `git tag vX.Y.Z && git push origin vX.Y.Z`.
4. Attendre la CI verte (Release en brouillon), puis lancer `tools/release.sh vX.Y.Z` sur votre machine.
5. Envoyer l'AAB dans la Console.

## 5. Anglais

L'appli n'existe qu'en français. Quand la version anglaise sera prête : ajouter les ressources
`values-en`, des captures en-US dans `fastlane/metadata/android/en-US/images/phoneScreenshots/`,
puis retirer la mention « français seul » des descriptions et de `PRIVACY.en.md`.
