<p align="center">
  <img src="fastlane/metadata/android/fr-FR/images/icon.png" alt="Family planner" width="120">
</p>

<h1 align="center">Family planner</h1>

<p align="center">
  Le planning de la famille : qui télétravaille, qui est en congé, jour par jour,<br>
  rangé dans vos agendas <strong>Google Calendar</strong>.
</p>

<p align="center">
  <a href="https://mrlouix.github.io/FamilyPlanner/">Site</a> ·
  <a href="https://play.google.com/apps/testing/io.github.mrlouix.familyplanner">Rejoindre la bêta</a> ·
  <a href="PRIVACY.md">Confidentialité</a> ·
  <a href="LICENSE">Licence MIT</a>
</p>

<p align="center">
  <img src="fastlane/metadata/android/fr-FR/images/phoneScreenshots/2.png" alt="Vue mensuelle" width="190">
  <img src="fastlane/metadata/android/fr-FR/images/phoneScreenshots/3.png" alt="Saisie du jour" width="190">
  <img src="fastlane/metadata/android/fr-FR/images/phoneScreenshots/4.png" alt="7 prochains jours" width="190">
  <img src="fastlane/metadata/android/fr-FR/images/phoneScreenshots/1.png" alt="Connexion" width="190">
</p>

Chaque membre de la famille indique, pour chaque jour, un **type de journée** (« Télétravail »,
« Congé », « Matin travail »…) avec une note facultative. Il n'y a **ni serveur, ni base de données,
ni publicité** : tout est stocké dans des agendas Google Calendar, que les membres peuvent aussi
consulter dans Google Agenda.

> L'application est pour l'instant disponible **en français uniquement**. Une version anglaise
> arrive prochainement.

## Fonctions

- **Vue mensuelle** : chaque jour est découpé en bandes colorées, une par calendrier, pour voir d'un
  coup d'œil qui fait quoi.
- **Saisie rapide** : touchez un jour, choisissez le type, ajoutez une note. Un appui long permet de
  remplir plusieurs jours d'un coup.
- **Types de journée libres** : nom, code court et couleur, communs à tous les calendriers ou propres
  à l'un d'eux.
- **Jours fériés, congés collectifs et vacances scolaires** par zone.
- **Récapitulatif des 7 prochains jours.**
- **Mode hors ligne** en lecture : les derniers jours chargés restent consultables.
- **Droits = partages Google Agenda** : un membre ne peut jamais faire plus que ce que Google lui
  autorise.

Principes : Google Calendar est la seule source de vérité (le cache local ne sert qu'à l'affichage
hors ligne), et peu de fonctions, mais fiables.

## Démarrer

1. **Installer l'application** : [rejoindre la bêta sur Google Play](https://play.google.com/apps/testing/io.github.mrlouix.familyplanner),
   ou installer un APK ([voir plus bas](#installer-un-apk)). Android 8.0 (API 26) ou plus, avec les
   services Google Play.
2. **Se connecter** avec son compte Google.
3. **Créer sa famille**, ou rejoindre celle d'un proche.
4. Choisir ses calendriers et ses types de journée, puis remplir le planning.

Vos données restent dans vos agendas Google : voir la [politique de confidentialité](PRIVACY.md).

## Pour les développeurs

Kotlin · Jetpack Compose + Material 3 · MVVM + Repository · Hilt (KSP) · Coroutines/Flow ·
Navigation Compose · Credential Manager + AuthorizationClient · client Java Google Calendar v3 ·
kotlinx.serialization · DataStore. Build : AGP 9.4, Gradle 9.8, Kotlin 2.4 (versions centralisées dans
[gradle/libs.versions.toml](gradle/libs.versions.toml)). La spécification fonctionnelle et technique
est dans [docs/FamilyPlanner_v3.md](docs/FamilyPlanner_v3.md).

```
app/src/main/java/com/familyplanner/
├── data/          # modèles, repositories (Google Calendar, config, auth), cache
├── di/            # modules Hilt, gestion du token d'accès
├── navigation/    # graphe de navigation
├── platform/      # types et fonctions propres à la plateforme (équivalents dans desktop/)
└── ui/            # écrans Compose : auth, calendar, event, summary, admin, theme
desktop/           # application de bureau : remplacements des fichiers Android, packaging
fastlane/          # fiche Play Store (textes, icône, captures)
site/              # site GitHub Pages
tools/             # contrôle de la fiche, assemblage du site, publication d'une version
```

### Prérequis

| Outil | Version |
|---|---|
| Android Studio | Version récente compatible avec AGP 9.4 |
| JDK | 17 ou plus (le JDK embarqué d'Android Studio convient) |
| Android SDK | Plateforme 37.1 (compileSdk). Gradle l'installe si les licences sont acceptées. |
| Appareil | Android 8.0 (API 26) ou plus, avec les services Google Play |

### Configuration Google Cloud (une seule fois)

L'application appelle directement l'API Google Calendar au nom de chaque membre : Google exige
qu'elle soit déclarée dans un projet Google Cloud. Ce projet n'héberge rien et n'est pas facturé.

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
| Écran de consentement | Ce que voit le membre : « Family planner veut accéder à votre agenda ». |
| Client OAuth Android | Prouve que la demande vient bien de cette appli (package + clé de signature). |
| Client OAuth Web | Destinataire du jeton d'identité ; exigé par Credential Manager. |

**1. Projet et API.** Dans la [console Google Cloud](https://console.cloud.google.com), créer un
projet, puis **API et services → Bibliothèque → Google Calendar API → Activer**.

**2. Écran de consentement** (*Google Auth Platform*) : renseigner le *Branding* (nom, e-mails,
politique de confidentialité), choisir l'audience **Externe**, **publier l'application** (statut *En
production*) et ajouter le scope `https://www.googleapis.com/auth/calendar`. Le mode *Test* est à
éviter : les autorisations y expirent au bout de 7 jours.

Ce scope est **sensible**. Sans [vérification Google](https://support.google.com/cloud/answer/13463073)
(vidéo de démonstration, justification du scope), chaque membre voit une fois « Google n'a pas validé
cette application » (*Paramètres avancés* puis *Accéder à l'application*) et l'audience est limitée
à 100 utilisateurs. C'est acceptable pour un usage familial ; la vérification est recommandée pour
une diffusion sur le Play Store.

**3. Client OAuth « Android »** : type **Android**, avec le nom de package `io.github.mrlouix.familyplanner` et le
SHA-1 de la clé qui signe l'appli. Il faut un client **par clé** :

- **debug** : propre à chaque poste de développement. `./gradlew signingReport` donne la ligne SHA1.
- **Play Store** : Google re-signe l'application avec sa propre clé. Enregistrer le SHA-1 affiché
  dans *Play Console → Intégrité de l'application → Signature d'application*, et au besoin celui de
  la clé d'envoi pour tester un AAB signé localement.

**4. Client OAuth « Application Web »** : aucun champ à renseigner. Son ID client
(`….apps.googleusercontent.com`) est le `WEB_CLIENT_ID` de la configuration locale. Il doit
appartenir au **même projet** que les clients Android. Le code secret est inutile.

| Symptôme | Cause probable |
|---|---|
| `DEVELOPER_ERROR` / code 28444 | SHA-1 ou package non enregistré, ou `WEB_CLIENT_ID` d'un autre projet. |
| La connexion marche en debug mais pas en release | SHA-1 de la clé de release non enregistré. |
| « Accès bloqué » / `403 access_denied` | Projet resté en mode *Test*, membre absent des utilisateurs test. |
| Erreur 403 sur les appels Calendar | API Calendar non activée dans ce projet. |
| Erreur juste après la création d'un client | Délai de propagation : patienter quelques minutes. |

### Configuration locale

Créer (ou compléter) `local.properties` à la racine. Ce fichier n'est jamais versionné.

```properties
sdk.dir=C\:/Users/<vous>/AppData/Local/Android/Sdk
WEB_CLIENT_ID=123456789-abcdef.apps.googleusercontent.com
```

Sans `WEB_CLIENT_ID`, le build réussit avec un avertissement, mais la connexion Google échoue.

### Compiler et tester

```bash
./gradlew assembleDebug        # APK debug : app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # tests unitaires
```

Le **Baseline Profile** (`app/src/release/generated/baselineProfiles/`) accélère le démarrage des
builds non débogables. À régénérer quand les écrans principaux changent, avec un émulateur Android
13+ dont le compte Google a déjà autorisé l'application :
`./gradlew :app:generateBaselineProfile` (environ 10 minutes). Pour juger des performances :
`./gradlew :app:installBenchmarkRelease`.

### Installer un APK

L'APK `assembleDebug` est signé avec la clé **debug** du poste de compilation, celle enregistrée
dans la console Google Cloud : la connexion fonctionne. Il convient à un usage familial, pas à une
diffusion large.

- **Transfert** : câble USB (copier `app/build/outputs/apk/debug/app-debug.apk` dans `Download/`),
  lien Drive/Dropbox, ou `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
- **Installation** (hors `adb`) : ouvrir l'APK, autoriser la source (*Paramètres → Autoriser cette
  source*), puis *Installer* ; Play Protect peut avertir, choisir *Installer quand même*.
- **Mise à jour** : réinstaller par-dessus suffit si l'APK est signé avec la même clé (donc produit
  depuis le même poste). Sinon, désinstaller d'abord (`adb uninstall io.github.mrlouix.familyplanner`).

### Application de bureau (Windows, macOS, Linux)

Le module `desktop/` est la même application en fenêtre : il compile directement le code de `app/`
avec Compose Multiplatform, et remplace seulement les fichiers propres à Android (`Desktop*.kt`) :

| Android (`app/`) | Bureau (`desktop/`) |
|---|---|
| Credential Manager + AuthorizationClient | Connexion dans le navigateur (OAuth « application de bureau », PKCE, port local) |
| DataStore | `preferences.json` |
| `ConnectivityManager` | Requête légère vers Google toutes les 15 s |
| Hilt | `DesktopAppGraph` (mêmes classes, construites à la main) |
| Geste retour | Touche Échap |
| Feuille de partage | Invitation copiée dans le presse-papiers, ou envoyée par la messagerie |

Les fichiers exclus sont listés dans [desktop/build.gradle.kts](desktop/build.gradle.kts). Un fichier
d'`app/` qui utilise une API Android doit y être ajouté et avoir son équivalent bureau : sinon
`:desktop` ne compile plus, et la CI le signale.

**Client OAuth « Application de bureau »** (même projet Google Cloud) : copier l'ID client et le code
secret dans `local.properties` :

```properties
DESKTOP_CLIENT_ID=123456789-xyz.apps.googleusercontent.com
DESKTOP_CLIENT_SECRET=GOCSPX-…
```

Pour Google, le « secret » d'un client de bureau n'est pas confidentiel : il est livré avec
l'application et PKCE protège l'échange. Il reste hors du dépôt par principe ; en CI, il est lu dans
les secrets `DESKTOP_CLIENT_ID` et `DESKTOP_CLIENT_SECRET`. Le jeton de rafraîchissement est conservé
dans le dossier de l'utilisateur (`%LOCALAPPDATA%\FamilyPlanner` sous Windows) avec le cache hors
ligne ; « Se déconnecter » efface ces fichiers.

```bash
./gradlew :desktop:run                 # lancer l'application
./gradlew :desktop:test                # tests du bureau + tests unitaires de app/ (code partagé)
./gradlew :desktop:packageExe          # installateur Windows (.exe), à lancer sous Windows
./gradlew :desktop:createDistributable # version portable : desktop/build/compose/binaries/main/app/
```

L'installateur embarque Java et s'installe sans droits d'administrateur. SmartScreen avertit au
premier lancement (installateur non signé) : *Informations complémentaires → Exécuter quand même*.
La [CI](.github/workflows/ci.yml) construit l'installateur à chaque push ; elle ne le conserve en
artefact **FamilyPlanner-windows** que lors d'un lancement manuel (*Run workflow*), pour ménager le
quota de stockage.

### Publier sur le Play Store

La fiche (textes, icône, captures) est dans [fastlane/metadata/android/](fastlane/metadata/android/),
au format fastlane, sans installer fastlane : `bash tools/check_fastlane.sh` vérifie les limites de la
Play Console (lancé aussi par la CI). Les réponses aux déclarations de la Console sont dans
[docs/play-console.md](docs/play-console.md). Le [site](https://mrlouix.github.io/FamilyPlanner/) est
assemblé par `tools/build_site.sh` et publié par GitHub Pages.

**Clé d'envoi (une seule fois, sur votre machine)**

```bash
keytool -genkeypair -v -keystore ~/cles/familyplanner-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
cp keystore.properties.example keystore.properties   # puis renseigner les valeurs
```

`keystore.properties` et le `.jks` sont ignorés par git : la clé ne quitte jamais votre machine
(aucun secret de signature dans GitHub). **Sauvegardez le `.jks` et ses mots de passe hors du PC.**
Sans `keystore.properties`, la release reste non signée.

**Publier une version**

1. Augmenter `versionCode` et `versionName` dans `app/build.gradle.kts`.
2. Écrire `fastlane/metadata/android/{fr-FR,en-US}/changelogs/<versionCode>.txt` (500 caractères au plus).
3. Fusionner, puis taguer et pousser : `git tag vX.Y.Z && git push origin vX.Y.Z` (le tag doit valoir
   `v` + `versionName`).
4. La CI ([release.yml](.github/workflows/release.yml)) lance lint, tests, AAB non signé, contrôle de la
   fiche et de la cohérence tag / version / changelogs, puis crée une **Release en brouillon**.
5. Une fois la CI verte, sur votre machine, sur le tag : `tools/release.sh vX.Y.Z [piste]` fabrique l'AAB
   signé, vérifie la signature et le joint à la Release.
6. Si `playServiceAccount` est renseigné dans `keystore.properties`, le script envoie aussi l'AAB et les
   notes de version sur la piste choisie (`alpha`, le test fermé, par défaut ; `internal`, `beta`,
   `production`), avec `tools/play_upload.py`. `PLAY_STATUS=draft` crée la version sans la déployer.
   Sans ce réglage, envoyer l'AAB à la main dans la Play Console.
   **Le tout premier AAB s'envoie toujours à la main.**

**Envoi automatique (une seule fois)**

1. Créer un compte de service Google Cloud avec l'API *Google Play Android Developer* activée, puis
   l'inviter dans la Play Console (*Utilisateurs et autorisations*) avec le droit de publier sur les
   pistes visées pour FamilyPlanner.
2. Garder sa clé JSON hors du dépôt, avec le `.jks`, et ajouter `playServiceAccount=/chemin/vers/clé.json`
   dans `keystore.properties`.
3. `pip install google-auth requests` sur la machine de publication, et `gh` connecté (`gh auth login`).

Aucun APK signé n'est joint à la Release : avec Play App Signing il entrerait en conflit avec la
version du Store.

## Licence

MIT. Voir [LICENSE](LICENSE).
