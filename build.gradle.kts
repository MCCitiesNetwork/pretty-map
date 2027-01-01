plugins {
    `java-library`
    `java-test-fixtures`
    id("prettymap-conventions")
    id("com.gradleup.shadow")
    id("prettymap-shared-relocation")
    id("prettymap-publish")
    alias(libs.plugins.run.paper)
}

/** A plugin that tries out the markers. It is never part of the shipped jar. */
val sample: SourceSet = sourceSets.create("sample") {
    compileClasspath += sourceSets.main.get().output
}

val modules: Configuration by configurations.creating {
    isCanBeConsumed = false
}

/** What other plugins compile against. */
val apiJar = tasks.register<Jar>("apiJar") {
    archiveBaseName = "prettymap-api"
    from(sourceSets.main.get().output)
    include("com/minecraftcitiesnetwork/prettymap/api/", "META-INF/LICENSE", "LICENSE")
    includeEmptyDirs = false
}

val apiSources = tasks.register<Jar>("apiSourcesJar") {
    archiveBaseName = "prettymap-api"
    archiveClassifier = "sources"
    from(sourceSets.main.get().allJava)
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
    testFixturesCompileOnly(libs.annotations)
    testFixturesCompileOnly(libs.paper.api)
    listOf("players", "realty", "directions", "chunkyborder", "chestshop", "nexo", "griefprevention", "playerwarps", "towny", "lands", "plotsquared", "quickshop").forEach { modules(project(":prettymap-$it", "moduleJar")) }
    "sampleCompileOnly"(libs.paper.api)
    compileOnly(libs.paper.api)
    // The server brings it along, for its own files
    compileOnly(libs.lz4)
    compileOnly(libs.log4j.core)
    testImplementation(libs.lz4)
    implementation(libs.configurate.yaml)
    implementation(libs.plugin.infrastructure)
    implementation(libs.jetty.server)
    implementation(libs.jetty.http2)
    implementation(libs.jetty.alpn)
    // compileOnly is not on the test runtime classpath; a test touching Adventure or Bukkit
    // types fails at discovery without this.
    testImplementation(libs.paper.api)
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

    // Side by side with each other. In "test" only those that say so are
    val atOnce = { task: Test, count: Int ->
        task.systemProperty("junit.jupiter.execution.parallel.enabled", true)
        task.systemProperty("junit.jupiter.execution.parallel.config.strategy", "fixed")
        task.systemProperty("junit.jupiter.execution.parallel.config.fixed.parallelism", count)
    }

    /**
     * GitHub gives each of these a computer of its own: -Pprettymap.part=maps, patches or rest. A new test is in "rest" by itself. Without this,
     * all of them run.
     */
    val parts = mapOf("maps" to "*.MapUpdateTest", "patches" to "*.PatchUpdateTest")

    test {
        maxHeapSize = "3g"
        useJUnitPlatform { excludeTags("clock") }
        val part = providers.gradleProperty("prettymap.part").orNull
        require(part == null || part == "rest" || part in parts) { "There is no part $part" }
        filter {
            parts[part]?.let { includeTestsMatching(it) }
            if (part == "rest") {
                parts.values.forEach { excludeTestsMatching(it) }
            }
        }
        // Some read files that the tests of the page read as well, and one all texts of the page and its modules
        inputs.dir("src/test/page").withPathSensitivity(PathSensitivity.RELATIVE)
        inputs.files(fileTree("modules") { include("*/src/main/**") }).withPathSensitivity(PathSensitivity.RELATIVE)
        atOnce(this, Runtime.getRuntime().availableProcessors().coerceIn(2, 6))
        // More changes than a normal build tries: -Dprettymap.changes=500 -Dprettymap.rounds=200 -Dprettymap.seed=1
        listOf("changes", "rounds", "every", "seed").forEach { name ->
            providers.systemProperty("prettymap.$name").orNull?.let { systemProperty("prettymap.$name", it) }
        }
        providers.environmentVariable("PRETTYMAP_PROFILE").orNull?.let { jvmArgs("-XX:StartFlightRecording=filename=$it,settings=profile") }
    }

    /** What works against the clock. It mostly waits, so all of it does so at once, but not while other tests keep the computer busy. */
    val clockTest = register<Test>("clockTest") {
        testClassesDirs = test.get().testClassesDirs
        classpath = test.get().classpath
        // Each of them has a builder with its large memory
        maxHeapSize = "3g"
        useJUnitPlatform { includeTags("clock") }
        atOnce(this, 16)
        systemProperty("junit.jupiter.execution.parallel.mode.default", "concurrent")
        mustRunAfter(test)
    }

    /** The scripts of the page that work without a browser. Needs Node 22.18 or newer; without any it is left out, but never on GitHub. */
    val pageTest = register<Exec>("pageTest") {
        val hasNode = providers.environmentVariable("PATH").map { path -> path.split(File.pathSeparator).any { File(it, "node").canExecute() || File(it, "node.exe").canExecute() } }
        val isOnGitHub = providers.environmentVariable("CI").isPresent
        onlyIf("Node is there") { isOnGitHub || hasNode.get() }
        val scripts = files("src/main/resources/web", "src/test/page", "modules/players/src/main/resources/page").asFileTree.matching { include("**/*.js", "**/*.json") }
        val done = layout.buildDirectory.file("page-test/done")
        inputs.files(scripts).withPathSensitivity(PathSensitivity.RELATIVE)
        outputs.file(done)
        commandLine("node", "--no-warnings", "--test", "src/test/page/*.test.js")
        doLast { done.get().asFile.writeText("") }
    }

    check {
        dependsOn(clockTest, pageTest)
    }

    val facesTools = register<Exec>("facesTools") {
        workingDir("src/main/faces")
        inputs.files("src/main/faces/package.json", "src/main/faces/package-lock.json")
        outputs.dir("src/main/faces/node_modules")
        commandLine("npm", "ci", "--no-audit", "--no-fund")
    }

    /** Whether the program for WebAssembly in the page is still the one that its source makes. Needs the network once, so it is not part of build. */
    register<Exec>("facesTest") {
        dependsOn(facesTools)
        workingDir("src/main/faces")
        commandLine("node", "make.js", "--check")
    }

    val browserTools = register<Exec>("browserTools") {
        workingDir("src/test/browser")
        inputs.files("src/test/browser/package.json", "src/test/browser/package-lock.json")
        outputs.dir("src/test/browser/node_modules")
        commandLine("npm", "ci", "--no-audit", "--no-fund")
    }

    /** Opens the page of a tiny city in Chrome, which has to be installed. Not part of build, as not everybody has that. */
    register<Exec>("browserTest") {
        dependsOn(browserTools, testClasses)
        val java = project.javaToolchains.launcherFor(project.java.toolchain)
        val classes = sourceSets.test.get().runtimeClasspath
        inputs.files(classes)
        doFirst {
            environment("MAP_JAVA", java.get().executablePath.asFile.path)
            environment("MAP_CLASSES", classes.asPath)
        }
        // Both draw with all the computer has, and would only slow each other down
        mustRunAfter(test, clockTest)
        commandLine("node", "--test", "--test-reporter=spec", "src/test/browser/*.test.js")
    }

    /** All that a server needs, in one folder. GitHub offers these for download. */
    register<Sync>("collectJars") {
        from(shadowJar, modules)
        into(layout.buildDirectory.dir("jars"))
    }

    /** Puts the modules into the test server, and leaves their settings alone. */
    val installModules = register<Sync>("installModules") {
        from(modules)
        into(layout.projectDirectory.dir("run/plugins/PrettyMap/modules"))
        preserve {
            include("**")
            exclude("*.jar")
        }
    }

    runServer {
        dependsOn(installModules)
        minecraftVersion(libs.versions.minecraft.get())
    }
}
