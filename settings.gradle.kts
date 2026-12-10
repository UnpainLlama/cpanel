pluginManagement {
    repositories {
        // Resolve Gradle plugin markers from their publishing portal first.
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Use the public GCS mirror first to avoid Maven Central HTTP 429
        // responses in hosted CI; keep canonical Maven Central as fallback.
        maven {
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
    }
}

rootProject.name = "cpanel-android"

include(":gate-library", ":receiver-probe", ":sender-probe")
include(":cpanel-contract", ":cpanel-shared", ":cpanel-ui", ":cpanel-app")
include(":participant-demo")
