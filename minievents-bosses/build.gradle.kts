group = "net.playjfg.bosses"

dependencies {
    compileOnly(project(":minievents-api"))
}

tasks.compileJava {
    dependsOn(":minievents-api:shadowJar")
}
