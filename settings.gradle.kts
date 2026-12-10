pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "cpanel-android"
include(":gate-library", ":receiver-probe", ":sender-probe")
include(":cpanel-contract", ":cpanel-shared", ":cpanel-ui", ":cpanel-app")
