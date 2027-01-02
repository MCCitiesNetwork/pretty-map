plugins {
    `java-library`
    `java-test-fixtures`
    id("prettymap-conventions")
    id("com.gradleup.shadow")
    id("prettymap-shared-relocation")
    id("prettymap-publish")
    alias(libs.plugins.run.paper)
}

base {
    archivesName = "prettymap"
}

/** A plugin that tries out the markers. It is never part of the shipped jar. */
val sample: SourceSet = sourceSets.create("sample") {
    compileClasspath += sourceSets.main.get().output
}

val modules: Configuration = configurations.create("modules") {
    isCanBeConsumed = false
}

/** The part of the API that all platforms share. */
val sharedApi: Configuration = configurations.create("sharedApi") {
    isCanBeConsumed = false
    isTransitive = false
    // The classes themselves, not a jar with them
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_API))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.CLASSES))
    }
}

/** What the root project collects. */
val distribution: Configuration = configurations.create("distribution") {
    isCanBeConsumed = true
    isCanBeResolved = false
    extendsFrom(modules)
}

/** What other plugins compile against: the shared part, and what only makes sense on Paper. */
val apiJar = tasks.register<Jar>("apiJar") {
    archiveBaseName = "prettymap-api"
    from(sourceSets.main.get().output)
    from(sharedApi)
    include("com/minecraftcitiesnetwork/prettymap/api/", "META-INF/LICENSE", "LICENSE")
    includeEmptyDirs = false
}

val apiSources = tasks.register<Jar>("apiSourcesJar") {
    archiveBaseName = "prettymap-api"
    archiveClassifier = "sources"
    from(sourceSets.main.get().allJava)
    from(rootProject.file("api/src/main/java"))
    include("com/minecraftcitiesnetwork/prettymap/api/", "META-INF/LICENSE", "LICENSE")
    includeEmptyDirs = false
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            artifactId = "prettymap-api"
            artifact(apiJar)
            artifact(apiSources)
            pom {
                name = "PrettyMap API"
                description = "Puts markers of other plugins on the map of PrettyMap"
            }
        }
    }
}

dependencies {
    api(project(":core"))
    sharedApi(project(":api"))
    listOf("players", "realty", "directions", "chunkyborder", "chestshop", "nexo", "griefprevention", "playerwarps", "towny", "lands", "plotsquared", "quickshop").forEach { modules(project(":paper-$it", "moduleJar")) }
    compileOnly(libs.paper.api)
    compileOnly(libs.log4j.core)
    implementation(libs.plugin.infrastructure)
    implementation(libs.jetty.server)
    "sampleCompileOnly"(libs.paper.api)
    "sampleCompileOnly"(project(":api"))
    testFixturesApi(testFixtures(project(":core")))
    testFixturesCompileOnly(libs.annotations)
    testFixturesCompileOnly(libs.paper.api)
    // compileOnly is not on the test runtime classpath; a test touching Adventure or Bukkit
    // types fails at discovery without this.
    testImplementation(libs.paper.api)
}

artifacts {
    add(distribution.name, tasks.shadowJar)
}

tasks {
    build {
        dependsOn(shadowJar)
    }

    // The shaded jar takes the plain name, so the thin jar moves out of the way.
    jar {
        archiveClassifier = "unshaded"
    }

    shadowJar {
        archiveClassifier = ""
        // Relocations live in prettymap-shared-relocation.
        mergeServiceFiles()
        // The server brings it along, and Jetty's messages have to arrive in the server's log
        dependencies {
            exclude(dependency("org.slf4j:slf4j-api"))
        }
    }

    register<Jar>("sampleJar") {
        archiveBaseName = "marker-sample"
        from(sample.output)
    }

    processResources {
        val projectVersion = version
        // Declared as an input so a version change re-expands the descriptor.
        inputs.property("version", projectVersion)
        filesMatching("paper-plugin.yml") {
            expand("version" to projectVersion)
        }
    }

    /** Puts the modules into the test server, and leaves their settings alone. */
    val installModules = register<Sync>("installModules") {
        from(modules)
        into(rootProject.layout.projectDirectory.dir("run/plugins/PrettyMap/modules"))
        preserve {
            include("**")
            exclude("*.jar")
        }
    }

    runServer {
        dependsOn(installModules)
        runDirectory = rootProject.layout.projectDirectory.dir("run")
        minecraftVersion(libs.versions.minecraft.get())
    }
}
