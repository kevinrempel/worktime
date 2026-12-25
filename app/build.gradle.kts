plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("androidx.room")
}

android {
    namespace = "com.kevinrempel.worktime"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.kevinrempel.worktime"
        minSdk = 26
        targetSdk = 36
        versionCode = 17
        versionName = "3.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Personal app: sign the release build with the local debug key so it installs directly.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // The app speaks English and German; keep library texts (date pickers etc.) to the same two.
    androidResources {
        localeFilters += listOf("en", "de")
    }

    // Data, calculations and backup format without Android classes, shared with the desktop app.
    sourceSets["main"].kotlin.directories += "../shared/src/main/kotlin"
    // Colours, place colours and icons (Compose, no Android classes), shared with the desktop app.
    sourceSets["main"].kotlin.directories += "../sharedUi/src/main/kotlin"
}

ksp {
    arg("room.generateKotlin", "true")
}

// The database layout of every version, for the migration tests (app/src/androidTest). Commit the new
// JSON file with every DB version bump.
room {
    schemaDirectory("$projectDir/schemas")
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

    testImplementation("junit:junit:4.13.2")
    // Real org.json for JVM unit tests of the backup format (the phone uses Android's built-in copy).
    testImplementation("org.json:json:20240303")

    // Instrumented tests on a phone or emulator (./gradlew connectedDebugAndroidTest, CI: android-tests.yml).
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-intents:3.7.0")
    androidTestImplementation("androidx.room:room-testing:2.8.5")
    // room-testing needs kotlinx-serialization 1.8; the test APK may only use the app's versions, so raise it there.
    implementation(platform("org.jetbrains.kotlinx:kotlinx-serialization-bom:1.8.1"))
}
