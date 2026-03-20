# FamilyPlanner

**FamilyPlanner** est une application Android native permettant de gérer et partager des agendas familiaux ou professionnels en s'appuyant exclusivement sur **Google Calendar API v3**. Aucune base de données ou serveur backend n'est requis : tout est stocké et synchronisé via les agendas Google.

## Fonctionnalités principales

*   **Serverless :** Toutes les données (utilisateurs, calendriers, événements) sont stockées dans Google Calendar.
*   **Gestion des rôles (ACL) :** Système de permissions basé sur des rôles (reader, writer, admin).
*   **Configuration centralisée :** Un agenda dédié (`FamilyPlanner_Config`) gère la logique métier sans polluer la vue calendrier de l'utilisateur.
*   **Jetpack Compose :** Interface utilisateur moderne, rapide et réactive.
*   **Authentification sécurisée :** Utilisation de l'API *Google Credential Manager* (recommandation Google 2024+).

## Stack Technique

*   **Langage :** Kotlin
*   **Architecture :** MVVM + Repository pattern
*   **UI :** Jetpack Compose & Material 3
*   **Injection de dépendances :** Hilt
*   **API :** Google Calendar REST v3
*   **Asynchrone :** Kotlin Coroutines & Flow

---

## ⚙️ Configuration requise avant de compiler

> **Ces deux étapes sont obligatoires.** Sans elles, l'application ne compilera pas ou plantera au démarrage.

### Étape 1 — Créer le projet Google Cloud et obtenir `google-services.json`

1. Rends-toi sur [console.cloud.google.com](https://console.cloud.google.com)
2. Crée un nouveau projet (ou utilise un existant)
3. Active l'**API Google Calendar** :
   - Menu → *APIs & Services* → *Library* → recherche "Google Calendar API" → *Enable*
4. Crée des identifiants OAuth 2.0 :
   - Menu → *APIs & Services* → *Credentials* → *Create Credentials* → *OAuth client ID*
   - Sélectionne **Android** pour l'app mobile (nécessite le SHA-1 de ton keystore)
   - Sélectionne également **Web application** — c'est ce Client ID dont tu auras besoin à l'étape suivante
5. Télécharge le fichier `google-services.json` :
   - Menu → *Project Settings* → onglet *Your apps* → icône Android → *Download google-services.json*
6. Place ce fichier dans le dossier **`app/`** du projet :
   ```
   FamilyPlanner/
   └── app/
       └── google-services.json   ← ici
   ```

> ⚠️ Le fichier `google-services.json` est dans `.gitignore`. Ne le committe pas : il contient des identifiants sensibles.

---

### Étape 2 — Configurer le Web Client ID dans `AppModule.kt`

Le Web Client ID OAuth2 est utilisé par le *Google Credential Manager* pour l'authentification.

1. Ouvre `app/google-services.json`
2. Cherche la section `oauth_client` avec `"client_type": 3` :
   ```json
   "oauth_client": [
     {
       "client_id": "123456789-abcdef.apps.googleusercontent.com",
       "client_type": 3
     }
   ]
   ```
3. Copie la valeur de `"client_id"`
4. Ouvre le fichier :
   ```
   app/src/main/java/com/familyplanner/di/AppModule.kt
   ```
5. Remplace la ligne `return "REMPLACER_PAR_TON_WEB_CLIENT_ID.apps.googleusercontent.com"` par ta valeur :
   ```kotlin
   return "123456789-abcdef.apps.googleusercontent.com"
   ```

---

## 🔨 Compiler et lancer le projet

### Prérequis

| Outil | Version minimale |
|-------|-----------------|
| Android Studio | Hedgehog (2023.1.1) ou plus récent |
| JDK | 17 |
| SDK Android | API 26 (Android 8.0) minimum |
| Gradle | 8.x (géré automatiquement) |

### Étapes

1. **Cloner le dépôt**
   ```bash
   git clone <url-du-repo>
   cd FamilyPlanner
   ```

2. **Effectuer les deux étapes de configuration** (voir ci-dessus)

3. **Ouvrir dans Android Studio**
   - *File* → *Open* → sélectionner le dossier `FamilyPlanner/`

4. **Synchroniser Gradle**
   - Android Studio propose automatiquement la sync ; cliquer *Sync Now*
   - Ou : *File* → *Sync Project with Gradle Files*

5. **Lancer l'application**
   - Connecter un appareil physique (Android 8.0+) ou lancer un émulateur
   - Cliquer ▶ *Run 'app'*

### Build en ligne de commande

```bash
# Debug
./gradlew assembleDebug

# Release (nécessite un keystore configuré)
./gradlew assembleRelease
```

---

## 🏗️ Structure du projet

```
app/src/main/java/com/familyplanner/
├── FamilyPlannerApplication.kt   # Point d'entrée Hilt
├── MainActivity.kt               # Activité principale unique
├── data/
│   ├── cache/                    # Cache local (JSON, fichiers)
│   ├── model/                    # Data classes (AppUser, AppEvent…)
│   └── repository/               # Interfaces + implémentations
├── di/
│   └── AppModule.kt              # ⚠️ Configurer le Web Client ID ici
├── navigation/                   # NavGraph, Routes, NavigationViewModel
└── ui/
    ├── admin/                    # Écrans admin + SetupWizard
    ├── auth/                     # Écran de connexion Google
    ├── calendar/                 # Calendrier mensuel
    ├── event/                    # Détail et édition d'événement
    ├── summary/                  # Résumé hebdomadaire (stub)
    └── theme/                    # Thème Material 3
```

---

## 📄 Spécifications

Le détail complet de l'architecture, du modèle de données et des flux d'authentification est disponible dans le fichier [`FamilyPlanner.md`](../FamilyPlanner.md).

## Licence

Ce projet est sous licence MIT. Libre d'utilisation et de modification pour un usage personnel.
