pluginManagement {
    repositories {
        gradlePluginPortal()
        google {
            content {
                includeGroupByRegex("androidx(\\..*)?")
                includeGroupByRegex("com\\.android(\\..*)?")
                includeGroup("com.google.testing.platform")
            }
        }
        mavenCentral()
    }
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "io.github.charlietap.chasm.gradle") {
                useModule("io.github.charlietap.chasm:chasm-gradle-plugin:${requested.version}")
            }
        }
    }
    includeBuild("../gradle/plugins/linting-conventions")
}

plugins {
    id("com.gradle.develocity") version ("4.5.0")
}

develocity {
    buildScan {
        termsOfUseUrl = "https://gradle.com/terms-of-service"
        termsOfUseAgree = "yes"

        publishing.onlyIf { _ -> !System.getenv("GITHUB_ACTIONS").isNullOrEmpty() }
    }
}

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
    repositories {
        google {
            content {
                includeGroupByRegex("androidx(\\..*)?")
                includeGroupByRegex("com\\.android(\\..*)?")
                includeGroup("com.google.testing.platform")
            }
        }
        mavenCentral()
    }
}

includeBuild("..") {
    dependencySubstitution {
        substitute(module("io.github.charlietap.chasm:chasm-gradle-plugin")).using(project(":chasm-gradle-plugin"))
        substitute(module("io.github.charlietap.chasm:vm")).using(project(":vm"))
        substitute(module("io.github.charlietap.chasm:vm-jvm")).using(project(":vm"))
        substitute(module("io.github.charlietap.chasm:tooling-bindgen")).using(project(":tooling:bindgen"))
        substitute(module("io.github.charlietap.chasm:chasm")).using(project(":chasm"))
        substitute(module("io.github.charlietap.chasm:chasm-jvm")).using(project(":chasm"))
        substitute(module("io.github.charlietap.chasm:system1")).using(project(":system1"))
        substitute(module("io.github.charlietap.chasm:system1-jvm")).using(project(":system1"))
    }
}

include(":android")
include(":benchmark")
include(":binary")
include(":consumer-android")
include(":consumer-jvm")
include(":consumer-multiplatform")
include(":web")

rootProject.name = "chasm-example"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")
enableFeaturePreview("ENHANCED_GRAPH_ORDERING")
enableFeaturePreview("NO_IMPLICIT_LOOKUP_IN_PARENT_PROJECTS")
