rootProject.name = "minievents"
include("minievents-api")
include("minievents-koth")
include("minievents-dragonegg")

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://papermc.io")
        maven("https://okaeri.eu")
        maven("https://jitpack.io")
    }
}
