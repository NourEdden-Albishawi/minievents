rootProject.name = "minievents"
include("minievents-api")
include("minievents-koth")
include("minievents-dragonegg")
include("minievents-bosses")

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://papermc.io")
        maven("https://okaeri.eu")
        maven("https://jitpack.io")
    }
}
