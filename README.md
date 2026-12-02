# FamilyPlanner

Application Android (et [de bureau](#application-de-bureau-windows-macos-linux)) pour partager, en famille, des calendriers où l'on indique pour chaque jour un
**type de journée** (« Télétravail », « Congé », « Matin travail »…) avec une note facultative.

Il n'y a ni serveur ni base de données : tout est stocké dans des agendas **Google Calendar**, que
les membres peuvent aussi consulter dans Google Agenda.

> **Statut : prototype v3.** Le code a été réécrit selon la spécification
> [docs/FamilyPlanner_v3.md](docs/FamilyPlanner_v3.md), dans l'ordre de réécriture du
> [plan de vérification](docs/PLAN_VERIFICATION.md) : modèle et exécuteur d'appels, Créer /
> Rejoindre et session, feuille du jour, multi-sélection, administration, récapitulatif et hors
> ligne. Il compile, ses tests unitaires et la lint passent. Les scénarios du §14.2 restent à jouer
> sur deux appareils. [L'état d'avancement](docs/ETAT_AVANCEMENT.md) décrit l'ancien code.

## Principes

- **Robustesse avant polyvalence** : peu de fonctionnalités, mais fiables. Ce qui n'est pas dans
  la spec est hors périmètre.
- **Google Calendar est la seule source de vérité.** Le cache local sert uniquement à l'affichage
  hors ligne (lecture seule).
- **Les droits sont les partages Google** : l'application ne peut pas accorder plus que Google.
- Distribution en **APK** pour la famille, et sur le **Play Store** (voir [Publier sur le Play Store](#publier-sur-le-play-store)).

## Stack

Kotlin · Jetpack Compose + Material 3 · MVVM + Repository · Hilt (KSP) · Coroutines/Flow ·
Navigation Compose · Credential Manager + AuthorizationClient · client Java Google Calendar v3 ·
kotlinx.serialization · DataStore.

Build : AGP 9.4 (Kotlin intégré), Gradle 9.8, Kotlin 2.4. Les versions sont centralisées dans
[gradle/libs.versions.toml](gradle/libs.versions.toml). Les choix sont justifiés dans la spec, §13.1.

## Prérequis

| Outil | Version |
|---|---|
| Android Studio | Version récente compatible avec AGP 9.4 |
| JDK | 17 ou plus (le JDK embarqué d'Android Studio convient) |
| Android SDK | Plateforme 37 (compileSdk). Gradle l'installe automatiquement si les licences SDK sont acceptées. |
| Appareil | Android 8.0 (API 26) ou plus, avec les services Google Play |

## Configuration Google Cloud (une seule fois)

L'application appelle directement l'API Google Calendar au nom de chaque membre. Google exige
qu'elle soit déclarée dans un projet Google Cloud : ce projet n'héberge rien et n'est pas facturé.
Le développeur le configure une seule fois pour toute la famille ; les membres n'ont rien à faire.

### Comment les pièces s'emboîtent

```
Téléphone                                   Google
1. Credential Manager ── Web Client ID ───▶ « Qui es-tu ? » (vérifie package + SHA-1)
                      ◀── jeton d'identité (email)
2. AuthorizationClient ── scope calendar ─▶ écran de consentement
                      ◀── access token
3. API Calendar ──────── Bearer token ────▶ lecture/écriture des agendas
```

| Élément de la console | Rôle |
|---|---|
| API Calendar activée | Autorise le projet à appeler l'API. |
| Écran de consentement | Ce que voit le membre : « FamilyPlanner veut accéder à votre agenda ». |
| Client OAuth Android | Prouve que la demande vient bien de cet APK (package + clé de signature). |
| Client OAuth Web | Destinataire du jeton d'identité ; exigé par Credential Manager. |

### 1. Projet et API

1. Dans la [console Google Cloud](https://console.cloud.google.com), sélecteur de projet →
   **Nouveau projet** (par exemple « FamilyPlanner »).
2. **API et services → Bibliothèque** → « Google Calendar API » → **Activer**.

### 2. Écran de consentement

Dans **Google Auth Platform** (anciennement « Écran de consentement OAuth ») :

- **Branding** : nom de l'application, e-mail d'assistance, e-mail du développeur.
- **Audience** : type **Externe** (« Interne » est réservé aux organisations Google Workspace),
  puis **Publier l'application** pour passer en **En production**.
- **Accès aux données** : ajouter le scope `https://www.googleapis.com/auth/calendar`.

Ne **pas** demander la vérification Google : elle exige politique de confidentialité, domaine et
vidéo de démonstration, ce qui est disproportionné pour une famille. Sans vérification :

- chaque membre voit une fois « Google n'a pas validé cette application » : cliquer sur
  *Paramètres avancés* puis *Accéder à FamilyPlanner (non sécurisé)* ;
- 100 utilisateurs au maximum.

Le mode *Test* est à éviter : chaque membre doit y être inscrit comme utilisateur test, et les
autorisations expirent au bout de 7 jours.

### 3. Client OAuth « Android »

**Identifiants** (ou **Google Auth Platform → Clients**) → **Créer un ID client OAuth** → type
**Android** :

- **Nom du package** : `com.familyplanner` (le `applicationId` de
  [app/build.gradle.kts](app/build.gradle.kts)).
- **Empreinte SHA-1** de la clé qui signe l'APK. Google refuse la connexion si l'APK est signé par
  une autre clé.

```bash
./gradlew signingReport   # relever la ligne SHA1 de la variante debug
```

Ou avec `keytool` (fourni avec le JDK, par exemple dans
`C:\Program Files\Android\Android Studio\jbr\bin\`) :

```powershell
keytool -list -v -keystore "$env:USERPROFILE\.android\debug.keystore" -alias androiddebugkey -storepass android
```

Il faut un client Android **par clé** :

- **debug** : la clé est propre à chaque poste. Développer sur un autre PC impose un client
  supplémentaire avec son SHA-1.
- **release / Play Store** : avec Play App Signing, Google re-signe l'application avec **sa propre
  clé**. Il faut un client Android avec le SHA-1 de **Play Console > Intégrité de l'application >
  Signature d'application** (c'est lui que les utilisateurs du Store verront), et éventuellement un
  autre avec le SHA-1 de la clé d'envoi pour tester un AAB signé en local.

### 4. Client OAuth « Application Web »

Même menu, type **Application Web**. Donner un nom et ne rien renseigner d'autre (ni origines, ni
URI de redirection). Copier l'**ID client** (`….apps.googleusercontent.com`) : c'est le
`WEB_CLIENT_ID` de la [configuration locale](#configuration-locale). Le code secret est inutile et
ne doit pas être copié dans le projet.

Ce client « Web » ne correspond à aucun serveur : Credential Manager exige un `serverClientId`,
qui est le destinataire du jeton d'identité.

> Les clients Android et Web doivent appartenir **au même projet**.

> Signez toujours l'APK release avec **la même clé**, conservée en lieu sûr hors du dépôt.
> Sans elle, la connexion Google échoue et les mises à jour ne s'installent plus.

### Erreurs fréquentes

| Symptôme | Cause probable |
|---|---|
| « Developer console is not set up correctly » (28444) ou `DEVELOPER_ERROR` | SHA-1 ou package non enregistré, ou `WEB_CLIENT_ID` issu d'un autre projet. |
| La connexion marche en debug mais pas avec l'APK distribué | SHA-1 de la clé release non enregistré. |
| « Accès bloqué » / `403 access_denied` à la connexion | Projet resté en mode *Test*, membre absent des utilisateurs test. |
| Erreur 403 sur les appels Calendar | API Calendar non activée dans ce projet. |
| Erreur juste après la création d'un client | Délai de propagation : patienter quelques minutes. |

## Configuration locale

Créer (ou compléter) `local.properties` à la racine. Ce fichier n'est jamais versionné.

```properties
sdk.dir=C\:/Users/<vous>/AppData/Local/Android/Sdk
WEB_CLIENT_ID=123456789-abcdef.apps.googleusercontent.com
```

Sans `WEB_CLIENT_ID`, le build réussit avec un avertissement, mais la connexion Google échoue.

## Compiler et tester

```bash
./gradlew assembleDebug        # APK debug : app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # tests unitaires
```

La release est signée avec la clé d'envoi si `keystore.properties` existe (voir
[Publier sur le Play Store](#publier-sur-le-play-store)) ; sinon elle reste non signée.

### Baseline Profile (performances au démarrage)

Le profil `app/src/release/generated/baselineProfiles/` liste le code à compiler dès
l'installation (démarrage, connexion, vue mensuelle). Il ne s'applique qu'aux builds non
débogables : en debug, Compose reste lent au premier affichage, c'est normal.

À régénérer quand les écrans principaux changent, avec un émulateur Android 13+ connecté dont le
compte Google a déjà autorisé l'application et appartient à une famille :

```bash
./gradlew :app:generateBaselineProfile   # environ 10 minutes
```

Pour juger des performances, installer la variante optimisée (signée avec la clé debug) :
`./gradlew :app:installBenchmarkRelease`.

## Installer sur un smartphone

L'APK produit par `assembleDebug` est signé avec la clé **debug** du poste de compilation ; c'est
la même clé que celle enregistrée dans la [console Google Cloud](#3-client-oauth-android), donc la
connexion Google fonctionne. Il n'est pas destiné à être redistribué largement — pour la famille,
cela suffit en attendant la signature release.

### 1. Produire l'APK

```bash
./gradlew assembleDebug
```

Le fichier est généré dans `app/build/outputs/apk/debug/app-debug.apk`.

### 2. Transférer l'APK sur le téléphone

Au choix :

- **Câble USB** : brancher le téléphone en mode *Transfert de fichiers* et copier `app-debug.apk`
  dans `Download/`.
- **Cloud** : déposer l'APK sur Google Drive / Dropbox / un lien de partage et le télécharger
  depuis le téléphone.
- **adb** (si [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools)
  est installé et le [débogage USB activé](https://developer.android.com/studio/debug/dev-options)
  sur le téléphone) :

  ```bash
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```

  `-r` réinstalle par-dessus une version précédente en conservant les données. En cas d'erreur
  `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, l'APK est signé par une autre clé : désinstaller d'abord
  l'application existante (`adb uninstall com.familyplanner`).

### 3. Installer sur le téléphone

Hors `adb`, Android bloque par défaut l'installation d'APK hors Play Store :

1. Ouvrir l'APK depuis le gestionnaire de fichiers (par exemple *Fichiers* → `Download` →
   `app-debug.apk`).
2. À la première tentative, Android propose **Paramètres → Autoriser cette source** pour
   l'application depuis laquelle on ouvre l'APK (Fichiers, Chrome, Drive…). Activer l'autorisation
   puis revenir.
3. Confirmer **Installer**. Play Protect peut afficher un avertissement : choisir **Installer
   quand même**.

### Mettre à jour

Réinstaller le nouvel APK par-dessus l'ancien suffit **si** il est signé avec la même clé debug
(donc produit depuis le même poste). Depuis un autre PC, la clé change : désinstaller d'abord
l'application sur le téléphone, sinon l'installation est refusée.

## Application de bureau (Windows, macOS, Linux)

Le module `desktop/` est la même application en fenêtre : il compile directement le code de
`app/` (modèles, dépôts, ViewModels, écrans Compose) avec Compose Multiplatform. Seuls les
fichiers propres à Android sont remplacés (fichiers `Desktop*.kt`, mêmes noms de classes) :

| Android (`app/`) | Bureau (`desktop/`) |
|---|---|
| Credential Manager + AuthorizationClient | Connexion dans le navigateur (OAuth « application de bureau », PKCE, port local) |
| DataStore | `preferences.json` |
| `ConnectivityManager` | Requête légère vers Google toutes les 15 s |
| Hilt | `DesktopAppGraph` (mêmes classes, construites à la main) |
| Geste retour | Touche Échap |
| Feuille de partage | Invitation copiée dans le presse-papiers, ou envoyée par la messagerie |

Les fichiers exclus sont listés dans [desktop/build.gradle.kts](desktop/build.gradle.kts). Un
fichier d'`app/` qui utilise une API Android doit y être ajouté et avoir son équivalent bureau :
sinon `:desktop` ne compile plus, et la CI le signale.

### Client OAuth « Application de bureau »

Dans le même projet Google Cloud : **Identifiants → Créer un ID client OAuth** → type
**Application de bureau**. Copier l'ID client et le code secret dans `local.properties` :

```properties
DESKTOP_CLIENT_ID=123456789-xyz.apps.googleusercontent.com
DESKTOP_CLIENT_SECRET=GOCSPX-…
```

Pour Google, le « secret » d'un client de bureau n'est pas confidentiel : il est livré avec
l'application, et c'est PKCE qui protège l'échange. Il reste hors du dépôt par principe. En CI,
les mêmes valeurs sont lues dans les secrets `DESKTOP_CLIENT_ID` et `DESKTOP_CLIENT_SECRET` du
dépôt (**Settings → Secrets and variables → Actions**).

À la connexion, le navigateur s'ouvre (choix du compte, consentement), puis l'application
reprend la main. Le jeton de rafraîchissement est conservé dans le dossier de l'utilisateur
(`%LOCALAPPDATA%\FamilyPlanner` sous Windows), avec le cache hors ligne : la connexion est
silencieuse aux démarrages suivants. « Se déconnecter » efface ces fichiers.

### Lancer, tester, empaqueter

```bash
./gradlew :desktop:run                 # lancer l'application
./gradlew :desktop:test                # tests du bureau + tests unitaires de app/ (code partagé)
./gradlew :desktop:packageExe          # installateur Windows (.exe), à lancer sous Windows
./gradlew :desktop:createDistributable # version portable : desktop/build/compose/binaries/main/app/
```

L'installateur embarque Java : rien d'autre à installer. Il s'installe pour l'utilisateur
courant, sans droits d'administrateur. Windows SmartScreen avertit au premier lancement, car
l'installateur n'est pas signé : *Informations complémentaires* → *Exécuter quand même*.

La [CI](.github/workflows/ci.yml) produit à chaque push l'installateur `.exe`, le `.msi` et une
archive portable (artefact **FamilyPlanner-windows** de l'exécution GitHub Actions).

## Structure

```
app/src/main/java/com/familyplanner/
├── data/          # modèles, repositories (Google Calendar, config, auth), cache
├── di/            # modules Hilt, gestion du token d'accès
├── navigation/    # graphe de navigation
├── platform/      # types et fonctions propres à la plateforme (équivalents dans desktop/)
└── ui/            # écrans Compose : auth, calendar, event, summary, admin, theme
desktop/           # application de bureau : remplacements des fichiers Android, packaging
docs/
├── FamilyPlanner_v3.md    # spécification fonctionnelle et technique
├── ETAT_AVANCEMENT.md     # état du code, défauts connus (B01…B28)
└── PLAN_VERIFICATION.md   # plan de vérification et de debug
```

## Licence

MIT. Voir [LICENSE](LICENSE).

## Publier sur le Play Store

La fiche (textes, icône, captures) vit dans [fastlane/metadata/android/](fastlane/metadata/android/),
au format fastlane, sans installer fastlane. `bash tools/check_fastlane.sh` vérifie les limites de
la Play Console (lancé aussi par la CI). Politique de confidentialité : [PRIVACY.md](PRIVACY.md)
([en](PRIVACY.en.md)).

### Clé d'envoi (une seule fois, sur votre machine)

```bash
keytool -genkeypair -v -keystore ~/cles/familyplanner-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
cp keystore.properties.example keystore.properties   # puis renseigner les valeurs
```

`keystore.properties` et le `.jks` sont ignorés par git : la clé ne quitte jamais votre machine
(aucun secret de signature dans GitHub). **Sauvegardez le `.jks` et ses mots de passe hors du PC.**

### Publier une version

1. Augmenter `versionCode` et `versionName` dans `app/build.gradle.kts`.
2. Écrire `fastlane/metadata/android/{fr-FR,en-US}/changelogs/<versionCode>.txt` (500 caractères au plus).
3. Fusionner, puis taguer et pousser : `git tag vX.Y.Z && git push origin vX.Y.Z`
   (le tag doit valoir `v` + `versionName`).
4. La CI ([release.yml](.github/workflows/release.yml)) lance lint, tests, AAB non signé, contrôle de la
   fiche et de la cohérence tag / version / changelogs, puis crée une **Release en brouillon**.
5. Une fois la CI verte, sur votre machine, sur le tag : `tools/release.sh vX.Y.Z` fabrique l'AAB
   signé et le joint à la Release.
6. Envoyer l'AAB dans la Play Console. **Le tout premier AAB s'envoie toujours à la main.**

Aucun APK signé n'est joint à la Release : avec Play App Signing il entrerait en conflit avec la
version du Store.
