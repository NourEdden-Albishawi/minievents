group = "net.playjfg.bosses"

dependencies {
    compileOnly(project(":minievents-api"))
    compileOnly("com.github.PlaceholderAPI:PlaceholderAPI:2.11.6")
    // Same scoreboard API in TAB 5 and 6.
    compileOnly("com.github.NEZNAMY:TAB-API:5.2.5")
}

tasks.compileJava {
    dependsOn(":minievents-api:shadowJar")
}

// The optional resource pack: build/libs/minievents-bosses-pack.zip
val resourcePack = tasks.register<Zip>("resourcePack") {
    from(rootProject.file("resource-pack/pack"))
    archiveFileName = "minievents-bosses-pack.zip"
    destinationDirectory = layout.buildDirectory.dir("libs")
    // Same files, same zip, so its SHA-1 only changes when the pack does.
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.assemble {
    dependsOn(resourcePack)
}
