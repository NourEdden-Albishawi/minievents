plugins {
    java
}

group = "net.playjfg.koth"
version = "1.0.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

dependencies {
    // Folia API also works on Paper, so one jar runs on both.
    compileOnly("dev.folia:folia-api:26.3.build.26-stable")
    // MiniEvents is installed on the server, so we only compile against it (no shading).
    compileOnly(files("../minievents/minievents-api/build/libs/minievents-api-1.0.0.jar"))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.processResources {
    val props = mapOf("version" to version)
    inputs.properties(props)
    filteringCharset = "UTF-8"
    filesMatching("paper-plugin.yml") { expand(props) }
}
