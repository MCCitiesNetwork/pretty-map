plugins {
    id("prettymap-paper-module")
}

repositories {
    maven("https://jitpack.io") {
        content { includeGroup("com.github.GriefPrevention") }
    }
}

dependencies {
    // Alone, as it brings along an old Bukkit API that would hide Paper's
    compileOnly(libs.griefprevention) { isTransitive = false }
    testImplementation(libs.griefprevention) { isTransitive = false }
}
