rootProject.name = "prettymap"

// Modules put things of other plugins on the map. PrettyMap loads them from its folder and knows nothing about them.
for (name in listOf("players", "realty", "directions", "chunkyborder", "chestshop", "nexo", "griefprevention", "playerwarps", "towny", "lands", "plotsquared", "quickshop")) {
    include("prettymap-$name")
    project(":prettymap-$name").projectDir = file("modules/$name")
}
