plugins {
    base
}

/** What owners of servers get: the plugin or mod of each platform, and its modules. */
val distributions: Configuration = configurations.create("distributions") {
    isCanBeConsumed = false
}

dependencies {
    distributions(project(":paper", "distribution"))
}

tasks {
    /** All that a server needs, in one folder. GitHub offers these for download. */
    register<Sync>("collectJars") {
        from(distributions)
        into(layout.buildDirectory.dir("jars"))
    }
}
