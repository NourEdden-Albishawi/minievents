plugins {
    java
    id("com.gradleup.shadow") version "9.0.0-beta4" apply false
}


allprojects {
    group = "net.playjfg.minievents"
    version = "1.0.0-SNAPSHOT"

    repositories {
        mavenCentral()
        maven {
            url = uri("https://" + "repo.papermc.io/repository/maven-public/")
        }
        maven {
            url = uri("https://" + "storehouse.okaeri.eu/repository/maven-public/")
        }
        maven {
            url = uri("https://" + "jitpack.io")
            content {
                includeGroup("com.github.PlaceholderAPI")
            }
        }
    }
}


subprojects {
    apply(plugin = "java")

    java {
        toolchain.languageVersion.set(JavaLanguageVersion.of(21))
    }

    dependencies {
        compileOnly("dev.folia:folia-api:1.21.4-R0.1-SNAPSHOT")
    }

    tasks.withType<JavaCompile> {
        options.encoding = "UTF-8"
        options.release.set(21)
    }

    tasks.processResources {
        val props = mapOf("version" to version)
        inputs.properties(props)
        filteringCharset = "UTF-8"
        filesMatching("paper-plugin.yml") {
            expand(props)
        }
    }
}

configure(subprojects.filter { it.name != "minievents-api" }) {
    dependencies {
        compileOnly(project(path = ":minievents-api", configuration = "shadow"))
    }
    tasks.named("compileJava") {
        dependsOn(":minievents-api:shadowJar")
    }
}
