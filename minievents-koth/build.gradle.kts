group = "net.playjfg.koth"

dependencies {
    compileOnly(project(":minievents-api"))
}

tasks.compileJava {
    dependsOn(":minievents-api:shadowJar")
}
