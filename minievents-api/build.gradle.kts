plugins {
    id("com.gradleup.shadow")
}

dependencies {
    implementation("org.incendo:cloud-paper:2.0.1")
    implementation("org.incendo:cloud-annotations:2.0.0")
    implementation("eu.okaeri:okaeri-configs-yaml-snakeyaml:5.0.5") {
        // SnakeYAML is already on the server.
        exclude(group = "org.yaml", module = "snakeyaml")
    }
}

tasks.jar {
    enabled = false
}

tasks.shadowJar {
    archiveBaseName.set("MiniEvents")
    archiveClassifier.set("")
    relocate("org.incendo.cloud", "net.playjfg.minievents.libs.cloud")
    relocate("eu.okaeri", "net.playjfg.minievents.libs.okaeri")
    relocate("io.leangen.geantyref", "net.playjfg.minievents.libs.geantyref")
    minimize {
        exclude(dependency("org.incendo:.*"))
    }
}

tasks.build {
    dependsOn(tasks.shadowJar)
}
