rootProject.name = "UIForge"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        mavenLocal()
        val isCi = System.getenv("CI") == "true" || System.getenv("GITHUB_ACTIONS") == "true"
        if (!isCi) {
            maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
        }
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenLocal()
        maven {
            mavenContent {
                includeModule("org.jetbrains.skiko", "skiko-android")
            }
            url = uri("https://packages.jetbrains.team/maven/p/cmp/dev")
        }
        val isCi = System.getenv("CI") == "true" || System.getenv("GITHUB_ACTIONS") == "true"
        if (!isCi) {
            maven { url = uri("https://maven.aliyun.com/repository/public") }
        }
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

include(":shared", ":desktopApp", ":androidApp", ":webApp")