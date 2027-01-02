plugins {
    id("prettymap-paper-module")
}

repositories {
    maven("https://repo.nexomc.com/releases/")
}

dependencies {
    // What it needs itself comes with it on the server
    compileOnly(libs.nexo) { isTransitive = false }
    testImplementation(libs.nexo) { isTransitive = false }
}
