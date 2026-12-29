# Modules

Players on the map and everything about other plugins are modules: small jars that go into `plugins/PrettyMap/modules/`. Take only those you want, and restart the server. A module whose plugin is missing says so in the log and does nothing.

| Jar | Needs | What it adds |
| --- | --- | --- |
| `prettymap-players` | | Players as little people with their own skins, or as faces on pins from afar, the list of players, and `/prettymap show`, `show pin` and `hide`, with which players choose how much the map shows of them |
| `prettymap-realty` | Realty, WorldGuard | Plots for sale and plots for rent, both off at first. They say the price, never whose the plot is. With `other-plots: true` in its settings all other plots are there as well, also off at first, so that the search finds every plot. With `listing` there each links to its page on your website |
| `prettymap-directions` | Directions, WorldGuard | Stations and bus stops, with the lines that stop there. Draw the lines themselves in `markers.yml` |
| `prettymap-chunkyborder` | Chunky, ChunkyBorder | The border of each world. Its name, colour, width and whether it is shown at first come from `map-options` in ChunkyBorder's `config.yml`. The map ends at the border, unless `show-beyond` in the module's settings is `true`. Give each world in `worlds.yml` the middle and radius of its border, or there is empty sky around the land |
| `prettymap-chestshop` | ChestShop and Treasury of [hibernia-economy](https://github.com/ParadauxIO/hibernia-economy) | Every shop with its item, prices, stock and owner, off at first. The search finds an item in all shops and lists the cheapest first. Shops that their owner has hidden from `/find` are left out |
| `prettymap-griefprevention` | GriefPrevention 16.18 or GriefPrevention3D 19.3 | Every claim with its size, off at first. Administrative claims have another colour. Shaped and 3D claims of GriefPrevention3D have their real form. Its settings can add owners (`owners`), who may build or open containers (`trusted`), subdivisions and walls, choose which worlds and players are shown, and change colours and texts. Everybody who opens the map sees what `owners` and `trusted` add, so both are off until you want that |
| `prettymap-playerwarps` | [PlayerWarps](https://docs.olziedev.com/projects/playerwarps) by Olzie, 7.8 or newer | Every warp with its owner, description, category, rating, visits, price and the command to go there. The search finds them by name, and sponsored warps have an icon of their own. Locked warps never show, and those with a password or whitelist only with `restricted: true`. `owners: false` leaves out whose a warp is. Its settings also choose which warps are shown, their icons and their texts. Where many warps hide the land, lower `farthest` |
| `prettymap-nexo` | Nexo 1.31 | Furniture where it stands, with its colour, and lamps and doors as they are. Uses the resource pack that Nexo has made last, and changes the map when Nexo makes a new one, without a restart |

Settings of a module are in `plugins/PrettyMap/settings/modules/<name>.yml`, and `/prettymap reload` reads them again.

A plot's new price or tenant shows within about a second. Every hour all plots are read again. A changed border shows at once too, and only the land where it was and where it is now is drawn again. A new, changed or deleted claim shows within about two seconds, and within half a minute when a command or another plugin did it without telling (`read-again-after`). A new, changed or removed warp shows within about three seconds, and within half a minute when it was changed on another server of the network. All shops are read again every minute. Furniture shows in about half a second; lamps and doors that another plugin switches can take longer.

Modules use [plugin-infrastructure](https://github.com/MCCitiesNetwork/plugin-infrastructure). To write one, start from a folder in `modules/`. A plugin of its own can put markers on the map as well: [docs/markers.md](markers.md).

## Hearing clicks on the map

A script that a module adds to the page can hear where the map was clicked or tapped:

```js
import { onClick } from '../land.js';

onClick(({ x, y, z }) => {
	if (!isMeasuring) return false;
	addPoint(x, y, z);
	return true;
});
```

`x` and `z` are the place on the land, also on a hill, and not rounded. Buildings do not count. `y` is the height that the page itself shows for that place, and as rough ([Measuring](using.md#measuring)), or -64 where there is no land. Far away from the middle of the picture the exact height may still be on its way, and `y` is too low until then. `view.whenHeights` waits for it.

Return `true` to take the click: no other module hears of it, and the open panel stays open. A click on a marker or a player belongs to them and does not come here. Neither does dragging, pinching, holding for longer than half a second, a right click, or a click on the sky. Return at once, so not from an `async` function. The server hears nothing of clicks.
