# Modules

Players on the map and everything about other plugins are modules: small jars that go into `plugins/PrettyMap/modules/`. Take only those you want, and restart the server. A module whose plugin is missing says so in the log and does nothing.

| Jar | Needs | What it adds |
| --- | --- | --- |
| `prettymap-players` | | Players as little people with their own skins, or as faces on pins from afar, the list of players, and `/prettymap show`, `show pin` and `hide`, with which players choose how much the map shows of them |
| `prettymap-realty` | Realty, WorldGuard | Plots for sale and plots for rent, both off at first. They say the price, never whose the plot is. Its settings can add all other plots, and links to your website |
| `prettymap-directions` | Directions, WorldGuard | Stations and bus stops, with the lines that stop there. Draw the lines themselves in `markers.yml` |
| `prettymap-chunkyborder` | Chunky, ChunkyBorder | The border of each world, which looks as ChunkyBorder's `config.yml` says. With `show-beyond: false` the map is trimmed at the border. Then give each world in `worlds.yml` the middle and radius of its border as well, or there is empty sky around the land |
| `prettymap-chestshop` | ChestShop and Treasury of [hibernia-economy](https://github.com/ParadauxIO/hibernia-economy) | Every shop with its item, prices, stock and owner, off at first. The search finds an item in all shops and lists the cheapest first. Shops that their owner has hidden from `/find` are left out |
| `prettymap-griefprevention` | GriefPrevention 16.18 or GriefPrevention3D 19.3 | Every claim with its size, off at first. Administrative claims have another colour. Shaped and 3D claims of GriefPrevention3D have their real form. Its settings can add owners and who is trusted, both off at first, as everybody who opens the map would see that |
| `prettymap-playerwarps` | [PlayerWarps](https://docs.olziedev.com/projects/playerwarps) by Olzie, 7.8 or newer | Every warp with its owner, description, category, rating, visits, price and the command to go there. The search finds them by name, and sponsored warps have an icon of their own. Locked warps never show, and those with a password or whitelist only when its settings say so. Where many warps hide the land, lower `farthest` there |
| `prettymap-towny` | [Towny](https://github.com/TownyAdvanced/Towny) 0.103.3 | The land of every town on the ground, with gaps where nothing is claimed, in the colour it has in Towny. The map can be looked at by town, which it is at first, or by nation. Icons for towns, capitals, outposts and ruined towns, and the names of nations from afar. Plots for sale with their price, and shops, embassies, arenas, inns, farms and banks are off at first. The search finds towns, nations and mayors. The place where people arrive shows only for public towns. Names of residents, banks and taxes stay hidden until its settings say otherwise. Wars and sieges do not show |
| `prettymap-lands` | [Lands](https://wiki.incredibleplugins.com/lands) 9.8 | The claimed chunks of every land on the ground, with gaps where nothing is claimed, in the colour that Lands gives it for web maps. The map can be looked at by land, which it is at first, or by nation. Each land has the icon that it has in Lands, also a head, with a crown for capitals, and there are the names of nations from afar. The search finds lands, nations and owners. The place where people arrive shows only when visitors may go there. Admin lands show only with the flag `listed` switched on in Lands, and camps not at all, until its settings say otherwise. Names of members, banks and upkeep stay hidden until then, too. Wars, rentals and the areas inside of a land do not show |
| `prettymap-plotsquared` | [PlotSquared](https://github.com/IntellectualSites/PlotSquared) 7.7 | Every claimed plot on the ground. Merged plots are one, with their real outline, also when they are an L or a ring. Each owner has a colour. Close up names stand on the plots. The panel says whose a plot is, its size, price and rating, and the command to go there when visitors may. The search finds plots by owner, alias or id, such as `3;4`. Plots for sale and free plots are layers of their own, off at first, with their price. Plots with the flag `hide-info` show only their id and size. Who is trusted, added or denied stays hidden until its settings say otherwise. Worlds with a single plot each do not show |
| `prettymap-quickshop` | [QuickShop-Hikari](https://modrinth.com/plugin/quickshop-hikari) 6.3 | Every shop as the item that it trades, off at first, with a ring that says whether it sells, buys or is sold out. The panel says the price of one, of a deal and of a full stack, how many are in stock or how many it still takes, enchantments and potions, the name of the shop and the owner. The search finds an item in all shops and lists the cheapest first, then shops that buy it, and last those that are sold out. Shops that visitors do not find with `/qs find` or may not look at are left out |
| `prettymap-nexo` | Nexo 1.31 | Furniture where it stands, with its colour, and lamps and doors as they are. Uses the resource pack that Nexo has made last, and changes the map when Nexo makes a new one, without a restart |

What you can choose for each, such as what shows, colours, icons and texts, is in [docs/settings.md](settings.md#modules).

A plot's new price or tenant shows within about a second. Every hour all plots are read again as well. A changed border shows at once too, and only the land where it was and where it is now is drawn again. A new, changed or deleted claim shows within about two seconds, and within half a minute when a command or another plugin did it without telling. A new, changed or removed warp shows within about three seconds, and within half a minute when it was changed on another server of the network. A new, changed or deleted town, nation or plot shows within about two seconds, and within ten when Towny does not tell of it, as with `/t set mapcolor`. The same goes for lands and their nations, where Lands does not tell of colours, categories and banks, unless `show-changes-every` in the settings of that module holds changes back. A claimed, merged, sold or deleted plot shows within about two seconds, and a new alias within about three, as PlotSquared looks up names first. A new, changed or deleted shop of QuickShop-Hikari shows within about two seconds, and so does each sale. When a hopper fills a chest, the map knows once QuickShop counts again, such as when somebody clicks the shop or closes the chest. Shops of ChestShop and stops are all read again every minute. `read-again-after` in the settings of a module changes such times. Furniture shows in about half a second; lamps and doors that another plugin switches can take longer.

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
