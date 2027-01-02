<div align="center">

<img src="docs/images/logo.svg" alt="" width="128" height="128">

# PrettyMap

A fast 3D web map of your Minecraft world, for Paper

**[Open the live demo](https://map.democracycraft.net)** · [Download](https://github.com/MCCitiesNetwork/pretty-map/releases) · [Compare](#compared-with-other-maps)

<a href="https://map.democracycraft.net"><img src="docs/images/flight.avif" alt="A flight over a city, through a market street and a house, and back past lit towers at night" width="100%"></a>

</div>

| In the streets | Flat |
| --- | --- |
| <img src="docs/images/street.jpg" alt="Buildings and train tracks from close by"> | <img src="docs/images/flat.jpg" alt="The same city from straight above"> |
| **With markers** | **As a globe** |
| <img src="docs/images/markers.jpg" alt="Train lines, stations and places on the map"> | <img src="docs/images/globe.jpg" alt="Another world as a planet, from far away"> |

- **Fast to draw:** a city 6 km across takes less than a minute with one CPU core, and 49 MB of disk space.
- **Always up to date:** a new block shows up in less than a second, even on pages that are already open.
- **Easy on your server:** drawing uses half a CPU core unless you allow more, and pauses while the server is busy.
- **One jar:** no database and no second program to run.
- **Players, search and markers:** follow a player, find a place, or add your own markers.
- **Day and night:** at night the world's own lamps light the map, and it can follow the time in the world.
- **Tools:** measure lines and areas, show contour lines, height colours or a map art grid, or raise the sea level.
- **Link previews:** Discord and other chats show a picture of the linked place.

## Install

You need Paper 26.2, 26.3 or 26.4.1, and Java 25.

1. Put `prettymap-<version>.jar` from the [releases page](https://github.com/MCCitiesNetwork/pretty-map/releases) into `plugins/` and start the server.
2. Run `prettymap accept` in the console. Operators and players with the permission `prettymap.admin` can also click it in chat when they join. This lets your server download its own copy of Minecraft's textures, which belong to Mojang.
3. Run `/map` in the game. It guesses the address of the map. If the link opens, click the command below it to save the address. From then on `/map` gives players that link.

The map is drawn from the middle outwards, so the edges appear last.

**The link does not open?** The map uses port 8110, which must be open in your firewall. On a rented server you usually need to add a second port in your host's panel. Set it as `port` in `plugins/PrettyMap/settings/web.yml`, then run `/prettymap reload`. `/prettymap status` shows whether anybody outside your network has opened the map.

Anybody who can reach that port can see the map.

Optional:

- **Players on the map:** put `prettymap-players-<version>.jar` into `plugins/PrettyMap/modules/` and restart. There are [modules for other plugins](#modules) too.
- **A larger map or more worlds:** edit `plugins/PrettyMap/settings/worlds.yml`, then run `/prettymap reload`. By default the map covers your main world up to its border, or 3000 blocks around spawn.
- **Your own domain with https:** see [docs/https.md](docs/https.md). The map loads faster with https, and in Safari it runs several times faster. Set the link for players with `/prettymap link https://map.example.com`.

## Compared with other maps

The same city, a circle 6 km across, drawn from scratch on the same computer (Apple M4, 3 GB of memory for the server). We measured PrettyMap 0.2.0 in January 2027 and the others in December 2026.

| | PrettyMap | BlueMap 5.31 | squaremap 1.4.4 |
| --- | --- | --- | --- |
| View | 3D | 3D | Flat |
| Time | **50 s** | 1 h 16 min | 15 s |
| CPU time | **1.0 min** | 153 min | 0.8 min |
| Disk space | **49 MB** | 2.2 GB | 16 MB |

PrettyMap was allowed one CPU core, and BlueMap used its default of one thread. We measured this ourselves on one world, so your numbers will differ. [How we measured, and when another map is the better choice](docs/comparison.md).

| | PrettyMap | BlueMap | squaremap | Pl3xMap | dynmap |
| --- | --- | --- | --- | --- | --- |
| View | 3D, angled, flat, free flight, globe | 3D, flat, free flight | Flat | Flat | Flat, or angled pictures |
| A changed block shows up | In less than a second | Each region file at most once a minute, by default | About a second after its picture is saved | Not checked | Live, no time stated |
| Players with faces | Yes, a module | Yes | Yes | Yes | Yes |
| Follow a player | Yes | Yes | Yes | Yes | Not checked |
| Search | Players, places, coordinates, items in shops with a module | Markers | No | No | Not checked |
| Markers from plugins | Yes | Yes | Yes | Yes | Yes |
| Runs on | Paper 26.2 to 26.4.1 | Paper, Folia, Spigot, Fabric, Forge, NeoForge, Sponge, or without a server | Paper, Fabric, NeoForge, Sponge | Paper, Spigot, Fabric | Paper, Spigot, Fabric, Forge |
| Stores the map in | Files | Files or SQL | Files | Files | Files, SQL or S3 |

The other columns are based on each project's own documentation and files. Tell us if something is wrong or outdated.

## Modules

Modules are separate jars for `plugins/PrettyMap/modules/`. Install only the ones you want. [What each one does and its settings](docs/modules.md).

| Jar | Needs | Shows |
| --- | --- | --- |
| `prettymap-players` | | Players as little people with their own skins |
| `prettymap-realty` | Realty, WorldGuard | Plots for sale and for rent |
| `prettymap-chestshop` | ChestShop and Treasury of [hibernia-economy](https://github.com/ParadauxIO/hibernia-economy) | Shops, with search for the cheapest |
| `prettymap-directions` | Directions, WorldGuard | Stations and bus stops |
| `prettymap-chunkyborder` | Chunky, ChunkyBorder | The border of each world |
| `prettymap-griefprevention` | GriefPrevention or GriefPrevention3D | Claims |
| `prettymap-playerwarps` | PlayerWarps by Olzie | Warps, with search |
| `prettymap-towny` | Towny | Towns, nations, outposts and plots, with search |
| `prettymap-lands` | Lands | Lands and nations, with search |
| `prettymap-plotsquared` | PlotSquared | Plots, merged plots as one, and free plots, with search |
| `prettymap-quickshop` | QuickShop-Hikari | Shops as the item they trade, with search for the cheapest |
| `prettymap-nexo` | Nexo 1.31 | Furniture and your own textures |

## More

- [Using the map](docs/using.md): opening it, links to a place, worlds, search, measuring, night, players, commands and permissions
- [Settings](docs/settings.md): what is in which file, and what you can delete
- [Customising the page](docs/own-page.md): your own HTML, CSS and JavaScript
- [Markers](docs/markers.md): your own points, lines and areas, from a file or a plugin
- [API](docs/api.md): heights for plugins; worlds, heights, markers and players for websites
- [https and reverse proxies](docs/https.md)
- [How it works](docs/how-it-works.md)
- [Building](docs/building.md): commands, folders, and how to add a platform

The map shows heights from -64 to 319. Visitors can read signs up close, unless you [turn that off](docs/settings.md).

## Licence

PrettyMap is free software under the [GNU General Public License, version 3](LICENSE). You can use, change and share it. If you share a changed version, you must share its code under the same licence.

## Libraries

The jar contains Jetty, Configurate, GeAnTyRef, option and plugin-infrastructure. Their licences are in `META-INF/licenses` inside it.
