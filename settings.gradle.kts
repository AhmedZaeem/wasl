pluginManagement {
    repositories {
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

rootProject.name = "wasl"
include(":wasl-core")
include(":wasl-android")
include(":samples")
include(":spike")
include(":lgtm-core")
include(":lgtm")
