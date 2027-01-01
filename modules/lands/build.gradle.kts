plugins {
    id("prettymap-module")
}

repositories {
    maven("https://repo.incredibleplugins.com/releases") {
        content { includeGroup("com.incredibleplugins") }
    }
}

dependencies {
    compileOnly(libs.lands) { isTransitive = false }
    testImplementation(testFixtures(project(":")))
    testImplementation(libs.lands) { isTransitive = false }
}
