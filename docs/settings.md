# Settings

All settings are in `plugins/PrettyMap/settings/`. The plugin writes each file once and never changes it again.

| File | What is in it |
|---|---|
| `worlds.yml` | The worlds on the map, and the piece of each that is shown |
| `page.yml` | How the page looks and what it does |
| `web.yml` | Address, link, certificate, and what other websites may ask |
| `server.yml` | Drawing, resource packs, and the names of the command |
| `messages.yml` | What visitors and players read, for your own words or another language |
| `markers.yml`, `icons/` | [Your own markers](markers.md) |
| `style.css` | Optional: [your own styles](#stylecss) for the page |
| `page/` | Optional: [your own HTML, scripts and pictures](own-page.md) for the page |
| `modules/` | A file for each [module](modules.md) that has settings |

`/prettymap reload` reads them again, and pages that are open follow at once. When a file has a mistake it says which, and all stays as it was. `map-folder`, `aliases` and new jars of modules need a restart.

A change counts only after a reload or a restart. When `worlds.yml`, `page.yml`, `web.yml`, `server.yml`, `messages.yml` or `style.css` has changed since the last start or reload, `/prettymap` and `/prettymap status` tell admins so.

A setting that is missing works as in the file that came with the plugin, or as the tables below say. Those files are in `generated/defaults/`, so after an update you can look up there what is new. Some settings are only in the tables: write them into the file yourself if you need them.

`plugins/PrettyMap/generated/` is what the plugin makes itself: the map, and what it downloads. You can delete it while the server is off, and the map is drawn again. `plugins/PrettyMap/modules/` has only the jars of modules.

## From version 0.1.4 and older

Those had everything in one `settings.yml` beside the map. The first start with a newer version moves it all to its new place, and nothing is drawn again. Your files from before are in `settings/old/`, also with whatever you had written beside the settings.

## worlds.yml

The file has an example of a world with most of what it can have. These are about how a world looks, and all of them can be left out:

| Setting | What it does | Values |
|---|---|---|
| `start.x`, `start.z` | The place in the middle when somebody opens the world | Blocks. Without them the middle of the world |
| `start.blocks` | How many blocks fit across the shorter side of the window | Without it the whole world |
| `start.view` | How the camera leans | `flat`, `angled`, `3d`, or `free-flight` to [fly](using.md#free-flight) from where the camera would be in 3D |
| `start.turn` | Which way is up, to the right from north. With `only-flat: true` it is always north | Degrees: `90` for east |
| `sky` | The colour around the world and far away | `'#rrggbb'` |
| `brightness` | How light the world is by day | 50 to 150 percent |
| `haze` | How far away the haze begins | 25 to 170 percent |
| `nearest` | How close anybody can go, counted like `start.blocks` | Up to 1000 blocks |
| `farthest` | How far away anybody can go, counted the same. A world with a `globe` ignores it | Blocks, no less than `nearest` |

You can add, remove and change worlds while the server runs. What was drawn of a world that you take out stays on the disk for when it comes back. When a new area leaves out land that is drawn, `/prettymap reload` says how much that is, and only a second reload within five minutes deletes it. Another `kind`, `roof` or `caves-deep` draws that world anew.

## page.yml

The file has the settings that most people want. The others can be added to it. Colours are written like `'#0063c0'`, with the quotes. What makes no sense counts as not set, and numbers that are too small or large become the nearest possible one.

| Setting | What it does | Values |
|---|---|---|
| `title` | The name of the map | Text |
| `website` | A small link at the top right | An address |
| `logo` | A picture for that link instead of text | The name of a PNG file in `icons/`, up to 256 pixels wide |
| `theme` | The colours of the page | `device`, `light`, `dark` |
| `accent-colour` | Buttons, links, ticks, the chosen marker, the ruler, and the pin in pictures of links | Colour |
| `accent-colour-dark` | The same on the dark page. Without it a lighter one is worked out | Colour |
| `hide` | Leaves out parts of the page. Without `coordinates` a right-click offers none either | `search`, `worlds`, `layers`, `coordinates`, `clock`, `ruler`, `globe`, `zoom`, `time-of-day`, `free-flight` |
| `layers` | Changes [layers](#layers) | |
| `only-flat` | Nobody can tilt or turn the map | `true`, `false` |
| `steepest` | How far the map can be tilted | 30 to 86 degrees |
| `wheel-speed` | How fast the wheel of a mouse zooms. Touchpads stay as they are | 50 to 200 percent |
| `time-of-day` | How light the map is at first | `day`, `night`, `world` |
| `night-brightness` | How light the night is | 50 to 200 percent |
| `lamp-colour` | The light of lamps at night | Colour |
| `contour-step` | Blocks between two contour lines | 2 to 64, usually 5 |
| `height-colours` | The height colours, from low to high | A list of exactly five colours |
| `height-range` | How many blocks above the sea the last of them is reached | 20 to 380, usually 180 |
| `icon-names` | When names of icons show | `hover`, `always` |
| `icon-names-side` | Where they stand | `above`, `below`, `left`, `right` |
| `icon-size`, `name-size` | The size of icons and names, also of players | 75 to 150 percent |
| `copy-coordinates-as` | What a right-click copies | Text with `{x}` and `{z}` |
| `copy-heights-as` | The same for whatever is shown with its height, such as a player | Text with `{x}`, `{y}` and `{z}` |
| `detail` | `low` draws less, which saves data and power | `usual`, `low` |

### Layers

Each layer has an id. Whatever you leave out stays as it is:

```yaml
layers:
  prettymap:playerwarps.warps:
    name: Shops
    order: 1          # smaller numbers come first
    show: on-click    # at-first, on-click or never
```

What visitors have switched on or off themselves counts more than `at-first` and `on-click`. With `never` nobody gets the layer: the markers in it do not leave your server, also not through the [web API](api.md).

| Layers | Ids |
|---|---|
| Of the page | `:players`, `:colours`, `:lines`, `:sea`, `:maps`, `:globe`, `:texts` for text displays, and `:time` for the buttons for day and night |
| Of `markers.yml` | A colon and the name there, such as `:places` |
| Of modules and plugins | `prettymap:griefprevention.claims`, `prettymap:realty.for-sale` and so on. `/prettymap layers` lists all of them |

`:players: {show: never}` only takes players off the page. To keep them on your server, remove the module.

### style.css

For everything else there is `plugins/PrettyMap/settings/style.css`, with up to 1 MB of CSS. It comes after all other styles. `@import` is left out. An update of the plugin can change what the parts of the page are called, so look at the page after each one.

```css
:root { --box: #fffbe8; }
```

To add HTML and scripts, or to change those of the page, see [Changing the page yourself](own-page.md).

## web.yml

| Setting | What it does | Values |
|---|---|---|
| `address` | Where the map can be opened. With a web server in front on the same computer, `127.0.0.1` | An address of this computer; usual `0.0.0.0`, which is all |
| `port` | The port of the map | Usual `8110` |
| `link` | The address that visitors use. `/prettymap link` sets it as well | Such as `https://map.example.com` |
| `link-previews` | Chats show a [picture of the place](using.md#links-to-a-place) below a link | `true` or `false`; usual `true` |
| `certificate`, `certificate-key` | The files for [https](https.md) without a web server in front | Files, from the server's folder |
| `search-engines` | With `false` search engines are asked to leave the map out | `true` or `false`; usual `true` |
| `embed-on` | Websites that may show the map inside their pages | A list such as `https://forum.example.com`; empty for every website |
| `live-pages-per-world` | So many open pages of a world hear of changes at once. Any more show the map as it is when they open, until there is room for them | From 1; usual 2000 |
| `web-api` | Lets websites and programs use the [web API](api.md#web-api) | `true` or `false`; usual `false` |
| `api-questions` | So often one visitor may ask the web API in 10 seconds | 10 to 10000; usual 100 |
| `api-hide` | What the web API does not tell. The page still shows it | A list of `players`, `markers`, `heights`, `worlds` |
| `trusted-proxies` | Web servers with a public address that may say who a visitor is, such as [those of Cloudflare](https.md#who-visits). Never name others, or visitors can pretend to be somebody else | A list of addresses and ranges such as `203.0.113.0/24`, also IPv6 |

## server.yml

| Setting | What it does | Values |
|---|---|---|
| `accept-mojang-download` | Agrees that the server downloads Minecraft's textures from Mojang. `/prettymap accept` does the same | `true` or `false`; usual `false` |
| `core-percent` | How much of one processor core drawing may use | From 1; usual 50. 100 is one whole core, 1000 is ten |
| `core-percent-while-busy` | The same while the server is busy | 1 to `core-percent`; usual 5 |
| `pause-above-mspt` | The server counts as busy while a tick takes more milliseconds than this. New land and pictures below links then wait | 10 to 50; usual 45 |
| `redraw-same-place-every` | So many seconds pass before the same place is drawn again | From 0.4; usual 0.4 |
| `wait-while-nobody-looks` | So many seconds a change waits for others while nobody has the map open | 0 to 3600; usual 30 |
| `night` | With `false` the plugin looks for no lamps, and the page has no Night and World time. Lamps found before stay on the disk | `true` or `false`; usual `true` |
| `player-heads` | With `false` all placed heads of players look like Steve. See below | `true` or `false`; usual `true` |
| `heads-from` | The address of a website that says which skin a player has, with `{player}` where the id or name goes, or `none`. See below | PlayerDB |
| `skins-from` | The address of a website that has the pictures of skins, with `{skin}` where the id of the skin goes, or `none`. See below | Crafthead |
| `banner-patterns` | With `false` banners show only the colour of their cloth. See below | `true` or `false`; usual `true` |
| `sign-text` | With `false` nobody can read signs on the map. See below | `true` or `false`; usual `true` |
| `paintings` | With `false` the map shows no paintings. See below | `true` or `false`; usual `true` |
| `item-frames` | With `false` it shows no item frames and nothing in them. See below | `true` or `false`; usual `true` |
| `maps-in-frames` | With `false` maps in item frames stay blank, also pictures of ArtMap. Needs `item-frames`. See below | `true` or `false`; usual `true` |
| `displays` | With `false` the map leaves out item displays and block displays. See below | `true` or `false`; usual `true` |
| `display-text` | With `false` nobody can read text displays on the map. See below | `true` or `false`; usual `true` |
| `hide-blocks` | Blocks that are never drawn. A change draws the map anew | A list of exact names such as `cobweb` or `minecraft:cobweb` |
| `resource-packs` | Your own packs. The first one wins | Folders and zips, from the server's folder |
| `map-folder` | Another place for the map, such as a larger disk. Needs a restart | A folder of its own, from the server's folder |
| `game-menu` | The name of the map in the game's pause menu | A text; `''` for none. Without this setting it is the `title` of the page |
| `aliases` | Other names for `/prettymap`. Need a restart | A list; usual `map` |

**`player-heads`:** heads that stand in the world or hang on walls show their skins. Heads from before are found while there is nothing to draw, and the map is not drawn anew for them. A head keeps the look of Steve when:

- its skin cannot be had. The server asks again half an hour later, or after a restart
- there are more than 20,000 different skins on the server, or more than 1,024 around what a visitor looks at. Then some of the heads there show theirs

When a plugin gives a head another skin without placing it anew, the map shows that about a minute after the server has saved the chunk.

**`heads-from` and `skins-from`:** most heads bring the id of their skin along, such as those that somebody dropped or that come from a website of heads. Then the server gets only the picture, once for each skin, from `skins-from`. A head that merely names a player is looked up at `heads-from` first, by the id or name of that player. Its answer has to hold the profile that Mojang gives, or the address of the skin.

The usual addresses are `https://playerdb.co/api/player/minecraft/{player}` and `https://crafthead.net/skin/{skin}`, so the server asks Mojang for nothing here. To get the pictures from Mojang all the same, write `https://textures.minecraft.net/texture/{skin}`. With `heads-from: none` heads that only name a player look like Steve, and with `skins-from: none` all that have no skin yet. A head that was looked up keeps that skin, also when the player changes theirs.

**`banner-patterns`:** banners that stand in the world or hang on walls show their patterns, also those of your resource packs. Those from before are found while there is nothing to draw, and the map is not drawn anew for them. The server asks nobody for anything here. Around what a visitor looks at up to 576 different banners show their patterns; with more, some there stay plain. From far away, where the map has no real blocks, a banner has the colour of its cloth. In a city with 12,900 banners with patterns they took about 0.3 MB on the disk, half a percent of its map.

When a command or a plugin gives a banner other patterns without placing it anew, the map shows that about a minute after the server has saved the chunk.

**`sign-text`:** visitors within 48 blocks of a sign can read it: signs on posts and walls and hanging ones, front and back, with dyes, glow and styles. Everybody who can open the map can read them, also signs behind a fence, on private land or in a room with a window. Think of coordinates, passwords for doors and what players wrote for friends, and switch it off if that is not for everybody.

- Signs that nobody can see from outside, such as those in closed rooms, never leave the server.
- What stands on signs reaches browsers as pictures. Nobody can put a link or a program into the page with a sign.
- Letters come from the game and your resource packs. Those that neither has as a picture are left out, such as Chinese ones and most emoji. Scrambled text is left out as well, and so is text that depends on the language of a player.
- Up to 256 signs show their text at once: the closest ones in the picture first.
- Signs from before are found while there is nothing to draw, and the map is not drawn anew for them. What players write shows at once. Dye, glow ink and what commands or plugins write show about a minute after the server has saved the chunk.
- In a city with 82,000 written signs they took about 0.5 MB on the disk, 0.8 percent of its map.

The files of the map say where signs are, but never what stands on them: the server reads that from the world when somebody comes near. With `false` and `/prettymap reload` the text goes from open pages, and all about signs from the files of the map.

A skin that few people ask for takes about a second. A city with 7,000 different ones has all of them after about an hour and a half.

**`paintings` and `item-frames`:** both hang on the map as in the game, also with paintings and items from your resource packs and data packs. What nobody can see from outside, such as in closed rooms, never leaves the server, and neither does what a plugin shows only to some players.

- An invisible frame shows only its item, and an item is turned as somebody turned it.
- Shields, banners and heads with the skin of a player are left out of frames.
- Those from before are found while there is nothing to draw, and the map is not drawn anew for them. What players hang up, take down or turn shows at once. What commands or plugins change about one that hangs there shows about a minute after the server has saved it.
- 10,000 frames with items and 5,000 paintings take about 0.5 MB on the disk. With `false` nothing of them stays there.

**`maps-in-frames`:** maps in item frames show their picture as in the game, also on walls of many maps and in invisible frames. Pictures of the plugin ArtMap show as well, and so do those of other plugins that write their colours into the map itself.

Everybody who can open the map can then look at them. Maps in frames may show land that is not on your web map, somebody's hidden base, or a place that is meant to be a secret. If you do not want that, set it to `false`. Only maps in frames that can be seen from outside leave the server. Those in closed rooms do not, nor do maps that nobody has hung up, nor those in frames that a plugin shows only to some players.

- A map that a player hangs up shows at once. What changes on a map that hangs there shows up to a minute after the server has saved it, which it usually does every five minutes.
- On Minecraft 26.2 the server does not save what a plugin paints on a map that it has saved before. Such a change shows once somebody hangs up, takes down or turns a frame close by.
- Some plugins paint only for the player who looks, such as those for videos and cameras. The server itself does not know these pictures, so such maps stay blank.
- Players, banners and other signs on a map are left out.
- Around what a visitor looks at up to 1,024 different pictures show, and the map keeps up to 10,000.
- Each different picture takes about 5 kB on the disk, at most 17, and is there once, however many frames show it. A wall of 6 x 4 maps takes about 90 kB, and 300 different pictures 1.4 MB. With `false` and `/prettymap reload` all of them go.

**`displays`:** many builds have statues, furniture and small things made of item displays and block displays. The map shows them where and how the game does: turned, stretched, mirrored and slanted, also with your resource packs. A new one shows after about ten seconds, and what a command or a plugin changes about one shows about a minute after the server has saved the chunk. The map leaves out:

- displays that are gone within ten seconds, such as the numbers of hits, and those that look different each time the server saves
- displays that a plugin shows only to some players, or that are not saved with the world
- displays that ride on a mob, a boat or a player
- furniture from Nexo, which the module `nexo` shows
- heads with the skin of a player, shields and tridents
- the glow around a display, and its own brightness

Item displays and block displays that always face the player stand as they were put. 1,000 displays take about 0.08 MB on the disk. With `false` and `/prettymap reload` nothing of them stays there.

**`display-text`:** visitors can read text displays from close by, large ones from farther away: with their colours, background, shadow and width, and turned towards the visitor where the game does that. The page hides them at first. Close to a place that has some, "Text displays" comes into the list of layers, and there each visitor can switch them on. To show them to everybody at once, write this into `page.yml`:

```yaml
layers:
  ":texts": {show: at-first}
```

A layer that is hidden keeps nothing secret: whoever can open the map can switch it on. With `display-text: false` the texts never leave the server. For texts the same holds as for displays above, and also:

- Texts that nobody can see from outside, such as those in closed rooms, never leave the server.
- What they say reaches browsers as pictures. Letters that neither the game nor your resource packs have as a picture are left out, and so is scrambled text.
- Up to 128 texts show at once: those that look largest first.
- A text that is another one each time the server saves, such as a clock, is left out.
- Many plugins for floating texts keep them out of the world and send them to players only. The map cannot know of those.

As with signs, the files of the map never say what stands there.

**`hide-blocks`:** common solid blocks such as stone open caves to daylight. Drawing then takes more time, and the map more space. Water cannot be hidden, and stays where a hidden block stands in it.

**`resource-packs`:** `/prettymap reload` reads them again when the list or one of their files has changed. If one cannot be read, the old ones stay and the answer says so. The plugin works with copies of zips, in `generated/packs/`, so you can replace a zip at any time. Folders are read where they are.

**`map-folder`:** the plugin never moves or deletes a map because of this setting. To keep the one you have, stop the server and move what is in `generated/map/` to the new folder. Otherwise all is drawn anew. `preview.png` stays in `settings/`.

## messages.yml

Every text that visitors read on the page and players read in the game. Write your own words or another language behind the names. Texts that you leave out stay English, and so do the answers that only admins get.

| Setting | What it does | Values |
|---|---|---|
| `language` | How numbers and prices are written: 1,250 or 1.250 | `en`, `de`, `fr`, `pt-BR` and so on |
| `clock` | The clock of the world | `24` or `12` |
| `page` | Texts on the page. They are plain text, never HTML | Texts |
| `chats` | What chats show below a link to the whole map | Text |
| `game` | Texts in the game, with colours such as `<red>` and `<bold>` | Texts. `<link>` and `<why>` stand for what belongs there |
| `cards` | Words that go into the texts of modules | Texts with words in braces, such as `{count}` |

Titles and lines of markers are in the files of the [modules](#modules). Another name for a layer is best written in [`layers`](#layers) in `page.yml`. After a change here open pages load anew within ten seconds.

## Modules

What each module can do is in [docs/modules.md](modules.md). Its settings are in `plugins/PrettyMap/settings/modules/<name>.yml`. A reload changes what is on the map without emptying it. When a file has a mistake, that module goes on with its settings from before, and the others take theirs. When it has one while the server starts, the module stays off until the next restart.

These work the same wherever a module has them:

| Setting | What it does | Values |
|---|---|---|
| `only` | Shows nothing but what is in this list | A list. Empty means all |
| `hide` | Leaves this out, also when it is in `only` | A list |
| `width` | The outline in pixels | 0 to 20 |
| `opacity` | How much the colour covers | 0 to 1 |
| `size` | How large icons are | 0.5 to 3 |
| `farthest` | From how near things show | Blocks |
| `texts` | What stands on the map (`title`) and in the panel (`details`) | Texts with words in braces |
| `currency` | How prices look | A text with `{amount}`, such as `"${amount}"` |
| `read-again-after` | How often everything is read again, for changes that nothing told the module about | Seconds |

- **Lists** take `world:world_nether` in every module, and in those with owners also a player by name or UUID, or one player in one world: `world_nether/Steve`. Capital letters make no difference. What is left out never leaves the server.
- **Icons** are a picture of the module, a picture of your folder `settings/icons` by its name, `dot`, `none`, or a colour such as `"#d9730d"` for a dot.
- **Texts** may have `**bold**` and `[links](https://example.com)`. A line is left out when a word in it is not known or not to be shown.

### griefprevention

| Setting | What it does | Values |
|---|---|---|
| `name`, `shown-at-first` | The name of the layer, and whether it is on at first | `Claims`, `false` |
| `owners` | Says whose each claim is, to everybody who opens the map | `false` |
| `trusted` | Says who may do what in a claim, to everybody who opens the map | `false` |
| `admin-claims`, `subdivisions` | Whether these are there | `true`, `false` |
| `walls` | Walls up to the sky instead of areas on the ground | `false` |
| `only`, `hide` | Also `administrator` for administrative claims | Lists |
| `colours` | `claims`, `admin-claims`, `subdivisions`; `one-for-each-owner` works only with `owners`; `of-owners` and `of-claims` are your own choices by player or by the number of the claim | Colours |
| `width`, `opacity` | See above | `2`, `0.25` |
| `hide-from-afar` | Claims show only from as near as `farthest` says. Without it they show from any distance | `false` |
| `farthest` | See above. Counts only with `hide-from-afar` | `2500` |
| `texts` | `claim`, `admin-claim` and `subdivision` are the titles, `details` the lines below | Texts |
| `read-again-after` | See above | `30` |

Words: `{owner}` `{size}` `{area}` `{subdivisions}` `{managers}` `{builders}` `{containers}` `{accessors}` `{id}` `{world}`. `{nobody}` is there only when nobody is trusted in a claim, and says so.

### towny

| Setting | What it does | Values |
|---|---|---|
| `layers` | The name of each layer, and whether it is on at first: `towns`, `nations`, `for-sale` and `plots` | Only `towns` is on |
| `leaders` | Says who leads and who founded each town and nation | `true` |
| `residents` | Says who lives where, who has which rank and who owns which plot | `false` |
| `money` | Says what is in banks, and taxes and upkeep | `false` |
| `plots` | Which kinds of plots are there: `for-sale`, `shop`, `embassy`, `arena`, `inn`, `farm`, `bank`, `jail`, `wilds`, `default` for plots without a kind, and `others`. Kinds that another plugin has added go here by their name as well | `true`, `false` |
| `only`, `hide` | Also `town:Oakford` and `nation:Northern_Isles`, by name or UUID | Lists |
| `colours` | With `of-towny` towns and nations have the colours that Towny gives them. Towny picks one at random until somebody sets it. With `false` each gets one that never changes. `without-nation` is for towns without a nation while people look at nations. The kinds of plots have theirs by name | `true`, colours |
| `icons` | `town`, `capital`, `ruined`, `outpost` | Icons. The module has these four |
| `icon-names` | When the names at icons show, whatever `page.yml` says: `always`, where there is room, or `hover` | `always` |
| `width`, `opacity`, `size` | See above | `2`, `0.25`, `1` |
| `farthest` | See above, for `towns`, `outposts` and `plots`. The land of towns always shows | `5000`, `2500`, `600` |
| `nearest-nations` | From how far away on the names of nations show, in blocks | `3000` |
| `texts` | `town`, `nation`, `outpost`, `plot` and `for-sale` are the titles, `town-details`, `nation-details` and `plot-details` the lines below. `kinds` gives kinds of plots other names, such as `shop: Market` | Texts |
| `currency` | See above | `"${amount}"` |
| `read-again-after` | See above | `10` |

With `only: ["town:Oakford"]` nothing names its nation. Add `nation:Northern_Isles` for that, which also brings all its towns.

Words for towns: `{town}` `{nation}` `{capital}` `{mayor}` `{founder}` `{residents}` `{size}` `{area}` `{outposts}` `{founded}` `{open}` `{public}` `{peaceful}` `{spawn}` `{board}` `{allies}` `{enemies}` `{ruined}` `{price}` `{pvp}` `{fire}` `{mobs}` `{explosions}` `{world}`. With `residents` also `{names}` and `{ranks}`, and with `money` also `{bank}` `{tax}` `{upkeep}`.

- `{capital}` is the nation whose capital the town is, and `{price}` what the whole town costs when it is for sale.
- `{ranks}` says who has which rank, such as assistants.
- `{board}` is what the town or nation has written on its board.
- `{pvp}`, `{fire}`, `{mobs}` and `{explosions}` say `on` or `off`. `{open}`, `{public}` and `{peaceful}` say `yes` or `no`. `messages.yml` can change those words.
- `{spawn}` is the name for `/t spawn`, only when the town is public and the server lets people go there.

Words for nations: `{nation}` `{leader}` `{capital}` `{towns}` `{residents}` `{size}` `{area}` `{founded}` `{open}` `{public}` `{peaceful}` `{spawn}` `{board}` `{allies}` `{enemies}` `{world}`, and as above `{names}` `{ranks}` `{bank}` `{tax}` `{upkeep}`.

Words for plots: `{kind}` `{plot}` `{price}` `{town}` `{size}` `{area}` `{world}`, and `{owner}` with `residents`. `{plot}` is the name of the plot.

For example, more about a town in the panel:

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
| `layers` | The name of each layer, and whether it is on at first: `lands` and `nations` | Only `lands` is on |
| `owners` | Says whose each land and nation is | `true` |
| `members` | Says who is in each land and nation | `false` |
| `money` | Says what is in banks, and upkeep | `false` |
| `camps` | Whether camps are there | `false` |
| `admin-lands` | Which admin lands are there: `all`, `none`, or `listed` for only those that have the flag `listed` switched on in Lands. That flag is off at first, so an admin land does not show until you switch it on there, or choose `all`. A nation goes with its capital | `listed` |
| `only`, `hide` | Also `land:Oakford` and `nation:Northern_Isles`, by name or by the id that `%lands_land_ulid%` gives | Lists |
| `colours` | With `of-lands` lands and nations have the colour of their name in Lands, such as blue for `<blue>Oakford`. Those without one have the colour that Lands gives them for web maps (`web.yml` there). Without that, or with `false`, they get one that never changes. `admin-lands` is for lands of the server that have none, and `without-nation` for lands without a nation while people look at nations | `true`, colours |
| `icons` | For `land`, `capital`, `admin-land` and `camp`. With `from-lands` each has the item that is its icon in Lands, on a pin: green for lands, gold with a crown for capitals of nations, purple for lands of the server, brown for camps | `from-lands`, and `camp` for camps. Icons. The module has these four |
| `heads-from` | The address of a website that says which skin a player has, with `{player}` where the id or name goes, or `none`. See below | PlayerDB |
| `skins-from` | The address of a website that has the pictures of skins, with `{skin}` where the id of the skin goes, or `none`. See below | Crafthead |
| `icon-names` | When the names at icons show, whatever `page.yml` says: `always`, where there is room, or `hover` | `always` |
| `width`, `opacity`, `size` | See above | `2`, `0.25`, `1` |
| `farthest` | See above, for icons. The land itself always shows | `5000` |
| `nearest-nations` | From how far away on the names of nations show, in blocks | `3000` |
| `texts` | `land` and `nation` are the titles, `land-details` and `nation-details` the lines below | Texts |
| `currency` | See above | `"${amount}"` |
| `show-changes-every` | Holds all changes back and shows them together, at fixed times: with `600` at :00, :10, :20 and so on. Somebody would want this because a claim that shows at once tells everybody where a player is right now. `0` shows each change as soon as it is known | `0`, seconds |
| `read-again-after` | See above | `10` |

With `show-changes-every` the map, the cards, the search and [the web API](api.md) all know only what showed last. Land that was given up stays until the next time as well. Only what became private goes at once: a spawn that visitors may no longer go to, and an admin land that is no longer listed. After a start everything shows as it is then. So it does after `/prettymap reload` when you have changed the settings of this module; any other reload leaves the changes waiting. This has nothing to do with `read-again-after`, which finds changes that Lands does not tell of.

With `only: ["land:Oakford"]` nothing names its nation. Add `nation:Northern_Isles` for that, which also brings all its lands.

Items look as in an inventory, also with [your resource packs](#packs), and only those that lands use are drawn. The module's own icon shows instead for the few items that the map cannot draw, such as banners and shields, for a head whose skin is not here yet, and with Lands before 9.8, which does not tell the icon.

Most heads bring their skin along, such as those from a website of heads. The server gets the picture of that from `skins-from`, which learns the id of the skin, and asks nobody else. A head that only names a player is looked up at `heads-from`, so that website learns the id or name of the player, and the address of your server. Unless you write its addresses there, nobody asks Mojang: `https://sessionserver.mojang.com/session/minecraft/profile/{player}`, which takes ids only, and `https://textures.minecraft.net/texture/{skin}`. Any other website will do that answers with JSON in which the skin stands as Mojang writes it, or as an address on `textures.minecraft.net` under a name with `skin` in it. Each player is asked for once until the server restarts, and skins stay in `generated/lands/heads` for 60 days. With `owners: false` a land has the usual icon when its icon is the head of its owner, or one that has only a name. Visitors of the map ask none of these websites.

Words for lands: `{land}` `{title}` `{tag}` `{nation}` `{capital}` `{owner}` `{members}` `{size}` `{area}` `{level}` `{category}` `{founded}` `{public}` `{spawn}` `{allies}` `{enemies}` `{world}`. With `members` also `{names}`, and with `money` also `{bank}` `{upkeep}`.

- `{title}` is what the land says to whoever enters, without colours. Lands gives those that chose none the title that is usual on the server, so remove the line if that says nothing. It is missing when it is only the name of the land.
- `{tag}` is the short name that a land or nation can have besides.
- `{capital}` is the nation whose capital the land is.
- `{public}` says `yes` when visitors may go to the spawn of the land: its level allows that, and the roles for visitors have both flags for it, `spawn_teleport` and `land_enter`. Otherwise the map never tells where the spawn is.
- `{spawn}` is the name for `/lands spawn`, only when the land is public.

Words for nations: `{nation}` `{tag}` `{owner}` `{capital}` `{lands}` `{members}` `{size}` `{area}` `{level}` `{founded}` `{allies}` `{enemies}` `{world}`, and as above `{names}` `{bank}`. `{members}` and `{names}` are missing when some lands of the nation are hidden, as they would tell of those.

Lands before 9.5 cannot say which admin lands are listed, so none show with `listed`. Before 9.0 it cannot say whether a level allows visitors either, so no land is public.

### plotsquared

| Setting | What it does | Values |
|---|---|---|
| `layers` | The name of each layer, and whether it is on at first: `plots`, `for-sale` and `free-plots` | Only `plots` is on |
| `most-free-plots` | How many free plots the layer has in each plot world, from the middle outwards. Only those on drawn land count. `0` leaves them out | `1000` |
| `owners` | Says whose each plot is | `true` |
| `trusted` | Says who is trusted and who is added in a plot | `false` |
| `denied` | Says who may not enter a plot | `false` |
| `only`, `hide` | Also `server` for plots of the server, and `plot:3;4` or `plot:plots;3;4`, by id or by alias | Lists |
| `colours` | `plots`, `for-sale` for the layer of that name, `free-plots`, `server-plots` and `done`, where `none` leaves out one of the last two. `one-for-each-owner` gives each owner one that never changes. `of-owners`, `of-plots` and `of-worlds` are your own choices by player, by id and by world. `one-for-each-owner` and `of-owners` work only with `owners` | Colours |
| `width`, `opacity` | See above | `2`, `0.25` |
| `hide-from-afar` | Plots show only from as near as `farthest` says. Without it they show from any distance | `false` |
| `farthest` | See above. Counts only with `hide-from-afar` | `2500` |
| `farthest-names` | From how near the names of plots show, in blocks. With `0` no names stand on the map, and the search does not find plots by their owner | `600` |
| `texts` | `plot`, `plot-with-alias` and `free-plot` are the titles, `details` and `free-details` the lines below | Texts |
| `currency` | See above | `"${amount}"` |
| `read-again-after` | See above. Free plots on land that was drawn since show then, too | `10` |

When more than one colour fits, the first of these counts: `of-plots`, `of-owners`, `done`, `server-plots`, `of-worlds`, `one-for-each-owner`, `plots`.

Words for plots: `{id}` `{alias}` `{owner}` `{plots}` `{size}` `{area}` `{width}` `{height}` `{price}` `{rating}` `{done}` `{claimed}` `{description}` `{cluster}` `{visit}` `{world}` `{part}`. With `trusted` also `{trusted}` and `{members}`, and with `denied` also `{denied}`.

- `{plots}` says how many plots are merged, and is missing for a single one.
- `{price}` is there only while a plot is for sale and PlotSquared has an economy to pay with.
- `{done}` and `{claimed}` are the days when somebody finished and claimed the plot, and `{description}` is the flag of that name.
- `{members}` are those who may build only while the owner is online.
- `{visit}` is the name for `/plot visit`. It is missing when the flag `untrusted-visit` keeps visitors out.
- `{part}` is the name of the area, in worlds with more than one.

A plot with the flag `hide-info` only has `{id}` `{size}` `{area}` `{width}` `{height}` `{world}` `{part}`. Its colour does not tell whose it is either, and the search does not find its owner.

Words for free plots: `{id}` `{price}` `{size}` `{area}` `{width}` `{height}` `{world}` `{part}`. There `{price}` is what claiming one costs.

### playerwarps

| Setting | What it does | Values |
|---|---|---|
| `name`, `shown-at-first` | The name of the layer, and whether it is on at first | `Warps`, `true` |
| `owners` | Says whose each warp is | `true` |
| `server-warps`, `unsafe` | Whether these are there | `true` |
| `restricted` | Whether warps with a password or invitation are there | `false` |
| `only`, `hide` | Also `server`, `warp:shop` and `category:food` | Lists |
| `icons` | `warps`, `server-warps`, `sponsored`; `of-categories` and `of-warps` are your own choices by name | Icons. The module has `warp`, `server-warp` and `sponsored-warp` |
| `size`, `farthest` | See above | `1`, `10000` |
| `texts` | `title` and `details` | Texts |
| `currency` | See above | `"{amount}"` |
| `read-again-after` | See above | `30` |

Words: `{name}` `{warp}` `{owner}` `{description}` `{category}` `{rating}` `{stars}` `{ratings}` `{visits}` `{favourites}` `{price}` `{created}` `{sponsored}` `{needs}` `{id}` `{world}`. `{warp}` is the name for the command.

### chestshop

| Setting | What it does | Values |
|---|---|---|
| `owners` | Says whose each shop is. Shops of the server always say so | `true` |
| `admin-shops` | Whether shops of the server are there | `true` |
| `sold-out` | Whether shops are there that have nothing left to sell and no room to buy | `true` |
| `only`, `hide` | Also `server` and `item:diamond` | Lists |
| `icons` | `shops` and `sold-out` | Icons |
| `size`, `farthest` | See above. Thousands of shops cover the city from afar | `1`, `250` |
| `texts` | `title` and `details`. The title has to begin with `{item}`, as the search sorts by it, and `{price}` next to it lists the cheapest first | Texts |
| `read-again-after` | See above. Shops change only this way | `60`, at least 30 |

Words: `{item}` `{price}` `{buy}` `{sell}` `{owner}` `{amount}` `{buyprice}` `{sellprice}` `{each}` `{stock}` `{world}`. `{price}` and `{each}` are for one item, and `{price}` also says when a shop is sold out or full. `{buyprice}` and `{sellprice}` are for the `{amount}` that is traded at once. Prices look as Treasury writes them.

### quickshop

| Setting | What it does | Values |
|---|---|---|
| `owners` | Says whose each shop is. Unlimited shops say that they are of the server | `true` |
| `admin-shops` | Whether unlimited shops are there | `true` |
| `sold-out` | Whether shops are there that are sold out, full or frozen | `true` |
| `only`, `hide` | Also `server` for unlimited shops, and `item:diamond` | Lists |
| `icons` | `shops` and `sold-out`. `item` shows the item that the shop trades | `item`, or as above |
| `colours` | `sells`, `buys` and `sold-out`: the ring around the item, or the dot | Colours |
| `size`, `farthest` | See above. Thousands of shops cover the city from afar | `1`, `250` |
| `texts` | `title` and `details`. The title has to begin with `{item}`, as the search sorts by it, and `{price}` next to it lists the cheapest first | Texts |
| `currency` | See above. A shop with a currency of its own has the name of that behind the amount | `"${amount}"` |

Words: `{item}` `{price}` `{buy}` `{sell}` `{stack}` `{stock}` `{room}` `{about}` `{name}` `{owner}` `{frozen}` `{amount}` `{buyprice}` `{sellprice}` `{each}` `{world}`.

- `{price}` and `{each}` are for one item, and `{price}` also says when a shop is sold out or full. `{buyprice}` and `{sellprice}` are for the `{amount}` that is traded at once, and `{stack}` for a full stack.
- `{room}` says how many items a shop still takes. It and `{stock}` are missing for unlimited shops, and until QuickShop has counted what is in the chest.
- `{about}` is what players read under the name of the item, such as enchantments, and `{name}` is the name of the shop.
- `{frozen}` is a sentence that is there only while nobody can trade.

There is no `read-again-after`, as QuickShop tells of every change. A shop is on the map only while the group `everyone` in QuickShop's `group.yml` has `quickshop-hikari.search` and `quickshop-hikari.show_information`. Change that file and use `/qs reload`, and the map follows.

Heads get their skins as `heads-from` and `skins-from` in `server.yml` say, and are a dot until the skin is there.

### directions

| Setting | What it does | Values |
|---|---|---|
| `icons` | By the kind of transport in Directions, such as `ferry`. `other` is for all that are not there | Icons. The module has `train` and `bus` |
| `size`, `farthest` | By the kind too, or one number for all | `1`; `8000` for trains, `2000` for others |
| `read-again-after` | See above. Stops change only this way | `60`, at least 10 |

### realty

| Setting | What it does | Values |
|---|---|---|
| `for-sale`, `for-rent` | Whether these plots are there. Auctions are for sale | `true` |
| `other-plots` | Whether plots are there that are not on offer, so that the search finds every plot | `false` |
| `only`, `hide` | `plot:c-104` or worlds. Owners do not work here, as the map never hears of them | Lists |
| `colours` | `for-sale`, `for-rent`, `other-plots` | Colours |
| `width`, `opacity`, `farthest` | See above | `2`, `0.25`, `600` |
| `walls` | Plots up to so many blocks high have walls, higher ones lie flat on the ground | `100`, or `false` for all flat |
| `listing` | The page about a plot on your website, such as `"https://plots.example.com/{world}/{plot}"` | An address, or empty |
| `texts` | `title`; one line for each kind: `for-sale`, `auction`, `for-rent`, `other-plots`; and `details` for all | Texts |
| `currency` | See above | `"${amount}"` |
| `read-again-after` | See above | `3600`, at least 60 |

Words: `{plot}` `{world}` `{price}` `{time}` `{listing}`.

### chunkyborder

| Setting | What it does | Values |
|---|---|---|
| `show-beyond` | Whether the map goes on beyond the borders, as far as `radius` in `worlds.yml`. With `false` it is trimmed at the border: nothing outside is drawn or takes space | `true`, `false`, or a list of the worlds where it goes on while all others are trimmed; usual `true` |

The name, colour and width of the border and whether it is on at first are in `map-options` in ChunkyBorder's `config.yml`. After a change there use `/chunky reload` first and then `/prettymap reload`.

### nexo

| Setting | What it does | Values |
|---|---|---|
| `furniture` | Whether furniture is on the map. Blocks look as in Nexo's pack either way | `true` |
| `hide` | Kinds of furniture by their name in Nexo, or worlds | A list |

### players

| Setting | What it does | Values |
|---|---|---|
| `faces` | Skins and faces, which your server gets for the page | `true` |
| `skins-from` | The address of a website that has the pictures of skins, with `{skin}` where the id of the skin goes, or `none`. It never learns whose skin it is. For those of Mojang write `https://textures.minecraft.net/texture/{skin}` | Crafthead |
| `at-first` | What the map shows of players who never chose | `full`, `pin` or `hidden` |
| `at-most` | The most it shows of anybody, whatever they chose. A pin tells no height, no direction and not whether they fly, ride, sneak or sleep | `full`, `pin` or `hidden` |
| `hide` | Never shows players there or then | `world:world_nether`, `sneaking`, `creative`, `adventure`, `survival`, `underground` |
| `invisible` | With `true` players also show while they are invisible in the game, such as by a potion | `false` |
| `people` | Little people close up. With `false` all are pins | `true` |
| `mounts` | Whether what little people ride is drawn too. It never is while somebody sits on it whom the map does not show, or only as a pin | `true` |
| `names` | When pins show names: under the mouse, or always. In a crowd, names take room from other pins | `hover` or `always` |
| `every` | How often pages hear where players are. What hides somebody works within a second all the same | `1` to `10` seconds |

- `underground` means that no light of the sky reaches a player and that there is stone, earth or sand above. So caves and cellars count, and rooms without a window do not.
- Spectators and players hidden by a vanish plugin never show, and no setting changes that. A vanish plugin has to mark its players as `vanished`, as most do: with `invisible: true` the map could show those of one that only makes them invisible. Whoever has the permission `prettymap.shown` set to `false`, such as with `/lp user Steve permission set prettymap.shown false`, never shows either. Everybody has it at first.
- Players who used `/prettymap show` before the version that brought `at-first` count as never having chosen.
