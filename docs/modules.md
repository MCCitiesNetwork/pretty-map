# Modules

Modules are small jars that add players and support for other plugins. Put the ones you want into `plugins/PrettyMap/modules/` and restart the server. If a module's plugin is missing, the module says so in the log and does nothing.

| Jar | Needs | What it adds |
| --- | --- | --- |
| `prettymap-players` | | Players as little people with their own skins, or as faces on pins from far away, and a list of players. With `/prettymap show`, `show pin` and `hide`, players choose how much the map shows of them |
| `prettymap-realty` | Realty, WorldGuard | Plots for sale and plots for rent, both off at first. They show the price, never the owner. The settings can add all other plots, and links to your website |
| `prettymap-directions` | Directions, WorldGuard | Stations and bus stops, with the lines that stop there. Draw the lines themselves in `markers.yml` |
| `prettymap-chunkyborder` | Chunky, ChunkyBorder | The border of each world, in the style set in ChunkyBorder's `config.yml`. With `show-beyond: false` the map ends at the border. Then also give each world in `worlds.yml` the middle and radius of its border, or there is empty sky around the land |
| `prettymap-chestshop` | ChestShop and Treasury of [hibernia-economy](https://github.com/ParadauxIO/hibernia-economy) | Every shop with its item, prices, stock and owner, off at first. The search finds an item in all shops, cheapest first. Shops that their owner has hidden from `/find` are left out |
| `prettymap-griefprevention` | GriefPrevention 16.18 or GriefPrevention3D 19.3 | Every claim with its size, off at first. Administrative claims have another colour. Shaped and 3D claims of GriefPrevention3D keep their real shape. The settings can add owners and trusted players, which everybody who opens the map would then see |
| `prettymap-playerwarps` | [PlayerWarps](https://docs.olziedev.com/projects/playerwarps) by Olzie, 7.8 or newer | Every warp with its owner, description, category, rating, visits, price and the command to go there. The search finds warps by name. Sponsored warps have their own icon. Locked warps never show. Warps with a password or whitelist only show if you turn that on. If warps cover too much of the map, lower `farthest` in the settings |
| `prettymap-towny` | [Towny](https://github.com/TownyAdvanced/Towny) 0.103.3 | See [Towny](#towny) |
| `prettymap-lands` | [Lands](https://wiki.incredibleplugins.com/lands) 9.8 | See [Lands](#lands) |
| `prettymap-plotsquared` | [PlotSquared](https://github.com/IntellectualSites/PlotSquared) 7.7 | See [PlotSquared](#plotsquared) |
| `prettymap-quickshop` | [QuickShop-Hikari](https://modrinth.com/plugin/quickshop-hikari) 6.3 | See [QuickShop-Hikari](#quickshop-hikari) |
| `prettymap-nexo` | Nexo 1.31 | Furniture where it stands, with its colour, and lamps and doors in their current state. Uses the latest resource pack that Nexo has made. When Nexo makes a new one, the map follows without a restart |

[Settings](settings.md#modules) lists what you can change for each module, such as what shows, colours, icons and texts.

## Towny

- The land of every town on the ground, in its Towny colour, with gaps where nothing is claimed. Visitors can view it by town (the default) or by nation.
- Icons for towns, capitals, outposts and ruined towns, and the names of nations from far away.
- Plots for sale with their price, and shops, embassies, arenas, inns, farms and banks, all off at first.
- The search finds towns, nations and mayors.

Spawn points only show for public towns. Residents' names, banks and taxes are hidden unless you turn them on in the settings. Wars and sieges do not show.

## Lands

- The claimed chunks of every land on the ground, in the colour of its name in Lands or else its web map colour, with gaps where nothing is claimed. Visitors can view them by land (the default) or by nation.
- Each land's own icon from Lands, including heads, with a crown for capitals, and the names of nations from far away.
- The search finds lands, nations and owners.

Spawn points only show if visitors can go there. Admin lands only show if their `listed` flag is on in Lands. Camps, members' names, banks and upkeep are hidden. The settings can show all of these. Wars, rentals and the areas inside a land do not show.

## PlotSquared

- Every claimed plot on the ground, with a colour for each owner. Merged plots are one plot with their real outline, even as an L or a ring. Up close, names are on the plots.
- The panel shows the owner, size, price and rating, and the command to go there if visitors can use it.
- Plots for sale with their price, and free plots, as layers of their own, off at first.
- The search finds plots by owner, alias or id, such as `3;4`.

Plots with the flag `hide-info` only show their id and size. Trusted, added and denied players are hidden unless you turn them on in the settings. Worlds with a single plot each do not show.

## QuickShop-Hikari

- Every shop as the item it trades, off at first. A ring shows whether it sells, buys or is sold out.
- The panel shows the price of one item, of a deal and of a full stack, how many are in stock or how many it still buys, enchantments and potions, the shop's name and its owner.
- The search finds an item in all shops: the cheapest first, then shops that buy it, then those that are sold out.

Shops are left out if visitors cannot find them with `/qs find` or are not allowed to look at them.

## How soon changes show

| Module | A change shows | Everything is read again |
| --- | --- | --- |
| Realty | Within about a second | Every hour |
| ChunkyBorder | At once. Only the land between the old and the new border is drawn again | |
| GriefPrevention | Within about two seconds, or half a minute if a command or another plugin made it without an event | Every 30 seconds |
| PlayerWarps | Within about three seconds, or half a minute if made on another server of the network | Every 30 seconds |
| Towny | Within about two seconds, or ten if Towny does not report it, as with `/t set mapcolor` | Every 10 seconds |
| Lands | Within about two seconds, or ten for colours, categories and banks, which Lands does not report. `show-changes-every` in its settings can hold changes back | Every 10 seconds |
| PlotSquared | Within about two seconds, or three for a new alias, because PlotSquared looks up names first | Every 10 seconds |
| QuickShop-Hikari | Within about two seconds, including each sale. If a hopper fills a chest, the map updates once QuickShop counts again, for example when somebody clicks the shop or closes the chest | |
| ChestShop, Directions | Within a minute | Every minute |
| Nexo | Within about half a second. Lamps and doors that another plugin switches can take longer | |

`read-again-after` in a module's settings changes the last column.

## Writing a module

Modules use [plugin-infrastructure](https://github.com/MCCitiesNetwork/plugin-infrastructure). To write one, start from a folder in `platforms/paper/modules/`. A separate plugin can also put markers on the map: see [Markers](markers.md).

## Hearing clicks on the map

A script that a module adds to the page can react to clicks and taps on the map:

```js
import { onClick } from '../land.js';

onClick(({ x, y, z }) => {
	if (!isMeasuring) return false;
	addPoint(x, y, z);
	return true;
});
```

`x` and `z` are the place on the land, also on a hill, and are not rounded. Buildings do not count. `y` is the height that the page shows for that place. It is only as exact as described under [Measuring](using.md#measuring), and -64 where there is no land. Far from the middle of the picture, the exact height is sometimes not loaded yet, and `y` is too low until then. `view.whenHeights` waits for it.

Return `true` to take the click: no other module gets it, and the open panel stays open. Return at once, so do not use an `async` function.

You do not get clicks on markers or players, dragging, pinching, presses longer than half a second, right clicks, or clicks on the sky. Clicks are never sent to the server.
