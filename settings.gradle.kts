rootProject.name = "prettymap"

// What other plugins and mods may use, and the map itself. Neither knows anything of a server's own API.
include("api", "core")

// Each platform has a folder with the plugin or mod itself and one with its modules. Projects are named by their platform, as two of them may have a module for the same thing.
include("paper")
project(":paper").projectDir = file("platforms/paper/plugin")

// Modules put things of other plugins on the map. PrettyMap loads them from its folder and knows nothing about them.
for (name in listOf("players", "realty", "directions", "chunkyborder", "chestshop", "nexo", "griefprevention", "playerwarps", "towny", "lands", "plotsquared", "quickshop")) {
    include("paper-$name")
    project(":paper-$name").projectDir = file("platforms/paper/modules/$name")
}
