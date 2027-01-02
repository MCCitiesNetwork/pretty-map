plugins {
    id("prettymap-paper-module")
}

repositories {
    maven("https://repo.glaremasters.me/repository/towny/") {
        content { includeGroup("com.palmergames.bukkit.towny") }
    }
}

dependencies {
    // Alone, as it brings along whatever other plugins it works with
    compileOnly(libs.towny) { isTransitive = false }
    testImplementation(libs.towny) { isTransitive = false }
}
