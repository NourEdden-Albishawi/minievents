plugins {
    id("com.gradleup.shadow")
}

dependencies {
    compileOnly("com.github.PlaceholderAPI:PlaceholderAPI:2.11.6")
    implementation("org.incendo:cloud-paper:2.0.1")
    implementation("org.incendo:cloud-annotations:2.0.0")
    implementation("eu.okaeri:okaeri-configs-yaml-snakeyaml:5.0.5")
    implementation("com.zaxxer:HikariCP:6.2.1")
    implementation("redis.clients:jedis:5.2.0")
}

tasks.jar {
    enabled = false
}

tasks.shadowJar {
    archiveClassifier.set("")
    relocate("org.incendo.cloud", "net.playjfg.minievents.libs.cloud")
    relocate("eu.okaeri", "net.playjfg.minievents.libs.okaeri")
    relocate("com.zaxxer.hikari", "net.playjfg.minievents.libs.hikari")
    relocate("redis.clients.jedis", "net.playjfg.minievents.libs.jedis")
    relocate("org.apache.commons.pool2", "net.playjfg.minievents.libs.pool2")
}

tasks.build {
    dependsOn(tasks.shadowJar)
}
