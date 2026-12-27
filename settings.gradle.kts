pluginManagement {
    includeBuild("build-logic")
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
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "taktfahrplan"

include(":app")
include(":core:data")
include(":core:designsystem")
include(":core:model")
include(":core:navigation")
include(":core:notifications")
include(":core:testing")
include(":core:ui")
include(":core:update")
include(":feature:event")
include(":feature:now")
include(":feature:plan")
include(":feature:schedule")
include(":feature:settings")
include(":feature:update")
include(":feature:widget")
