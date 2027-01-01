import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
    `java-library`
    id("prettymap-conventions")
    // A module names PrettyMap's libraries, so it has to look for them where PrettyMap's jar has put them.
    id("prettymap-shared-relocation")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

repositories {
    maven("https://maven.enginehub.org/repo/")
}

dependencies {
    // PrettyMap brings all of these along or the server does, so nothing goes into the module's jar.
    listOf("paper-api", "configurate-yaml", "plugin-infrastructure").map { libs.findLibrary(it).get() }.forEach {
        compileOnly(it)
        testImplementation(it)
    }
    compileOnly(project(":"))
    compileOnly(libs.findLibrary("worldguard").get()) {
        exclude(group = "org.bukkit", module = "bukkit")
    }
    testImplementation(project(":"))
    testImplementation(testFixtures(project(":")))
}

tasks {
    jar {
        archiveClassifier = "unshaded"
    }

    named<Jar>("shadowJar") {
        archiveClassifier = ""
    }

    build {
        dependsOn("shadowJar")
    }
}

// PrettyMap takes the module's jar from here for its test server.
val moduleJar: Configuration by configurations.creating {
    isCanBeConsumed = true
    isCanBeResolved = false
}

artifacts {
    add(moduleJar.name, tasks.named<Jar>("shadowJar"))
}
