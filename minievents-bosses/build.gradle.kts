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
