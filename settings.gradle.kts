// IRM-001: 工程骨架。初期只有一个 app 模块 + 一个纯 JVM 的 domain 模块（见 ADR-0002）。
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

rootProject.name = "IRM"
include(":app")
include(":core:domain")
include(":core:text-processing")
include(":test-fixtures")
