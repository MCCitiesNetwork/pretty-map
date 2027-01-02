# Settings

All settings are in `plugins/PrettyMap/settings/`. The plugin creates each file once and never changes it afterwards.

| File | What is in it |
|---|---|
| `worlds.yml` | The worlds on the map, and the area of each |
| `page.yml` | How the page looks and what it does |
| `web.yml` | Address, port, link, https, and access for other websites |
| `server.yml` | Drawing, resource packs, and other names for the command |
| `messages.yml` | The texts for visitors and players, to reword or translate |
| `markers.yml`, `icons/` | [Your own markers](markers.md) |
| `style.css` | Optional: [your own styles](#stylecss) for the page |
| `page/` | Optional: [your own HTML, scripts and pictures](own-page.md) for the page |
| `modules/` | One file for each [module](modules.md) that has settings |

Changes take effect after `/prettymap reload`, also on open pages. `map-folder`, `aliases` and new module jars need a restart. If a file has a mistake, the reload says which one and keeps the old settings.

If `worlds.yml`, `page.yml`, `web.yml`, `server.yml`, `messages.yml` or `style.css` has changed since the last start or reload, `/prettymap` and `/prettymap status` tell admins.

A missing setting uses its default. The default files are in `generated/defaults/`, so you can look up new settings there after an update. Some settings are only in the tables below. Add them to the file if you need them.

`plugins/PrettyMap/generated/` has the map and everything the plugin downloads. You can delete it while the server is off. The map is then drawn again. `plugins/PrettyMap/modules/` has only the module jars.

## From version 0.1.4 and older

These versions had all settings in one `settings.yml` next to the map. The first start with a newer version moves everything to its new place. Nothing is drawn again. Your old files are kept unchanged in `settings/old/`.

## worlds.yml

The file has an example with most settings of a world. These control how a world looks. All are optional.

| Setting | What it does | Values |
|---|---|---|
| `start.x`, `start.z` | The centre of the view when someone opens the world | Blocks. Default: the middle of the world |
| `start.blocks` | How many blocks fit across the shorter side of the window | Default: the whole world |
| `start.view` | The camera angle | `flat` (default), `angled`, `3d`, or `free-flight` to start [flying](using.md#free-flight) from the 3D view |
| `start.turn` | The direction at the top, in degrees clockwise from north. Always north with `only-flat: true` | Default `0`; `90` for east |
| `sky` | The colour around the world and in the distance | `'#rrggbb'` |
| `brightness` | How bright the world is by day | 50 to 150 percent, default 100 |
| `haze` | How far away the haze begins | 25 to 170 percent, default 100 |
| `nearest` | The closest zoom, measured like `start.blocks` | Up to 1000 blocks |
| `farthest` | The farthest zoom, measured the same way. Ignored in a world with a `globe` | Blocks, at least `nearest` |

You can add, remove and change worlds while the server runs. If you remove a world, its map stays on the disk in case you add it again.

If a new area leaves out land that is already drawn, `/prettymap reload` says how much. Only a second reload within five minutes deletes it from the map. Changing `kind`, `roof` or `caves-deep` redraws the whole world.

## page.yml

The file has the common settings. You can add the others. Write colours in quotes, such as `'#0063c0'`. Invalid values are ignored, and numbers outside the limits are set to the nearest limit.

| Setting | What it does | Values |
|---|---|---|
| `title` | The name of the map | Text |
| `website` | A link to your website at the top right | An address |
| `logo` | A picture for that link instead of text | The name of a PNG file in `icons/`, up to 256 pixels wide |
| `theme` | The colours of the page. `device` follows the visitor's device | `device` (default), `light`, `dark` |
| `accent-colour` | The colour of buttons, links, ticks, the selected marker, the ruler, and the pin in link previews | Colour |
| `accent-colour-dark` | The same for the dark theme. The default is a lighter shade of `accent-colour` | Colour |
| `hide` | Hides parts of the page. `coordinates` also removes them from the right-click | `search`, `worlds`, `layers`, `coordinates`, `clock`, `ruler`, `globe`, `zoom`, `time-of-day`, `free-flight` |
| `layers` | Changes [layers](#layers) | |
| `only-flat` | Stops visitors from tilting or turning the map | `true` or `false`, default `false` |
| `steepest` | How far visitors can tilt the map | 30 to 86 degrees, default 86 |
| `wheel-speed` | The zoom speed of the mouse wheel. Does not affect touchpads | 50 to 200 percent, default 100 |
| `time-of-day` | The light when the map opens. `world` follows the time in the game | `day` (default), `night`, `world` |
| `night-brightness` | How bright the night is | 50 to 200 percent, default 100 |
| `lamp-colour` | The colour of lamps at night | Colour |
| `contour-step` | Blocks between two contour lines | 2 to 64, default 5 |
| `height-colours` | The colours for heights, from low to high | A list of exactly five colours |
| `height-range` | The height above the sea, in blocks, where the last colour is reached | 20 to 380, default 180 |
| `icon-names` | Shows icon names under the mouse only, or always | `hover` (default), `always` |
| `icon-names-side` | Where the names are | `above` (default), `below`, `left`, `right` |
| `icon-size`, `name-size` | The size of icons and names, including players | 75 to 150 percent, default 100 |
| `copy-coordinates-as` | What a right-click copies | Text with `{x}` and `{z}` |
| `copy-heights-as` | The same for things shown with their height, such as players | Text with `{x}`, `{y}` and `{z}` |
| `detail` | `low` draws less, which saves visitors data and power | `usual` (default), `low` |

### Layers

Use the id of a layer to change it. Anything you leave out stays the same:

```yaml
layers:
  prettymap:playerwarps.warps:
    name: Shops
    order: 1          # smaller numbers come first
    show: on-click    # at-first, on-click or never
```

`at-first` and `on-click` only set how the layer starts. A visitor's own choice overrides them. With `never` nobody gets the layer. Its markers never leave your server, not even through the [web API](api.md).

| Layers | Ids |
|---|---|
| Of the page | `:players`, `:colours`, `:lines`, `:sea`, `:maps`, `:globe`, `:texts` for text displays, and `:time` for the day and night buttons |
| Of `markers.yml` | A colon and the name in that file, such as `:places` |
| Of modules and plugins | `prettymap:griefprevention.claims`, `prettymap:realty.for-sale` and so on. `/prettymap layers` lists them all |

`:players: {show: never}` only removes players from the page. Their data still leaves the server. To stop that, remove the module.

### style.css

Put your own CSS in `plugins/PrettyMap/settings/style.css`, up to 1 MB. It loads after all other styles. `@import` is removed. An update of the plugin can rename parts of the page, so check the page after each one.

```css
:root { --box: #fffbe8; }
```

To add or change HTML and scripts, see [Changing the page yourself](own-page.md).

## web.yml

| Setting | What it does | Values |
|---|---|---|
| `address` | The address that the web server listens on. Use `127.0.0.1` behind a reverse proxy on the same machine | Default `0.0.0.0`, all addresses |
| `port` | The port of the map | Default `8110` |
| `link` | The address that visitors open. `/prettymap link` also sets it | Such as `https://map.example.com` |
| `link-previews` | Shows a [picture of the place](using.md#links-to-a-place) below links in chats | `true` or `false`, default `true` |
| `certificate`, `certificate-key` | The files for [https](https.md) without a reverse proxy | Files, relative to the server folder |
| `search-engines` | `false` asks search engines to leave the map out | `true` or `false`, default `true` |
| `embed-on` | Websites that can embed the map | A list such as `https://forum.example.com`. Empty: every website |
| `live-pages-per-world` | How many open pages per world get live updates. Others show the map as it was when they opened, until there is room | 1 to 100000, default 2000 |
| `web-api` | Lets websites and programs use the [web API](api.md#web-api) | `true` or `false`, default `false` |
| `api-questions` | How many web API requests a visitor can make in 10 seconds | 10 to 10000, default 100 |
| `api-hide` | What the web API leaves out. The page still shows it | A list of `players`, `markers`, `heights`, `worlds` |
| `trusted-proxies` | Reverse proxies with a public address that are trusted to report a visitor's address, such as [those of Cloudflare](https.md#who-visits). Add only proxies you trust, or visitors can fake their address | A list of addresses and ranges such as `203.0.113.0/24`, also IPv6 |

## server.yml

| Setting | What it does | Values |
|---|---|---|
| `accept-mojang-download` | Allows the server to download Minecraft's textures from Mojang. The map does not start without it. `/prettymap accept` does the same | `true` or `false`, default `false` |
| `core-percent` | The CPU limit for drawing, in percent of one core: 100 is one core, 1000 is ten | From 1, default 50 |
| `core-percent-while-busy` | The same while the server is busy | 1 to `core-percent`, default 5 |
| `pause-above-mspt` | The server counts as busy above this MSPT. New land and link previews then wait | 10 to 50, default 45 |
| `redraw-same-place-every` | The shortest time between two redraws of the same place | 0.4 to 3600 seconds, default 0.4 |
| `wait-while-nobody-looks` | How long changes are collected before they are drawn, while nobody has the map open | 0 to 3600 seconds, default 30 |
| `night` | `false` stops the search for lamps and removes the Night and World time buttons. Lamps already found stay on the disk | `true` or `false`, default `true` |
| [`player-heads`](#player-heads) | Shows the skins of placed player heads. With `false` they all look like Steve | `true` or `false`, default `true` |
| [`heads-from`](#heads-from-and-skins-from) | The website that looks up a player's skin | An address with `{player}` for the UUID or name, or `none`. Default: PlayerDB |
| [`skins-from`](#heads-from-and-skins-from) | The website that has the skin images | An address with `{skin}` for the id of the skin, or `none`. Default: Crafthead |
| [`banner-patterns`](#banner-patterns) | Shows patterns on banners. With `false` they have only their base colour | `true` or `false`, default `true` |
| [`sign-text`](#sign-text) | Shows the text on signs | `true` or `false`, default `true` |
| [`paintings`](#paintings-and-item-frames) | Shows paintings | `true` or `false`, default `true` |
| [`item-frames`](#paintings-and-item-frames) | Shows item frames and what is in them | `true` or `false`, default `true` |
| [`maps-in-frames`](#maps-in-frames) | Shows the pictures of maps in item frames, including ArtMap. With `false` they are blank. Needs `item-frames` | `true` or `false`, default `true` |
| [`displays`](#displays) | Shows item displays and block displays | `true` or `false`, default `true` |
| [`display-text`](#display-text) | Lets visitors read text displays | `true` or `false`, default `true` |
| [`hide-blocks`](#hide-blocks) | Blocks that are never drawn. A change redraws the map | A list of exact names such as `cobweb` or `minecraft:cobweb` |
| [`resource-packs`](#resource-packs) | Your own packs. The first one wins | Folders and zips, relative to the server folder |
| [`map-folder`](#map-folder) | Another folder for the map, for example on a larger disk. Needs a restart | A folder used for nothing else, relative to the server folder |
| `game-menu` | The name of the map in the game's pause menu | Text, or `''` for none. Default: the `title` of the page |
| `aliases` | Other names for `/prettymap`. Needs a restart | A list, default `map` |

### Heads, signs, frames and displays

The settings from `player-heads` to `display-text` have this in common:

- You can change them without redrawing the map. What is already in the world is found while there is nothing else to draw.
- What players place or change shows at once. Changes by commands and plugins show about a minute after the server has saved the chunk. Exceptions are below.
- Signs, paintings, item frames, maps and text displays that nobody can see from outside, such as in closed rooms, never leave the server.
- If you set signs, paintings, item frames, maps or displays to `false` and reload, they disappear from open pages and their data is deleted from the map's files.

### player-heads

A head looks like Steve when:

- its skin could not be downloaded. The server tries again after half an hour or a restart
- the server has more than 20,000 different skins
- there are more than 1,024 different skins around the visitor's view. Some of them then show

A rarely used skin takes about a second to download. 7,000 different skins take about an hour and a half.

### heads-from and skins-from

Most heads contain the id of their skin, for example heads dropped by players or from a head website. For these, the server only downloads the image from `skins-from`, once per skin.

For a head that only names a player, the server first asks `heads-from`, with the player's UUID or name. The answer must contain the player's profile as Mojang sends it, or the address of the skin. The head then keeps that skin, even if the player changes theirs.

The defaults are `https://playerdb.co/api/player/minecraft/{player}` and `https://crafthead.net/skin/{skin}`. With these, the server does not contact Mojang. To get the images from Mojang, use `https://textures.minecraft.net/texture/{skin}`.

With `heads-from: none`, heads that only name a player look like Steve. With `skins-from: none`, so do all heads whose skin is not downloaded yet.

### banner-patterns

Banners show their patterns, including those from your resource packs. Nothing is downloaded for this.

Up to 576 different banners show their patterns around the visitor's view. Any others there are plain. From far away all banners are plain. 12,900 banners with patterns take about 0.3 MB on the disk.

### sign-text

Visitors can read signs within 48 blocks: standing, wall and hanging signs, front and back, with dyes, glow and styles.

**Everyone who can open the map can read them**, including signs behind fences, on private land and in rooms with a window. Check for coordinates and door passwords. Set this to `false` if that is a problem.

- Text reaches browsers as pictures, so a sign cannot add links or scripts to the page.
- Characters without a picture in the game or your resource packs are left out, such as Chinese and most emoji. So are scrambled text and text that depends on the player's language.
- Up to 256 signs show their text at once, closest first.
- Dye and glow ink show about a minute after the server has saved the chunk.
- 82,000 written signs take about 0.5 MB on the disk.

The map's files contain the positions of signs but not their text. The server reads the text from the world when a visitor comes close.

### paintings and item-frames

Both look as in the game, including paintings and items from your resource packs and data packs. What a plugin shows only to some players never leaves the server.

- An invisible frame shows only its item. Items keep their rotation.
- Shields, banners and heads with a player's skin are left out of frames.
- 10,000 frames with items and 5,000 paintings take about 0.5 MB on the disk.

### maps-in-frames

Maps in item frames show their picture, including walls of several maps and invisible frames. Pictures from ArtMap work, and so do those of other plugins that write their colours into the map itself.

**Everyone who can open the map can see them.** They can show land that is not on your web map, hidden bases or secret places. Set this to `false` if that is a problem. Maps that are not in a frame, or in a frame that a plugin shows only to some players, never leave the server.

- A map shows at once when a player hangs it up. Later changes to it show up to a minute after the server has saved it, which it usually does every five minutes.
- On Minecraft 26.2 the server does not save what a plugin paints on a map that was saved before. Such a change shows once someone hangs up, takes down or turns a frame nearby.
- Maps that a plugin paints separately for each player, such as videos and cameras, stay blank.
- Players, banners and other icons on a map are left out.
- Up to 1,024 different pictures show around the visitor's view. The map stores up to 10,000.
- Each different picture is stored once and takes about 5 kB on the disk, at most 17. A wall of 6 x 4 maps takes about 90 kB, and 300 different pictures 1.4 MB.

### displays

Item displays and block displays look as in the game: turned, stretched, mirrored and slanted, with your resource packs. A new one shows after about ten seconds. 1,000 displays take about 0.08 MB on the disk.

Displays that always face the player keep the direction they were placed in. The map leaves out:

- displays that exist for less than ten seconds, such as damage numbers, and displays that look different at each save
- displays that a plugin shows only to some players, or that are not saved with the world
- displays that ride a mob, a boat or a player
- furniture from Nexo, which the module `nexo` shows
- heads with a player's skin, shields and tridents
- the glow and custom brightness of a display

### display-text

Visitors can read text displays from close by, and large ones from farther away. They keep their colours, background, shadow and width, and face the visitor where they do in the game.

They are off at first. Near a place that has some, "Text displays" appears in the list of layers. To switch them on for everyone, add this to `page.yml`:

```yaml
layers:
  ":texts": {show: at-first}
```

**A layer that is off is not private:** everyone who can open the map can switch it on. With `display-text: false` the texts never leave the server.

The limits of [`displays`](#displays) also apply to texts, and:

- Text reaches browsers as pictures. Characters without a picture in the game or your resource packs are left out, and so is scrambled text.
- Up to 128 texts show at once, those that look largest first.
- Text that is different at each save, such as a clock, is left out.
- Many hologram plugins send their texts only to players and keep them out of the world. The map cannot show those.

The map's files never contain the text.

### hide-blocks

Hiding common solid blocks such as stone opens caves to daylight. The map then takes longer to draw and more disk space. Water cannot be hidden. If a hidden block has water in it, the water still shows.

### resource-packs

`/prettymap reload` reads the packs again if the list or a file has changed. If a pack cannot be read, the old ones stay and the reload says so.

You can replace a zip at any time, because the plugin uses copies in `generated/packs/`. Folders are read directly.

### map-folder

The plugin never moves or deletes a map when you change this. To keep your map, stop the server and move the contents of `generated/map/` to the new folder. Otherwise the whole map is drawn again. `preview.png` stays in `settings/`.

## messages.yml

All texts that visitors read on the page and players read in the game. You can reword or translate them. Texts you leave out stay English. Answers that only admins get are always English.

| Setting | What it does | Values |
|---|---|---|
| `language` | How numbers and prices are written: 1,250 or 1.250 | `en`, `de`, `fr`, `pt-BR` and so on |
| `clock` | The clock of the world | `24` or `12` |
| `page` | Texts on the page | Plain text, no HTML |
| `chats` | The text below a link to the whole map in chats | Text |
| `game` | Texts in the game | Text with colours such as `<red>` and `<bold>`. `<link>` and `<why>` are filled in by the plugin |
| `cards` | Words used in the texts of modules | Text with placeholders such as `{count}` |

Titles and details of markers are in the files of the [modules](#modules). To rename a layer, use [`layers`](#layers) in `page.yml`. After a change to this file, open pages reload themselves within ten seconds.

## Modules

[docs/modules.md](modules.md) says what each module does. Its settings are in `plugins/PrettyMap/settings/modules/<name>.yml`. If a file has a mistake, a reload keeps the old settings of that module and updates the others. If the mistake is there when the server starts, the module stays off until the next restart.

These settings work the same in every module that has them:

| Setting | What it does | Values |
|---|---|---|
| `only` | Shows only what is in this list | A list. Empty shows all |
| `hide` | Hides what is in this list, even if it is also in `only` | A list |
| `width` | The width of outlines | 0 to 20 pixels |
| `opacity` | The opacity of areas | 0 to 1 |
| `size` | The size of icons | 0.5 to 3 |
| `farthest` | Things farther away than this are hidden | Blocks |
| `texts` | The text on the map (`title`) and in the panel (`details`) | Text with placeholders |
| `currency` | The price format | Text with `{amount}`, such as `"${amount}"` |
| `read-again-after` | How often everything is read again, to catch changes that the other plugin did not report | Seconds |

- **Lists** accept `world:world_nether` in every module. Modules with owners also accept a player by name or UUID, and a player in one world: `world_nether/Steve`. Upper and lower case are the same. What is filtered out never leaves the server.
- **Icons** are a picture of the module, the name of a picture in `settings/icons`, `dot`, `none`, or a colour such as `"#d9730d"` for a coloured dot.
- **Texts** can contain `**bold**` and `[links](https://example.com)`. A line is left out if one of its placeholders is empty or hidden by your settings.

In the tables below, `true`, `false`, numbers and other single values are the defaults.

### griefprevention

| Setting | What it does | Values |
|---|---|---|
| `name`, `shown-at-first` | The name of the layer, and whether it is on when the map opens | `Claims`, `false` |
| `owners` | Shows everyone who owns each claim | `false` |
| `trusted` | Shows everyone who is trusted in a claim, and for what | `false` |
| `admin-claims`, `subdivisions` | Shows administrative claims and subdivisions | `true`, `false` |
| `walls` | Draws walls up to the sky instead of areas on the ground | `false` |
| `only`, `hide` | Also accept `administrator` for administrative claims | Lists |
| `colours` | `claims`, `admin-claims` and `subdivisions`. `one-for-each-owner` needs `owners`. `of-owners` and `of-claims` set colours by player and by claim number | Colours |
| `width`, `opacity` | See above | `2`, `0.25` |
| `hide-from-afar` | Hides claims that are farther away than `farthest` | `false` |
| `farthest` | See above. Only used with `hide-from-afar` | `2500` |
| `texts` | `claim`, `admin-claim` and `subdivision` are titles, `details` the lines below | Texts |
| `read-again-after` | See above | `30` |

Placeholders: `{owner}` `{size}` `{area}` `{subdivisions}` `{managers}` `{builders}` `{containers}` `{accessors}` `{id}` `{world}` `{nobody}`. `{nobody}` says that nobody is trusted in the claim, and is empty otherwise.

### towny

| Setting | What it does | Values |
|---|---|---|
| `layers` | The name of each layer, and whether it is on when the map opens: `towns`, `nations`, `for-sale` and `plots` | Only `towns` is on |
| `leaders` | Shows who leads and who founded each town and nation | `true` |
| `residents` | Shows who lives where, their ranks, and who owns which plot | `false` |
| `money` | Shows bank balances, taxes and upkeep | `false` |
| `plots` | The kinds of plots to show: `for-sale`, `shop`, `embassy`, `arena`, `inn`, `farm`, `bank`, `jail`, `wilds`, `default` for plots without a kind, and `others` for kinds added by another plugin. You can also list those by name | `true`, `false` |
| `only`, `hide` | Also accept `town:Oakford` and `nation:Northern_Isles`, by name or UUID | Lists |
| `colours` | `of-towny` uses the colours set in Towny, which are random until someone sets them. With `false` each town and nation gets a fixed colour. `without-nation` is for towns without a nation in the nations layer. Kinds of plots have their colours by name | `true`, colours |
| `icons` | `town`, `capital`, `ruined`, `outpost` | Icons. The module has these four |
| `icon-names` | Shows names next to icons `always` (where there is room) or on `hover`. Overrides `page.yml` | `always` |
| `width`, `opacity`, `size` | See above | `2`, `0.25`, `1` |
| `farthest` | See above, for `towns`, `outposts` and `plots`. The land of towns always shows | `5000`, `2500`, `600` |
| `nearest-nations` | Names of nations show from this distance on, in blocks | `3000` |
| `texts` | `town`, `nation`, `outpost`, `plot` and `for-sale` are titles. `town-details`, `nation-details` and `plot-details` are the lines below. `kinds` renames kinds of plots, such as `shop: Market` | Texts |
| `currency` | See above | `"${amount}"` |
| `read-again-after` | See above | `10` |

With `only: ["town:Oakford"]` the nation of the town is not shown. Add `nation:Northern_Isles` to show it. This also shows all its other towns.

Placeholders for towns: `{town}` `{nation}` `{capital}` `{mayor}` `{founder}` `{residents}` `{size}` `{area}` `{outposts}` `{founded}` `{open}` `{public}` `{peaceful}` `{spawn}` `{board}` `{allies}` `{enemies}` `{ruined}` `{price}` `{pvp}` `{fire}` `{mobs}` `{explosions}` `{world}`. With `residents` also `{names}` and `{ranks}`, and with `money` also `{bank}` `{tax}` `{upkeep}`.

- `{capital}` is the nation that the town is the capital of. `{price}` is the price of the whole town while it is for sale.
- `{ranks}` lists who has which rank, such as assistants.
- `{board}` is the board of the town or nation.
- `{pvp}`, `{fire}`, `{mobs}` and `{explosions}` are `on` or `off`. `{open}`, `{public}` and `{peaceful}` are `yes` or `no`. You can change these words in `messages.yml`.
- `{spawn}` is the name for `/t spawn`. It is empty unless the town is public and the server lets players go there.

Placeholders for nations: `{nation}` `{leader}` `{capital}` `{towns}` `{residents}` `{size}` `{area}` `{founded}` `{open}` `{public}` `{peaceful}` `{spawn}` `{board}` `{allies}` `{enemies}` `{world}`, and as above `{names}` `{ranks}` `{bank}` `{tax}` `{upkeep}`.

Placeholders for plots: `{kind}` `{plot}` `{price}` `{town}` `{size}` `{area}` `{world}`, and `{owner}` with `residents`. `{plot}` is the name of the plot.

For example, to show more about a town in the panel:

```yaml
residents: true
texts:
  town-details:
    - "{board}"
    - "**Mayor:** {mayor}"
    - "**Ranks:** {ranks}"
    - "**PvP:** {pvp}, **fire:** {fire}, **mobs:** {mobs}, **explosions:** {explosions}"
    - "**Peaceful:** {peaceful}"
```

### lands

| Setting | What it does | Values |
|---|---|---|
| `layers` | The name of each layer, and whether it is on when the map opens: `lands` and `nations` | Only `lands` is on |
| `owners` | Shows who owns each land and nation | `true` |
| `members` | Shows who is in each land and nation | `false` |
| `money` | Shows bank balances and upkeep | `false` |
| `camps` | Shows camps | `false` |
| `admin-lands` | `all`, `none`, or `listed` for only those with the flag `listed` switched on in Lands. That flag is off by default, so no admin land shows until you switch it on there or use `all`. A nation shows if its capital does | `listed` |
| `only`, `hide` | Also accept `land:Oakford` and `nation:Northern_Isles`, by name or by the id from `%lands_land_ulid%` | Lists |
| `colours` | `of-lands` uses the colour of the name in Lands, such as blue for `<blue>Oakford`, or else the web map colour from `web.yml` of Lands. Lands with neither get a fixed colour each. With `false`, all do. `admin-lands` is for admin lands without a colour, `without-nation` for lands without a nation in the nations layer | `true`, colours |
| `icons` | For `land`, `capital`, `admin-land` and `camp`. `from-lands` shows the item set as the icon in Lands on a pin: green for lands, gold with a crown for capitals of nations, purple for admin lands, brown for camps | `from-lands`, and `camp` for camps. Icons. The module has these four |
| `heads-from` | The website that looks up a player's skin. See below | An address with `{player}` for the UUID or name, or `none`. Default: PlayerDB |
| `skins-from` | The website that has the skin images. See below | An address with `{skin}` for the id of the skin, or `none`. Default: Crafthead |
| `icon-names` | Shows names next to icons `always` (where there is room) or on `hover`. Overrides `page.yml` | `always` |
| `width`, `opacity`, `size` | See above | `2`, `0.25`, `1` |
| `farthest` | See above, for icons. The land itself always shows | `5000` |
| `nearest-nations` | Names of nations show from this distance on, in blocks | `3000` |
| `texts` | `land` and `nation` are titles, `land-details` and `nation-details` the lines below | Texts |
| `currency` | See above | `"${amount}"` |
| `show-changes-every` | Holds all changes back and shows them together at fixed times: `600` shows them at :00, :10, :20 and so on. Use it if new claims should not give away where a player is right now. `0` shows each change at once | `0`, seconds |
| `read-again-after` | See above | `10` |

With `show-changes-every`, the map, the cards, the search and [the web API](api.md) all show the state of the last update. Land that was given up also stays until the next one. Only two things disappear at once: a spawn that visitors can no longer use, and an admin land that is no longer listed.

A restart shows everything as it is then. `/prettymap reload` does so only if you changed the settings of this module.

With `only: ["land:Oakford"]` the nation of the land is not shown. Add `nation:Northern_Isles` to show it. This also shows all its other lands.

**Icons:** items look as in an inventory, with [your resource packs](#resource-packs). The module's own icon shows instead for:

- items that the map cannot draw, such as banners and shields
- heads whose skin is not downloaded yet
- all lands on Lands before 9.8, which does not report the icon
- with `owners: false`, heads of the land's owner and heads that only have a name

**Skins:** most heads contain their skin. For these, the server only asks `skins-from`, which learns the id of the skin. For a head that only names a player, the server asks `heads-from`, which learns the player's UUID or name. Both learn the address of your server. Visitors' browsers contact neither.

Mojang is only contacted if you enter its addresses: `https://sessionserver.mojang.com/session/minecraft/profile/{player}`, which only works with UUIDs, and `https://textures.minecraft.net/texture/{skin}`. Another website for `heads-from` must answer with JSON that contains the skin as Mojang writes it, or an address on `textures.minecraft.net` in a field with `skin` in its name. Each player is looked up once until the server restarts. Skins are kept in `generated/lands/heads` for 60 days.

Placeholders for lands: `{land}` `{title}` `{tag}` `{nation}` `{capital}` `{owner}` `{members}` `{size}` `{area}` `{level}` `{category}` `{founded}` `{public}` `{spawn}` `{allies}` `{enemies}` `{world}`. With `members` also `{names}`, and with `money` also `{bank}` `{upkeep}`.

- `{title}` is the message shown to players who enter the land, without colours. Lands without their own title have the default from Lands. Remove the line if that is not useful. It is empty if it is only the name of the land.
- `{tag}` is the short name of a land or nation.
- `{capital}` is the nation that the land is the capital of.
- `{public}` is `yes` if visitors can use the land's spawn. For that, the land's level must allow it, and the visitor roles need the flags `spawn_teleport` and `land_enter`. Otherwise the map never shows where the spawn is.
- `{spawn}` is the name for `/lands spawn`. It is empty unless the land is public.

Placeholders for nations: `{nation}` `{tag}` `{owner}` `{capital}` `{lands}` `{members}` `{size}` `{area}` `{level}` `{founded}` `{allies}` `{enemies}` `{world}`, and as above `{names}` `{bank}`. `{members}` and `{names}` are empty if some lands of the nation are hidden.

Lands before 9.5 does not report which admin lands are listed, so `listed` shows none. Lands before 9.0 does not report whether a level allows visitors, so no land is public.

### plotsquared

| Setting | What it does | Values |
|---|---|---|
| `layers` | The name of each layer, and whether it is on when the map opens: `plots`, `for-sale` and `free-plots` | Only `plots` is on |
| `most-free-plots` | The most free plots shown in each plot world, from the middle outwards. Only plots on drawn land count. `0` shows none | `1000` |
| `owners` | Shows who owns each plot | `true` |
| `trusted` | Shows who is trusted and who is added in a plot | `false` |
| `denied` | Shows who is denied from a plot | `false` |
| `only`, `hide` | Also accept `server` for server plots, and `plot:3;4` or `plot:plots;3;4`, by id or alias | Lists |
| `colours` | `plots`, `for-sale` for that layer, `free-plots`, `server-plots` and `done`. The last two can be `none`. `one-for-each-owner` gives each owner a fixed colour. `of-owners`, `of-plots` and `of-worlds` set colours by player, plot id and world. `one-for-each-owner` and `of-owners` need `owners` | Colours |
| `width`, `opacity` | See above | `2`, `0.25` |
| `hide-from-afar` | Hides plots that are farther away than `farthest` | `false` |
| `farthest` | See above. Only used with `hide-from-afar` | `2500` |
| `farthest-names` | Plot names farther away than this are hidden, in blocks. With `0` no names show, and the search cannot find plots by owner | `600` |
| `texts` | `plot`, `plot-with-alias` and `free-plot` are titles, `details` and `free-details` the lines below | Texts |
| `currency` | See above | `"${amount}"` |
| `read-again-after` | See above. Free plots on newly drawn land also show then | `10` |

If several colours apply, the first in this order is used: `of-plots`, `of-owners`, `done`, `server-plots`, `of-worlds`, `one-for-each-owner`, `plots`.

Placeholders for plots: `{id}` `{alias}` `{owner}` `{plots}` `{size}` `{area}` `{width}` `{height}` `{price}` `{rating}` `{done}` `{claimed}` `{description}` `{cluster}` `{visit}` `{world}` `{part}`. With `trusted` also `{trusted}` and `{members}`, and with `denied` also `{denied}`.

- `{plots}` is the number of merged plots. It is empty for a single plot.
- `{price}` is empty unless the plot is for sale and PlotSquared has an economy.
- `{done}` and `{claimed}` are the dates when the plot was finished and claimed. `{description}` is the flag of that name.
- `{members}` are the added players, who can build only while the owner is online.
- `{visit}` is the name for `/plot visit`. It is empty if the flag `untrusted-visit` keeps visitors out.
- `{part}` is the name of the plot area, in worlds with more than one.

A plot with the flag `hide-info` only has `{id}` `{size}` `{area}` `{width}` `{height}` `{world}` `{part}`. Its colour does not give away the owner, and the search does not find it by owner.

Placeholders for free plots: `{id}` `{price}` `{size}` `{area}` `{width}` `{height}` `{world}` `{part}`. Here `{price}` is the cost of claiming the plot.

### playerwarps

| Setting | What it does | Values |
|---|---|---|
| `name`, `shown-at-first` | The name of the layer, and whether it is on when the map opens | `Warps`, `true` |
| `owners` | Shows who owns each warp | `true` |
| `server-warps`, `unsafe` | Shows server warps and unsafe warps | `true` |
| `restricted` | Shows warps that need a password or invitation | `false` |
| `only`, `hide` | Also accept `server`, `warp:shop` and `category:food` | Lists |
| `icons` | `warps`, `server-warps` and `sponsored`. `of-categories` and `of-warps` set icons by name | Icons. The module has `warp`, `server-warp` and `sponsored-warp` |
| `size`, `farthest` | See above | `1`, `10000` |
| `texts` | `title` and `details` | Texts |
| `currency` | See above | `"{amount}"` |
| `read-again-after` | See above | `30` |

Placeholders: `{name}` `{warp}` `{owner}` `{description}` `{category}` `{rating}` `{stars}` `{ratings}` `{visits}` `{favourites}` `{price}` `{created}` `{sponsored}` `{needs}` `{id}` `{world}`. `{warp}` is the name to use in the command.

### chestshop

| Setting | What it does | Values |
|---|---|---|
| `owners` | Shows who owns each shop. Admin shops always say that they belong to the server | `true` |
| `admin-shops` | Shows admin shops | `true` |
| `sold-out` | Shows shops that have nothing left to sell and no room to buy | `true` |
| `only`, `hide` | Also accept `server` and `item:diamond` | Lists |
| `icons` | `shops` and `sold-out` | Icons |
| `size`, `farthest` | See above. Zoomed out, thousands of shops would cover the map | `1`, `250` |
| `texts` | `title` and `details`. The title must start with `{item}`. Put `{price}` right after it so that the search lists the cheapest shops first | Texts |
| `read-again-after` | See above. Shops are only updated this way | `60`, at least 30 |

Placeholders: `{item}` `{price}` `{buy}` `{sell}` `{owner}` `{amount}` `{buyprice}` `{sellprice}` `{each}` `{stock}` `{world}`.

- `{price}` and `{each}` are for one item. `{price}` also says when a shop is sold out or full.
- `{buyprice}` and `{sellprice}` are for one trade of `{amount}` items.

Treasury sets the price format.

### quickshop

| Setting | What it does | Values |
|---|---|---|
| `owners` | Shows who owns each shop. Unlimited shops say that they belong to the server | `true` |
| `admin-shops` | Shows unlimited shops | `true` |
| `sold-out` | Shows shops that are sold out, full or frozen | `true` |
| `only`, `hide` | Also accept `server` for unlimited shops, and `item:diamond` | Lists |
| `icons` | `shops` and `sold-out`. `item` shows the item that the shop trades | `item`, or as above |
| `colours` | `sells`, `buys` and `sold-out`, for the ring around the item or for the dot | Colours |
| `size`, `farthest` | See above. Zoomed out, thousands of shops would cover the map | `1`, `250` |
| `texts` | `title` and `details`. The title must start with `{item}`. Put `{price}` right after it so that the search lists the cheapest shops first | Texts |
| `currency` | See above. Shops with their own currency show its name after the amount | `"${amount}"` |

Placeholders: `{item}` `{price}` `{buy}` `{sell}` `{stack}` `{stock}` `{room}` `{about}` `{name}` `{owner}` `{frozen}` `{amount}` `{buyprice}` `{sellprice}` `{each}` `{world}`.

- `{price}` and `{each}` are for one item. `{price}` also says when a shop is sold out or full.
- `{buyprice}` and `{sellprice}` are for one trade of `{amount}` items, `{stack}` is for a full stack.
- `{room}` is how many items the shop can still buy. `{room}` and `{stock}` are empty for unlimited shops, and until QuickShop has counted the chest.
- `{about}` is the text under the item's name, such as enchantments. `{name}` is the name of the shop.
- `{frozen}` is a sentence that only shows while nobody can trade.

There is no `read-again-after`, because QuickShop reports every change.

Shops only show if the group `everyone` in QuickShop's `group.yml` has `quickshop-hikari.search` and `quickshop-hikari.show_information`. After changing that file, run `/qs reload`. The map then updates by itself.

Player heads get their skins from `heads-from` and `skins-from` in `server.yml`. They are a dot until the skin is downloaded.

### directions

| Setting | What it does | Values |
|---|---|---|
| `icons` | An icon for each kind of transport in Directions, such as `ferry`. `other` is for all kinds not listed | Icons. The module has `train` and `bus` |
| `size`, `farthest` | See above. Set them for each kind, or use one number for all | `1`; `8000` for trains, `2000` for others |
| `read-again-after` | See above. Stops are only updated this way | `60`, at least 10 |

### realty

| Setting | What it does | Values |
|---|---|---|
| `for-sale`, `for-rent` | Shows plots for sale, including auctions, and plots for rent | `true` |
| `other-plots` | Shows plots that are not on offer, so that the search finds every plot | `false` |
| `only`, `hide` | `plot:c-104` or worlds. Owners do not work here, because the map does not know them | Lists |
| `colours` | `for-sale`, `for-rent`, `other-plots` | Colours |
| `width`, `opacity`, `farthest` | See above | `2`, `0.25`, `600` |
| `walls` | Plots up to this many blocks high get walls. Higher ones are flat on the ground | `100`, or `false` for all flat |
| `listing` | The link to a plot on your website, such as `"https://plots.example.com/{world}/{plot}"` | An address, or empty |
| `texts` | `title`, one line for each kind (`for-sale`, `auction`, `for-rent`, `other-plots`), and `details` for all | Texts |
| `currency` | See above | `"${amount}"` |
| `read-again-after` | See above | `3600`, at least 60 |

Placeholders: `{plot}` `{world}` `{price}` `{time}` `{listing}`.

### chunkyborder

| Setting | What it does | Values |
|---|---|---|
| `show-beyond` | `true` shows land beyond the border, up to the `radius` in `worlds.yml`. `false` cuts the map off at the border: nothing outside is drawn or uses disk space | `true`, `false`, or a list of worlds that show land beyond the border. Default `true` |

The name, colour and width of the border, and whether it is on when the map opens, are under `map-options` in ChunkyBorder's `config.yml`. After a change there, run `/chunky reload` and then `/prettymap reload`.

### nexo

| Setting | What it does | Values |
|---|---|---|
| `furniture` | Shows furniture. Blocks use Nexo's pack either way | `true` |
| `hide` | Hides furniture by its Nexo name, or by world | A list |

### players

| Setting | What it does | Values |
|---|---|---|
| `faces` | Shows skins and faces. Your server downloads them for the page | `true` |
| `skins-from` | The website that has the skin images. It does not learn whose skin it is. For Mojang, use `https://textures.minecraft.net/texture/{skin}` | An address with `{skin}` for the id of the skin, or `none`. Default: Crafthead |
| `at-first` | How players show who have not chosen themselves | `full` (default), `pin` or `hidden` |
| `at-most` | The most the map shows of anyone, whatever they chose. A pin does not show height, direction, or whether the player is flying, riding, sneaking or sleeping | `full` (default) or `pin`. To show nobody, remove the module |
| `hide` | Hides players in these worlds or states | `world:world_nether`, `sneaking`, `creative`, `adventure`, `survival`, `underground` |
| `invisible` | Also shows players who are invisible in the game, for example from a potion | `false` |
| `people` | Shows players as little people up close. With `false` all are pins | `true` |
| `mounts` | Shows what players ride. It is hidden while anyone on it is hidden or only a pin | `true` |
| `names` | Shows the names of pins under the mouse only, or always. In a crowd, names take room from other pins | `hover` (default) or `always` |
| `every` | How often positions are updated. Hiding always works within a second | `1` (default) to `10` seconds |

- `underground` means that no skylight reaches the player and there is stone, earth or sand above. Caves and cellars count, rooms without windows do not.
- Spectators and vanished players never show. The vanish plugin must mark its players as `vanished`, as most do. If yours only makes them invisible, `invisible: true` can show them on the map.
- Players with the permission `prettymap.shown` set to `false` never show. Everyone has it by default. To remove it: `/lp user Steve permission set prettymap.shown false`.
- Players who used `/prettymap show` before the version that added `at-first` count as not having chosen.
