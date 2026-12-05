plugins {
    id("com.gradleup.shadow")
}

dependencies {
    compileOnly("com.github.PlaceholderAPI:PlaceholderAPI:2.11.6")
    implementation("org.incendo:cloud-paper:2.0.0-beta.10")
    implementation("org.incendo:cloud-annotations:2.0.0")
    implementation("eu.okaeri:okaeri-configs-yaml-snakeyaml:5.0.5")
}

tasks.jar {
    enabled = false
}

tasks.shadowJar {
    archiveClassifier.set("")
    relocate("org.incendo.cloud", "net.playjfg.minievents.libs.cloud")
    relocate("eu.okaeri", "net.playjfg.minievents.libs.okaeri")
}

tasks.build {
    dependsOn(tasks.shadowJar)
}
