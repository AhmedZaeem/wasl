pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}

rootProject.name = "wasl"
include(":wasl-core")
include(":wasl-android")
include(":samples")
include(":spike")
include(":lgtm-core")
include(":lgtm")
