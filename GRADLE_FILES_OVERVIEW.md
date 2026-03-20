# Gradle Files Overview

## 📂 Project Structure

```
FamilyPlanner/
├── build.gradle.kts              ← Root Gradle build file (NEW)
├── settings.gradle.kts           ← Project structure config (NEW)
│
├── app/
│   ├── build.gradle.kts          ← App-level Gradle config (UPDATED)
│   ├── proguard-rules.pro        ← ProGuard rules (NEW)
│   │
│   └── src/
│       └── main/
│           ├── AndroidManifest.xml
│           ├── java/com/familyplanner/...
│           └── res/
```

---

## 📄 File Details

### 1. `build.gradle.kts` (Root)

**Purpose**: Declare plugins and dependencies at the project level

**Contains**:
- Plugin declarations (apply false):
  - Android Application Plugin 8.2.0
  - Kotlin Android Plugin 1.9.21
  - Hilt Plugin 2.50
  - Google Services Plugin 4.4.0
- Clean task definition

**Key Lines**:
```kotlin
plugins {
    id("com.android.application") version "8.2.0" apply false
    id("com.android.library") version "8.2.0" apply false
    id("org.jetbrains.kotlin.android") version "1.9.21" apply false
    id("com.google.dagger.hilt.android") version "2.50" apply false
    id("com.google.gms.google-services") version "4.4.0" apply false
}
```

---

### 2. `settings.gradle.kts` (Root)

**Purpose**: Configure plugin repositories and project modules

**Contains**:
- Plugin management (repositories for plugins)
- Dependency resolution management
- Root project name
- Module includes

**Key Sections**:
```kotlin
pluginManagement { ... }           // Where to find plugins
dependencyResolutionManagement { }  // Where to find dependencies
rootProject.name = "FamilyPlanner"
include(":app")                    // Include app module
```

---

### 3. `app/build.gradle.kts`

**Purpose**: Configure the app module (compilation, dependencies, build types)

**Contains**:

#### Plugins (6 total):
```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("kotlin-kapt")                           // For Hilt annotation processing
    id("com.google.dagger.hilt.android")
    id("com.google.gms.google-services")        // For Firebase
}
```

#### Android Block:
```kotlin
android {
    namespace = "com.familyplanner"
    compileSdk = 34
    
    defaultConfig {
        applicationId = "com.familyplanner"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }
    
    buildTypes { debug { ... } release { ... } }
    compileOptions { ... }                      // Java 17
    kotlinOptions { ... }                       // jvmTarget = "17"
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.1" }
}
```

#### Dependencies (45+ libraries):
- Android Core (ktx, appcompat, material)
- Compose (UI, Material3, Navigation)
- Hilt (DI)
- Firebase Services & Auth
- Google Calendar API
- Coroutines
- Lifecycle & ViewModel
- Testing libraries (junit, espresso)

---

### 4. `app/proguard-rules.pro`

**Purpose**: Code obfuscation and minification rules (for future use)

**Current Status**: Minification is disabled (`minifyEnabled = false`)

**Contains** (as reference for future):
- Hilt class preservation
- Compose framework preservation
- Google API Client preservation
- Coroutines preservation
- Enum and Parcelable handlers

**When to Enable**: After app is fully tested and working
- Change `isMinifyEnabled = false` to `true` in build.gradle.kts
- ProGuard will then apply these rules during release builds

---

## 🔄 How Gradle Works Here

### Build Sequence:

1. **Gradle reads `settings.gradle.kts`**
   - Finds plugins (Maven Central, Google, Gradle Portal)
   - Finds repositories for dependencies
   - Identifies modules (app)

2. **Gradle reads `build.gradle.kts` (root)**
   - Loads all plugins (but doesn't apply them yet)
   - Prepares versions for reuse

3. **Gradle reads `app/build.gradle.kts`**
   - Applies plugins to app module
   - Configures Android block (compileSdk, targetSdk, etc.)
   - Downloads and links all dependencies
   - Prepares for compilation

4. **Gradle compiles**
   - Kotlin source → .class files
   - Java source → .class files
   - Hilt annotation processing → generated code
   - Resources → compiled resources
   - All combined → APK

5. **ProGuard** (disabled, but would run here if enabled)
   - Obfuscates code
   - Removes unused code
   - Optimizes bytecode

---

## 🔧 Common Edits You Might Make

### Add a New Dependency:
Edit `app/build.gradle.kts` → `dependencies { ... }`
```kotlin
dependencies {
    implementation("some.library:artifact:version")
}
```
Then: **Gradle → Sync Now**

### Update Kotlin Version:
Edit `build.gradle.kts`:
```kotlin
id("org.jetbrains.kotlin.android") version "X.X.X" apply false
```
Then sync.

### Change Target/Min SDK:
Edit `app/build.gradle.kts`:
```kotlin
minSdk = 26
targetSdk = 34
```

### Enable ProGuard:
Edit `app/build.gradle.kts` → `buildTypes { release { ... } }`:
```kotlin
isMinifyEnabled = true
```

---

## ⚠️ Important Notes

1. **google-services.json**: Not included (download from Firebase Console)
2. **Never edit build.gradle files by hand in certain IDEs** → Use Android Studio's UI or refactor tools
3. **Sync often**: Every time you edit gradle files, sync with: **Gradle → Sync Now**
4. **Dependencies versions**: Review monthly for security updates

---

## 📊 Dependency Summary

| Category | Count | Examples |
|----------|-------|----------|
| Android Core | 4 | ktx, appcompat, material |
| Compose UI | 5 | ui, material3, activity-compose, navigation |
| Hilt (DI) | 3 | hilt-android, hilt-compiler, hilt-navigation |
| Auth & Identity | 3 | credentials, googleid, play-services-auth |
| Google APIs | 2 | calendar-api, google-api-client |
| Coroutines | 2 | android, play-services |
| Lifecycle | 2 | runtime, viewmodel |
| Testing | 2 | junit, espresso |
| **Total** | **~26 top-level, 45+ transitive** | |

---

## 🎯 Next: Open in Android Studio

Once you have:
1. ✅ All these files in place
2. ✅ `google-services.json` in `app/`
3. ✅ Android Studio installed

→ File → Open → Select FamilyPlanner folder
→ Let Gradle sync (2-3 minutes)
→ Build → Make Project

Good luck! 🚀
