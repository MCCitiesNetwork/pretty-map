<div align="center">

<img src="docs/images/logo.svg" alt="" width="128" height="128">

# PrettyMap

A fast 3D web map of your Minecraft world, for Paper

**[Open the live demo](https://map.democracycraft.net)** · [Download](https://github.com/MCCitiesNetwork/pretty-map/releases) · [Compare](#compared-with-other-maps)

<a href="https://map.democracycraft.net"><img src="docs/images/flight.avif" alt="A flight from high above a city, over a bridge and between its buildings" width="100%"></a>

</div>

| In the streets | Flat |
| --- | --- |
| <img src="docs/images/street.jpg" alt="Buildings and train tracks from close by"> | <img src="docs/images/flat.jpg" alt="The same city from straight above"> |
| **With markers** | **As a globe** |
| <img src="docs/images/markers.jpg" alt="Train lines, stations and places on the map"> | <img src="docs/images/globe.jpg" alt="Another world as a planet, from far away"> |

- **Quick to draw:** a city 6 km across in about a minute, in 58 MB on disk.
- **Always up to date:** a new block shows in less than a second, on pages that are open too.
- **Easy on your server:** drawing takes half a processor core unless you allow more, and stops while the server is busy.
- **One jar:** no database and no other program.
- **Players, search and markers:** follow a player, find a place, or put your own things on the map.
- **Day and night:** at night the city's own lamps light it, and the map can follow the time in the world.
- **Tools:** measure lines and areas, show contour lines, height colours or a grid for map art, or raise the sea.
- **Links with a picture:** Discord and other chats show the place that a link leads to.

## Install

You need Paper 26.2, 26.3 or 26.4.1, and Java 25.

1. Put `prettymap-<version>.jar` from the [releases page](https://github.com/MCCitiesNetwork/pretty-map/releases) into `plugins/` and start the server.
2. Type `prettymap accept` into the console, or click it in the chat when you join as an operator or with the permission `prettymap.admin`. The map needs Minecraft's textures. They belong to Mojang, so your server downloads its own copy.
3. Type `/map`. It guesses the map's address: click it to try it. If the map opens, click the command below it to save the address, and `/map` gives players that link from then on. The map fills up from the middle outwards.

**The address does not open?** The map is on port 8110, and a firewall or your host has to let that through. A rented server mostly needs a second port: ask for one in the panel of your host, write it at `port` in `plugins/PrettyMap/settings/web.yml`, and use `/prettymap reload`. `/prettymap status` says whether somebody from outside got in.

Everybody who can reach that port sees the map.

Then, as you like:

- **Players on the map:** put `prettymap-players-<version>.jar` into `plugins/PrettyMap/modules/` and restart. There are [more modules](#modules) for other plugins.
- **A larger map or more worlds:** change `plugins/PrettyMap/settings/worlds.yml` and run `/prettymap reload`. It begins with your main world, up to its border or 3000 blocks around its spawn.
- **An address of your own with https:** see [docs/https.md](docs/https.md). The map loads faster then, and Safari runs it several times slower without. `/prettymap link https://map.example.com` gives players that address.

## Compared with other maps

The same city, a circle 6 km across, drawn from nothing on the same computer (Apple M4, 3 GB for the server, December 2026):

| | PrettyMap | BlueMap 5.31 | squaremap 1.4.4 |
| --- | --- | --- | --- |
| View | 3D | 3D | Flat |
| Time | **67 s** | 1 h 16 min | 15 s |
| Processor time | **1.1 min** | 153 min | 0.8 min |
| Space on disk | **58 MB** | 2.2 GB | 16 MB |

PrettyMap was allowed one processor core here, and BlueMap had its default of one thread. We measured this ourselves on one world, so yours will give other figures. [How we measured, and when another map suits you better](docs/comparison.md).

| | PrettyMap | BlueMap | squaremap | Pl3xMap | dynmap |
| --- | --- | --- | --- | --- | --- |
| View | 3D, angled, flat, free flight, globe | 3D, flat, free flight | Flat | Flat | Flat, or angled pictures |
| A changed block shows | In less than a second | Each region file at most once a minute, by default | About a second after its picture is saved | Not checked | Live, no time stated |
| Players with faces | Yes, a module | Yes | Yes | Yes | Yes |
| Follow a player | Yes | Yes | Yes | Yes | Not checked |
| Search | Players, places, coordinates, items in shops with a module | Markers | No | No | Not checked |
| Markers from plugins | Yes | Yes | Yes | Yes | Yes |
| Runs on | Paper 26.2 to 26.4.1 | Paper, Folia, Spigot, Fabric, Forge, NeoForge, Sponge, or without a server | Paper, Fabric, NeoForge, Sponge | Paper, Spigot, Fabric | Paper, Spigot, Fabric, Forge |
| Stores the map in | Files | Files or SQL | Files | Files | Files, SQL or S3 |

The other columns come from each project's own documentation and files. Tell us if something is wrong or out of date.

## Modules

Small jars for `plugins/PrettyMap/modules/`. Take only those you want. [What each does and its settings](docs/modules.md).

| Jar | Needs | Shows |
| --- | --- | --- |
| `prettymap-players` | | Players as little people with their own skins |
| `prettymap-realty` | Realty, WorldGuard | Plots for sale and for rent |
| `prettymap-chestshop` | ChestShop and Treasury of [hibernia-economy](https://github.com/ParadauxIO/hibernia-economy) | Shops, and which sells an item for the least |
| `prettymap-directions` | Directions, WorldGuard | Stations and bus stops |
| `prettymap-chunkyborder` | Chunky, ChunkyBorder | The border of each world |
| `prettymap-griefprevention` | GriefPrevention or GriefPrevention3D | Claims |
| `prettymap-playerwarps` | PlayerWarps by Olzie | Warps, with search |
| `prettymap-towny` | Towny | Towns, nations, outposts and plots, with search |
| `prettymap-lands` | Lands | Lands and nations, with search |
| `prettymap-plotsquared` | PlotSquared | Plots, merged ones as one, and free plots, with search |
| `prettymap-quickshop` | QuickShop-Hikari | Shops as the item they trade, with search for the cheapest |
| `prettymap-nexo` | Nexo 1.31 | Furniture and your own textures |

## More

- [Using the map](docs/using.md): how it opens, links to a place, several worlds, search, measuring, night, players, commands and permissions
- [Settings](docs/settings.md): which file has what, and what may be deleted
- [Changing the page yourself](docs/own-page.md): your own HTML, CSS and JavaScript
- [Markers](docs/markers.md): your own points, lines and areas, from a file or a plugin
- [API](docs/api.md): heights for plugins, and worlds, heights, markers and players for websites
- [Https and reverse proxies](docs/https.md)
- [How it works](docs/how-it-works.md)

It draws heights from -64 to 319. Visitors can read signs from close by, unless you [switch that off](docs/settings.md).

## Licence

PrettyMap is free software under the [GNU General Public License, version 3](LICENSE). You may use, change and share it. Whoever shares a changed version shares its code under the same licence.

## Libraries

The jar contains Jetty, Configurate, GeAnTyRef, option and plugin-infrastructure. Their licences are in `META-INF/licenses` inside it.
