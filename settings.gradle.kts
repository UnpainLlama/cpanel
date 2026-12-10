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
        mavenCentral()
    }
}

rootProject.name = "cpanel-android"

include(":gate-library", ":receiver-probe", ":sender-probe")
include(":cpanel-contract", ":cpanel-shared", ":cpanel-ui", ":cpanel-app")
include(":participant-demo")
