pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "WorkTime"
// -PdesktopOnly=true: only the desktop app (CI for the desktop release needs no Android SDK).
if (providers.gradleProperty("desktopOnly").orNull != "true") include(":app")
include(":desktop")
