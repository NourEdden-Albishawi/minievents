plugins {
    java
    id("com.gradleup.shadow") version "9.2.2" apply false
}

allprojects {
    group = "net.playjfg.minievents"
    version = "1.0.0"

    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
        maven("https://storehouse.okaeri.eu/repository/maven-public/")
        maven("https://jitpack.io")
    }
}

subprojects {
    apply(plugin = "java")

    java {
        toolchain.languageVersion.set(JavaLanguageVersion.of(25))
    }

    dependencies {
        // Folia API also runs on Paper (same scheduler API).
        compileOnly("dev.folia:folia-api:26.3.build.26-stable")
        // Server plugins (JFGCore, JFGDatabase, JFGWorth, Vault, PlaceholderAPI, packetevents). Drop updated jars in ../libs.
        compileOnly(fileTree(rootProject.file("../libs")) { include("*.jar") })
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(25)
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
