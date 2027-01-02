# Building and finding your way around

You need Java 25, and Node 22.18 or newer for the tests of the page.

| Command | What it does |
| --- | --- |
| `./gradlew build` | Builds everything, checks the style and runs the tests |
| `./gradlew collectJars` | Puts the plugin and all modules into `build/jars` |
| `./gradlew runServer` | Starts a Paper test server in `run/` with the plugin and all modules |
| `./gradlew browserTest` | Opens the page of a tiny city in Chrome, which has to be installed |
| `./gradlew apiJar` | Builds what other plugins compile against, in `platforms/paper/plugin/build/libs` |

## Folders

| Folder | Gradle project | What is in it |
| --- | --- | --- |
| `api` | `:api` | What plugins and mods of every platform may use, such as `Marker` |
| `core` | `:core` | The map itself: reading worlds, drawing, the web server, the page, the settings and most tests |
| `platforms/paper/plugin` | `:paper` | The Paper plugin: start, commands, events, and `PrettyMapApi` |
| `platforms/paper/modules/<name>` | `:paper-<name>` | The modules for Paper. Their jars are named `prettymap-<name>` |

`api` and `core` cannot use Bukkit or Paper: neither is there when they are compiled. Whatever needs the server goes into a platform.

Paper is the only platform so far. Fabric is planned next.

## Adding a platform

1. Make `platforms/<platform>/plugin` and add it to `settings.gradle.kts`. Let it depend on `:core`.
2. Give it a configuration `distribution` with its jars, as `:paper` has, and add that to `distributions` in the `build.gradle.kts` of the root. `collectJars` then picks them up.
3. Write what `platforms/paper/plugin` does for Paper: start and stop the map, describe the worlds, tell the map what changes (`LiveChunks`), and add the commands.

Three things work differently away from Paper:

- **The API:** `PrettyMapApi` takes a Bukkit `Plugin`, so another platform needs an entry point of its own. Markers and layers are shared.
- **Modules:** they are loaded by [plugin-infrastructure](https://github.com/MCCitiesNetwork/plugin-infrastructure), which only knows Bukkit plugins.
- **Libraries:** Paper brings Adventure, Gson, JOML and LZ4 along. `core/build.gradle.kts` lists them. Where the server lacks one, the mod has to bring it.
