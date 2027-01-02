plugins {
    id("prettymap-paper-module")
}

repositories {
    mavenCentral()
}

dependencies {
    // Alone, as it brings along libraries that lie elsewhere in the plugin
    compileOnly(libs.plotsquared) { isTransitive = false }
    // Only so that the compiler can read the classes of PlotSquared
    compileOnly(libs.guice) { isTransitive = false }
}
