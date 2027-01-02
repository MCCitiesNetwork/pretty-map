plugins {
    id("prettymap-paper-module")
}

repositories {
    maven("https://repo.olziedev.com") {
        content { includeGroup("com.olziedev") }
    }
}

dependencies {
    compileOnly(libs.playerwarps) { isTransitive = false }
    testImplementation(testFixtures(project(":paper")))
    testImplementation(libs.playerwarps) { isTransitive = false }
}
