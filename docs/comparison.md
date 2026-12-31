# Compared with other maps

## Drawing the same city

One world, a circle of 6 km across with a large city, drawn from nothing on the same computer (Apple M4, Paper 26.3, 3 GB of memory for the server), in December 2026.

| | PrettyMap | BlueMap 5.31 | squaremap 1.4.4 |
| --- | --- | --- | --- |
| View | 3D | 3D | Flat |
| Time | 67 s | 1 h 16 min | 15 s |
| Processor time | 1.1 min | 153 min | 0.8 min |
| Space on disk | 58 MB | 2.2 GB | 16 MB |

- PrettyMap was allowed one whole processor core (`core-percent: 100`). Its default is half a core, which takes about twice as long. More cores make it faster: 200 took 32 s and 400 took 18 s.
- Right after drawing, PrettyMap's map takes 90 MB. While there is nothing to draw it is packed to 58 MB and the lamps for the night are found, which took another 0.6 min of processor time.
- BlueMap used its default of one thread. We measured it once, while other work ran on the computer, so its time would be somewhat shorter on a quiet one. Processor time is the fairer figure. The other two are the mean of two runs each on a quiet computer.
- squaremap used several cores, which is its default.
- Pl3xMap ran out of memory with 3 GB, and we did not try it with more. We did not measure dynmap.
- We measured this ourselves on one world. Yours will give other figures.

## What they do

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

## When another one suits you better

- **BlueMap** if you need another platform than Paper, an older Minecraft version, or the map in an SQL database.
- **squaremap** if a flat map is enough. It takes a little less work to draw, and less space.
- **dynmap** if you need an older Minecraft version or storage in S3.
