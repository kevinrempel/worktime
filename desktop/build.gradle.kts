import org.jetbrains.compose.desktop.application.dsl.TargetFormat

/*
 * WorkTime for the desktop (built and tested for Debian). Uses the same data, calculation,
 * backup and sync code as the Android app (../shared) and syncs with it through a shared folder.
 *
 *   ./gradlew :desktop:run          start it
 *   ./gradlew :desktop:packageDeb   build a .deb in desktop/build/compose/binaries/main/deb/
 */
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin {
    sourceSets["main"].kotlin.srcDir("../shared/src/main/kotlin")
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    // Only the annotations of the shared database classes; the desktop keeps its data in a JSON file.
    implementation("androidx.room:room-common:2.8.5")
    // Android has org.json built in; the desktop needs the library.
    implementation("org.json:json:20240303")
    // Sending mail (SMTP); the Android app uses android-mail with the same API.
    implementation("com.sun.mail:javax.mail:1.6.2")

    testImplementation("junit:junit:4.13.2")
}

compose.desktop {
    application {
        mainClass = "com.kevinrempel.worktime.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.AppImage)
            packageName = "worktime"
            packageVersion = "3.3.0"
            description = "Working time tracking, synced with the WorkTime Android app"
            vendor = "Kevin Rempel"
            licenseFile.set(project.file("../LICENSE"))
            // TLS for sending mail (SMTP) and the mail library's lookups.
            modules("java.naming", "jdk.crypto.ec")
            linux {
                iconFile.set(project.file("icon.png"))
                shortcut = true
                menuGroup = "Office"
                appCategory = "Office"
            }
        }
    }
}
