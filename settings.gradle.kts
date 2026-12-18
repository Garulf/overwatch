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
        if (providers.environmentVariable("GITHUB_ACTIONS").isPresent) {
            maven("https://maven-central.storage-download.googleapis.com/maven2/") {
                content { includeModule("org.bouncycastle", "bcprov-jdk18on") }
            }
        }
        mavenCentral()
    }
}

rootProject.name = "overwatch"
include(":app")
include(":baselineprofile")
include(":ownertrial")
include(":restart")
include(":stream")
