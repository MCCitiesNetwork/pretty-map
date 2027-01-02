import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
    `java-library`
    id("prettymap-conventions")
    // A module names PrettyMap's libraries, so it has to look for them where PrettyMap's jar has put them.
    id("prettymap-shared-relocation")
}

// Two platforms may have a module for the same thing, so the project is named paper-players, and the jar prettymap-players
base {
    archivesName = project.name.replaceFirst("paper-", "prettymap-")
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
    compileOnly(project(":paper"))
    compileOnly(libs.findLibrary("worldguard").get()) {
        exclude(group = "org.bukkit", module = "bukkit")
    }
    testImplementation(project(":paper"))
    testImplementation(testFixtures(project(":paper")))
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
val moduleJar: Configuration = configurations.create("moduleJar") {
    isCanBeConsumed = true
    isCanBeResolved = false
}

artifacts {
    add(moduleJar.name, tasks.named<Jar>("shadowJar"))
}
