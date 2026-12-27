rootProject.name = "CasaAmp"

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

include(":core", ":theme", ":android-app", ":sendspin-kmp")
project(":sendspin-kmp").projectDir = file("vendor/sendspin-kmp")
