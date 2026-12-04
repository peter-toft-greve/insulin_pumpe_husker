import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// På GitHub Actions får hver bygning kørselsnummeret som versionCode, så en nyere APK altid kan
// installeres oven på en ældre.
val ciBuildNumber: Int? = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()

// Versionsnavnet styres af git-tags. Tagget release/0.3.0 (eller v0.3.0) giver "0.3.0". Commits
// efter et tag giver fx "0.3.0-2-g1a2b3c4" (2 commits efter tagget, commit 1a2b3c4), og
// ikke-committede ændringer giver "-dirty". Uden tags bliver det "0.0.0-<commit>".
val gitDescribe: String? = runCatching {
    providers.exec {
        commandLine(
            "git", "describe", "--tags", "--match", "release/*", "--match", "v[0-9]*", "--always", "--dirty"
        )
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
}.getOrNull()?.takeIf { it.isNotEmpty() }

fun versionNameFrom(describe: String?): String = when {
    describe == null -> "0.0.0-ukendt"
    describe.startsWith("release/") -> describe.removePrefix("release/")
    describe.startsWith("v") -> describe.removePrefix("v")
    else -> "0.0.0-$describe"
}

android {
    namespace = "dk.ypsopump.reminder"
    compileSdk = 35

    defaultConfig {
        applicationId = "dk.ypsopump.reminder"
        minSdk = 26
        targetSdk = 35
        versionCode = ciBuildNumber ?: 1
        versionName = versionNameFrom(gitDescribe)
    }

    signingConfigs {
        // En fast debug-nøgle, der med vilje er offentlig (ligger i repoet), så APK'er fra
        // forskellige CI-kørsler og maskiner kan installeres som opdateringer uden at afinstallere
        // (det ville slette de gemte skiftedatoer). Ikke til udgivelser i Play Butik.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
}
