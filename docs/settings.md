# Settings

All settings are in `plugins/PrettyMap/settings/`. The plugin writes each file once and never changes it again.

| File | What is in it |
|---|---|
| `worlds.yml` | The worlds on the map, and the piece of each that is shown |
| `page.yml` | How the page looks and what it does |
| `web.yml` | Address, link, certificate, and what other websites may ask |
| `server.yml` | Drawing, resource packs, and the names of the command |
| `markers.yml`, `icons/` | [Your own markers](markers.md) |
| `modules/` | A file for each [module](modules.md) that has settings |

`/prettymap reload` reads them again, and pages that are open follow at once. When a file has a mistake it says which, and all stays as it was. The area of a world, `map-folder`, `aliases` and new jars of modules need a restart.

A setting that is missing works as in the file that came with the plugin, or as the tables below say. Those files are in `generated/defaults/`, so after an update you can look up there what is new. Some settings are only in the tables: write them into the file yourself if you need them.

`plugins/PrettyMap/generated/` is what the plugin makes itself: the map, and what it downloads. You can delete it while the server is off, and the map is drawn again. `plugins/PrettyMap/modules/` has only the jars of modules.

## From version 0.1.4 and older

Those had everything in one `settings.yml` beside the map. The first start with a newer version moves it all to its new place, and nothing is drawn again. Your files from before are in `settings/old/`, also with whatever you had written beside the settings.

## worlds.yml

The file has an example of a world with everything it can have.

## page.yml

Each setting is explained in the file.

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
| `core-percent` | How much of one processor core drawing may use | 1 to 800; usual 50 |
| `core-percent-while-busy` | The same while the server is busy | 1 to `core-percent`; usual 5 |
| `pause-above-mspt` | The server counts as busy while a tick takes more milliseconds than this. New land and pictures below links then wait | 10 to 50; usual 45 |
| `redraw-same-place-every` | So many seconds pass before the same place is drawn again | From 0.4; usual 0.4 |
| `wait-while-nobody-looks` | So many seconds a change waits for others while nobody has the map open | 0 to 3600; usual 30 |
| `night` | With `false` the plugin looks for no lamps, and the page has no Night and World time. Lamps found before stay on the disk | `true` or `false`; usual `true` |
| `hide-blocks` | Blocks that are never drawn. A change draws the map anew | A list of exact names such as `cobweb` or `minecraft:cobweb` |
| `resource-packs` | Your own packs. The first one wins | Folders and zips, from the server's folder |
| `map-folder` | Another place for the map, such as a larger disk. Needs a restart | A folder of its own, from the server's folder |
| `game-menu` | The name of the map in the game's pause menu | A text; `''` for none. Without this setting it is the `title` of the page |
| `aliases` | Other names for `/prettymap`. Need a restart | A list; usual `map` |

**`hide-blocks`:** common solid blocks such as stone open caves to daylight. Drawing then takes more time, and the map more space. Water cannot be hidden, and stays where a hidden block stands in it.

**`resource-packs`:** `/prettymap reload` reads them again when the list or one of their files has changed. If one cannot be read, the old ones stay and the answer says so. The plugin works with copies of zips, in `generated/packs/`, so you can replace a zip at any time. Folders are read where they are.

**`map-folder`:** the plugin never moves or deletes a map because of this setting. To keep the one you have, stop the server and move what is in `generated/map/` to the new folder. Otherwise all is drawn anew. `preview.png` stays in `settings/`.

## Modules

What each module can do is in [docs/modules.md](modules.md).
