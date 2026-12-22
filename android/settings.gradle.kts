pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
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

rootProject.name = "Guanye"

include(":app")

include(":core:model")
include(":core:theme")
include(":core:ui-glass")
include(":core:reader")
include(":core:providers")
include(":core:sync")

include(":feature:bookshelf")
include(":feature:discover")
include(":feature:reader")
include(":feature:journal")
include(":feature:settings")
