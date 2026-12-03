pluginManagement {
    includeBuild("../..")
    repositories {
        mavenCentral()
        google()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}

rootProject.name = "ktstrings-winui-consumer"
// Explicit development substitutions, as in integration/apple.
includeBuild("../..") {
    dependencySubstitution {
        substitute(module("com.latenighthack.ktstrings:ktstrings")).using(project(":ktstrings"))
        substitute(module("com.latenighthack.ktstrings:ktstrings-compiler")).using(project(":ktstrings-compiler"))
    }
}
