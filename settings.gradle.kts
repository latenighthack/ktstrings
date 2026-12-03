pluginManagement {
    repositories {
        google()
        // Before mavenCentral(): a repository that answers with an error (not a 404) ends the search, and the plugin markers
        // that exist only on the portal (ktlint) would then be reported as "not found".
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ktstrings-build"
include(":ktstrings", ":ktstrings-compiler", ":ktstrings-gradle-plugin", ":ktstrings-compose")
