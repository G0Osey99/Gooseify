pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        maven("https://maven.ornithemc.net/releases")
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "gooseify"

// Hypixel stats and parsing: plain Java, no Minecraft, so it builds and tests in seconds.
include("core")
