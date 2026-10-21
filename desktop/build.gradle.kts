import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

/*
 * Application de bureau (Windows, macOS, Linux) : elle compile directement le code de :app
 * (modèles, dépôts, ViewModels, écrans Compose), sauf les fichiers propres à Android, que ce
 * module remplace par ses propres versions (fichiers Desktop*.kt, mêmes noms de classes).
 */
val sharedSources = rootProject.file("app/src/main/java")
val androidOnlySources = listOf(
    "com/familyplanner/AppLog.kt",
    "com/familyplanner/FamilyPlannerApplication.kt",
    "com/familyplanner/MainActivity.kt",
    "com/familyplanner/di/AppModule.kt",
    "com/familyplanner/data/repository/AuthService.kt",
    "com/familyplanner/data/session/NetworkMonitor.kt",
    "com/familyplanner/data/session/PreferencesStore.kt",
    "com/familyplanner/platform/PlatformTypes.kt",
    "com/familyplanner/platform/PlatformUi.kt"
)

// Client OAuth « Application de bureau » : lu dans local.properties (ou dans l'environnement en
// CI), jamais écrit en dur dans le code. Voir README, « Application de bureau ».
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun setting(name: String): String = localProperties.getProperty(name) ?: System.getenv(name).orEmpty()
val desktopClientId = setting("DESKTOP_CLIENT_ID")
val desktopClientSecret = setting("DESKTOP_CLIENT_SECRET")
val appVersion = "1.0.0"

val generateDesktopBuildConfig = tasks.register("generateDesktopBuildConfig") {
    val outputDir = layout.buildDirectory.dir("generated/buildConfig/kotlin")
    val clientId = desktopClientId
    val clientSecret = desktopClientSecret
    val version = appVersion
    inputs.property("clientId", clientId)
    inputs.property("clientSecret", clientSecret)
    inputs.property("version", version)
    outputs.dir(outputDir)
    doLast {
        val file = outputDir.get().file("com/familyplanner/desktop/DesktopBuildConfig.kt").asFile
        file.parentFile.mkdirs()
        fun quote(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        file.writeText(
            """
            |package com.familyplanner.desktop
            |
            |/** Généré par desktop/build.gradle.kts : ne pas modifier. */
            |object DesktopBuildConfig {
            |    const val CLIENT_ID = ${quote(clientId)}
            |    const val CLIENT_SECRET = ${quote(clientSecret)}
            |    const val VERSION = ${quote(version)}
            |}
            |""".trimMargin()
        )
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    sourceSets {
        main {
            kotlin.srcDir(sharedSources)
            kotlin.srcDir(generateDesktopBuildConfig)
            kotlin.exclude(androidOnlySources)
        }
        test {
            // Les tests unitaires de :app portent sur le code partagé : ils tournent aussi ici.
            kotlin.srcDir(rootProject.file("app/src/test/java"))
        }
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(libs.compose.desktop.material3)
    implementation(libs.compose.desktop.material.icons.core)
    implementation(libs.jetbrains.lifecycle.viewmodel.compose)
    implementation(libs.jetbrains.lifecycle.runtime.compose)
    implementation(libs.jetbrains.navigation.compose)

    // Thread principal = thread Swing (Dispatchers.Main, viewModelScope)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.dagger)

    // API Google Calendar et connexion OAuth par le navigateur
    implementation(libs.google.api.client)
    implementation(libs.google.api.services.calendar)
    implementation(libs.google.oauth.client.jetty)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.compose.desktop.ui.test.junit4)
}

compose.desktop {
    application {
        mainClass = "com.familyplanner.desktop.MainKt"
        nativeDistributions {
            // .exe et .msi s'installent pour l'utilisateur courant, sans droits d'administrateur ;
            // le runtime Java est embarqué : rien d'autre à installer.
            targetFormats(TargetFormat.Exe, TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "FamilyPlanner"
            packageVersion = appVersion
            description = "Calendriers familiaux partagés sur Google Agenda"
            vendor = "FamilyPlanner"
            // Runtime complet : plus lourd, mais aucun module manquant découvert sur le poste
            // d'un membre de la famille (TLS, serveur HTTP local de la connexion…).
            includeAllModules = true
            windows {
                menuGroup = "FamilyPlanner"
                perUserInstall = true
                shortcut = true
                // Identifiant fixe : une nouvelle version remplace l'ancienne
                upgradeUuid = "6b0f3b8e-5f2c-4a8d-9a57-2f1d7c0e4a31"
            }
        }
    }
}
