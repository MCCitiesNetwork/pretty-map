plugins {
    id("prettymap-paper-module")
}

repositories {
    maven("https://repo.codemc.io/repository/ghost-chu/")
}

dependencies {
    // Alone, as they bring along the libraries of other plugins
    compileOnly(libs.quickshop.api) { isTransitive = false }
    compileOnly(libs.quickshop.common) { isTransitive = false }
    testImplementation(testFixtures(project(":paper")))
    testImplementation(libs.quickshop.api) { isTransitive = false }
    testImplementation(libs.quickshop.common) { isTransitive = false }
}
