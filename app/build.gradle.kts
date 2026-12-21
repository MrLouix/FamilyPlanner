import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.baselineprofile)
}

// Web Client ID OAuth2 : lu dans local.properties (non versionné), jamais écrit en dur dans le code.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val webClientId: String = localProperties.getProperty("WEB_CLIENT_ID").orEmpty()
if (webClientId.isBlank()) {
    logger.warn("WEB_CLIENT_ID absent de local.properties : la connexion Google échouera (voir README).")
}

// Clé d'envoi Play Store : lue dans keystore.properties (non versionné, voir keystore.properties.example).
// Mots de passe absents du fichier : lus dans UPLOAD_STORE_PASSWORD et UPLOAD_KEY_PASSWORD (machine de publication sans mot de passe sur le disque).
// Sans ce fichier, la release reste non signée.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val hasUploadKey = rootProject.file("keystore.properties").exists()

android {
    namespace = "com.familyplanner"
    // compileSdk 37.1 exigé par les bibliothèques AndroidX actuelles ; targetSdk reste à 36
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "io.github.mrlouix.familyplanner"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.1"

        buildConfigField("String", "WEB_CLIENT_ID", "\"$webClientId\"")
    }

    signingConfigs {
        if (hasUploadKey) {
            create("upload") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")?.takeIf { it.isNotBlank() } ?: System.getenv("UPLOAD_STORE_PASSWORD")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")?.takeIf { it.isNotBlank() } ?: System.getenv("UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (hasUploadKey) signingConfig = signingConfigs.getByName("upload")
            // R8 désactivé volontairement : le client Google API repose sur la réflexion,
            // et des règles de conservation incomplètes provoquent des crashs à l'exécution.
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // Variantes créées par le plugin Baseline Profile à partir de release : signées avec la clé
    // debug pour s'installer sur l'appareil de test et garder le même client OAuth que le debug.
    buildTypes.matching { it.name == "nonMinifiedRelease" || it.name == "benchmarkRelease" }.configureEach {
        signingConfig = signingConfigs.getByName("debug")
    }

    // La cible JVM de Kotlin suit targetCompatibility (Kotlin intégré à AGP 9)
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // android.util.Log et consorts renvoient des valeurs par défaut dans les tests JVM
    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            // Fichiers de licence en double dans les dépendances du client Google API
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/DEPENDENCIES",
                "/META-INF/INDEX.LIST"
            )
        }
    }
}

// Écrit « versionName versionCode » de l'AAB dans build/release-version.txt (lu par release.yml).
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val main = variant.outputs.firstOrNull { it.filters.isEmpty() } ?: return@onVariants
        val name = main.versionName
        val code = main.versionCode
        val out = layout.buildDirectory.file("release-version.txt")
        tasks.register("writeReleaseVersion") {
            outputs.file(out)
            doLast { out.get().asFile.writeText("${name.orNull} ${code.orNull}\n") }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)

    // Baseline Profile : généré par le module :baselineprofile, installé par ProfileInstaller
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    debugImplementation(libs.androidx.ui.tooling)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)

    // Authentification Google (Credential Manager + AuthorizationClient)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.play.services.auth)

    // API Google Calendar
    implementation(libs.google.api.client.android)
    implementation(libs.google.api.services.calendar)

    // Coroutines, sérialisation, préférences locales
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
