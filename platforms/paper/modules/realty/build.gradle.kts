plugins {
    id("prettymap-paper-module")
}

repositories {
    maven("https://maven.minecraftcitiesnetwork.com/releases")
}

dependencies {
    compileOnly(libs.realty)
}
