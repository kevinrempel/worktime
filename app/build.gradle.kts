import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

/*
 * Release signing. The key is never in git: it comes from keystore.properties (local builds,
 * see keystore.properties.example and SIGNING.md) or from environment variables (CI).
 * Without a key the release APK is built unsigned, which is what reproducible-build checks
 * (IzzyOnDroid, F-Droid) need.
 */
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(key: String, env: String): String? =
    keystoreProps.getProperty(key)?.takeIf { it.isNotBlank() } ?: System.getenv(env)?.takeIf { it.isNotBlank() }
val releaseStoreFile = signingValue("storeFile", "WORKTIME_KEYSTORE")

android {
    namespace = "com.kevinrempel.worktime"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.kevinrempel.worktime"
        minSdk = 26
        targetSdk = 36
        versionCode = 18
        versionName = "3.3.0"
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = signingValue("storePassword", "WORKTIME_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "WORKTIME_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "WORKTIME_KEY_PASSWORD")
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the release key when one is configured, otherwise left unsigned.
            signingConfig = if (releaseStoreFile != null) signingConfigs.getByName("release") else null
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // No Google-encrypted dependency metadata in the APK/AAB. IzzyOnDroid and F-Droid flag it,
    // and nobody but Google can read it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // Data, calculations, backup and sync are shared with the desktop app (../desktop).
    sourceSets.getByName("main") {
        kotlin.srcDir("../shared/src/main/kotlin")
    }

    // The app speaks English and German; keep library texts (date pickers etc.) to the same two.
    androidResources {
        localeFilters += listOf("en", "de")
    }
}

ksp {
    arg("room.generateKotlin", "true")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.navigation:navigation-compose:2.10.2")

    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")

    // Sending mail (SMTP) for the sick leave mails; the desktop uses the same javax.mail API.
    implementation("com.sun.mail:android-mail:1.6.7")
    implementation("com.sun.mail:android-activation:1.6.7")

    testImplementation("junit:junit:4.13.2")
    // Real org.json for JVM unit tests of the backup format (the phone uses Android's built-in copy).
    testImplementation("org.json:json:20240303")
}
