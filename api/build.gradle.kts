plugins {
    `java-library`
    id("prettymap-conventions")
}

dependencies {
    // Worlds are named by its keys. Each platform brings it along
    compileOnlyApi(libs.adventure.key)
}
