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
rootProject.name = "goodpuppy"
include(":shared", ":androidApp")
project(":shared").projectDir = file("src/shared")
project(":androidApp").projectDir = file("src/androidApp")
