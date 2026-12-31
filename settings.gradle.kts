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
        // Xposed API 82 is not on Maven Central (formerly JCenter); scope strictly to its group.
        maven {
            url = uri("https://api.xposed.info/")
            content {
                includeGroup("de.robv.android.xposed")
            }
        }
        maven {
            url = uri("https://maven.aliyun.com/repository/public")
            content {
                includeGroup("de.robv.android.xposed")
            }
        }
    }
}

rootProject.name = "PermGuard"
include(":app")
