plugins {
    id("prettymap-paper-module")
}

repositories {
    maven("https://repo.codemc.io/repository/maven-releases/")
}

dependencies {
    listOf(libs.chunky, libs.chunkyborder).forEach {
        compileOnly(it)
        testImplementation(it)
    }
}
