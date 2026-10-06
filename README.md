# FamilyPlanner

Application Android pour partager, en famille, des calendriers où l'on indique pour chaque jour un
**type de journée** (« Télétravail », « Congé », « Matin travail »…) avec une note facultative.

Il n'y a ni serveur ni base de données : tout est stocké dans des agendas **Google Calendar**, que
les membres peuvent aussi consulter dans Google Agenda.

> **Statut : en refonte.** La spécification de référence est
> [docs/FamilyPlanner_v3.md](docs/FamilyPlanner_v3.md). Le code actuel suit encore l'ancienne
> spécification : premier lancement, droits, feuille du jour et opérations par lot doivent être
> réécrits (voir la spec, §15 à §17).

## Principes

- **Robustesse avant polyvalence** : peu de fonctionnalités, mais fiables. Ce qui n'est pas dans
  la spec est hors périmètre.
- **Google Calendar est la seule source de vérité.** Le cache local sert uniquement à l'affichage
  hors ligne (lecture seule).
- **Les droits sont les partages Google** : l'application ne peut pas accorder plus que Google.
- Distribution en **APK** pour la famille (pas de Play Store).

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

1. Dans la [console Google Cloud](https://console.cloud.google.com), créer un projet et activer
   **Google Calendar API**.
2. **Écran de consentement OAuth** : type *Externe*, ajouter le scope
   `https://www.googleapis.com/auth/calendar`, puis passer le statut de publication à
   **En production** sans demander de vérification.
   - Chaque membre verra une fois l'écran « Application non validée » (lien *Paramètres avancés*
     puis *Continuer*). Limite : 100 utilisateurs.
   - Le mode *Test* est à éviter : les autorisations peuvent y expirer au bout de 7 jours.
3. **Identifiants → client OAuth « Android »** : nom de package `com.familyplanner` et empreinte
   SHA-1 de la clé de signature. Créer un client pour la clé debug et un pour la clé release.
   ```bash
   # Empreinte de la clé debug
   keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android
   ```
4. **Identifiants → client OAuth « Application Web »** : son *Client ID* est le `WEB_CLIENT_ID`
   attendu par l'application.

> Signez toujours l'APK release avec **la même clé**, conservée en lieu sûr hors du dépôt.
> Sans elle, la connexion Google échoue et les mises à jour ne s'installent plus.

## Configuration locale

Créer (ou compléter) `local.properties` à la racine. Ce fichier n'est jamais versionné.

```properties
sdk.dir=C:/Users/<vous>/AppData/Local/Android/Sdk
WEB_CLIENT_ID=123456789-abcdef.apps.googleusercontent.com
```

Sans `WEB_CLIENT_ID`, le build réussit avec un avertissement, mais la connexion Google échoue.

## Compiler et tester

```bash
./gradlew assembleDebug        # APK debug : app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # tests unitaires
```

La signature release n'est pas encore configurée.

## Structure

```
app/src/main/java/com/familyplanner/
├── data/          # modèles, repositories (Google Calendar, config, auth), cache
├── di/            # modules Hilt, gestion du token d'accès
├── navigation/    # graphe de navigation
└── ui/            # écrans Compose : auth, calendar, event, summary, admin, theme
docs/
└── FamilyPlanner_v3.md   # spécification fonctionnelle et technique
```

## Licence

MIT. Voir [LICENSE](LICENSE).
