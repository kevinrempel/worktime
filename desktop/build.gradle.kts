import org.jetbrains.compose.desktop.application.dsl.TargetFormat

/*
 * WorkTime for the Linux desktop. Same data, rules, backup and sync code as the Android app
 * (../shared), its own screens (src/main/kotlin/.../desktop/ui). Data in a SQLite database
 * (Room, same tables as on the phone), synced with the phone through the backup folder.
 * Texts come from the Android app's strings.xml (English and German), copied in at build time.
 *
 *   ./gradlew :desktop:run          start it
 *   ./gradlew :desktop:test         unit tests
 *   ./gradlew :desktop:packageDeb   .deb in desktop/build/compose/binaries/main/deb/
 */
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("com.google.devtools.ksp")
}

/**
 * Keep in step with versionName in app/build.gradle.kts (packages need three numbers).
 * A release build gets it from its tag instead: -PappVersion=3.4.0 (see .github/workflows/desktop-release.yml).
 */
val appVersion = (findProperty("appVersion") as String?) ?: "3.3.0"

kotlin {
    sourceSets["main"].kotlin.srcDir("../shared/src/main/kotlin")
    sourceSets["main"].kotlin.srcDir("../sharedUi/src/main/kotlin")
}

ksp {
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")

    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.sqlite:sqlite-bundled:2.6.2")
    ksp("androidx.room:room-compiler:2.8.5")

    // Android has org.json built in; the desktop needs the library (backup and sync format).
    implementation("org.json:json:20240303")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    // UI tests (src/test/.../desktop/ui): the real screens, headless, with a throwaway data folder.
    testImplementation(compose.desktop.uiTestJUnit4)
}

tasks.test {
    // Never your own data: DesktopApp reads Paths.dataDir, which the tests point here (emptied first).
    val dataDir = layout.buildDirectory.dir("tmp/testData").get().asFile
    systemProperty("worktime.dataDir", dataDir.path)
    systemProperty("java.awt.headless", "true")
    doFirst { dataDir.deleteRecursively() }
}

// The Android app's texts, read by desktop/Strings.kt: one place for every text in both apps.
val copyStrings by tasks.registering(Copy::class) {
    from("../app/src/main/res/values/strings.xml") { rename { "en.xml" } }
    from("../app/src/main/res/values-de/strings.xml") { rename { "de.xml" } }
    into(layout.buildDirectory.dir("generated/wtres/strings"))
}
val writeVersion by tasks.registering {
    val out = layout.buildDirectory.file("generated/wtres/version.txt")
    inputs.property("version", appVersion)
    outputs.file(out)
    doLast { out.get().asFile.writeText(appVersion) }
}
sourceSets["main"].resources.srcDir(layout.buildDirectory.dir("generated/wtres"))
tasks.named("processResources") { dependsOn(copyStrings, writeVersion) }

// Draws every view with demo data to PNG files, no screen needed (see RenderPanes.kt).
tasks.register<JavaExec>("renderPanes") {
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.kevinrempel.worktime.desktop.tools.RenderPanesKt")
    args(
        (findProperty("out") as String?) ?: layout.buildDirectory.dir("shots").get().asFile.path,
        (findProperty("panes") as String?) ?: "",
        (findProperty("day") as String?) ?: "",
        (findProperty("height") as String?) ?: "",
    )
    systemProperty("java.awt.headless", "true")
    (findProperty("lang") as String?)?.let { jvmArgs("-Duser.language=$it") }
}

compose.desktop {
    application {
        mainClass = "com.kevinrempel.worktime.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.AppImage)
            packageName = "worktime"
            packageVersion = appVersion
            description = "Working time tracking, synced with the WorkTime Android app"
            vendor = "Kevin Rempel"
            licenseFile.set(project.file("../LICENSE"))
            // From ./gradlew :desktop:suggestRuntimeModules (run it again after adding libraries).
            modules("java.instrument", "jdk.unsupported")
            linux {
                iconFile.set(project.file("icon.png"))
                shortcut = true
                menuGroup = "Office"
                appCategory = "Office"
            }
        }
    }
}
