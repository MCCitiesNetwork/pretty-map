plugins {
    id("prettymap-paper-module")
}

repositories {
    maven("https://repo.paradaux.io/releases")
}

dependencies {
    compileOnly(libs.treasury)
    testImplementation(libs.treasury)
}
