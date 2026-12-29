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

`/prettymap reload` reads them again, and pages that are open follow at once. When a file has a mistake it says which, and all stays as it was. `resource-packs`, `aliases` and new jars of modules need a restart.

A setting that is missing works as in the file that came with the plugin. Those files are in `generated/defaults/`, so after an update you can look up there what is new.

`plugins/PrettyMap/generated/` is what the plugin makes itself: the map, and what it downloads. You can delete it while the server is off, and the map is drawn again. `plugins/PrettyMap/modules/` has only the jars of modules.

## From version 0.1.4 and older

Those had everything in one `settings.yml` beside the map. The first start with a newer version moves it all to its new place, and nothing is drawn again. Your files from before are in `settings/old/`, also with whatever you had written beside the settings.

## worlds.yml

The file has an example of a world with everything it can have.

You can add, remove and change worlds while the server runs. What was drawn of a world that you take out stays on the disk for when it comes back. When a new area leaves out land that is drawn, `/prettymap reload` says how much that is, and only a second reload within five minutes deletes it. Another `kind`, `roof` or `caves-deep` draws that world anew.

## page.yml

Each setting is explained in the file.

## web.yml

Each setting is explained in the file.

## server.yml

Each setting is explained in the file.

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
| `width`, `opacity`, `farthest` | See above | `2`, `0.25`, `2500` |
| `texts` | `claim`, `admin-claim` and `subdivision` are the titles, `details` the lines below | Texts |
| `read-again-after` | See above | `30` |

Words: `{owner}` `{size}` `{area}` `{subdivisions}` `{managers}` `{builders}` `{containers}` `{accessors}` `{id}` `{world}`. `{nobody}` is there only when nobody is trusted in a claim, and says so.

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

Words: `{item}` `{price}` `{buy}` `{sell}` `{owner}` `{amount}` `{buyprice}` `{sellprice}` `{each}` `{stock}` `{world}`. `{price}` and `{each}` are for one item, `{buyprice}` and `{sellprice}` for the `{amount}` that is traded at once. Prices look as Treasury writes them.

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
| `show-beyond` | Whether the map goes on beyond the borders | `false`, `true`, or a list of the worlds where it does |

The name, colour and width of the border and whether it is on at first are in `map-options` in ChunkyBorder's `config.yml`. After a change there use `/chunky reload` first and then `/prettymap reload`.

### nexo

| Setting | What it does | Values |
|---|---|---|
| `furniture` | Whether furniture is on the map. Blocks look as in Nexo's pack either way | `true` |
| `hide` | Kinds of furniture by their name in Nexo, or worlds | A list |

### players

| Setting | What it does | Values |
|---|---|---|
| `faces` | Skins and faces, which your server gets from Mojang | `true` |
| `at-first` | What the map shows of players who never chose | `full`, `pin` or `hidden` |
| `at-most` | The most it shows of anybody, whatever they chose. A pin tells no height, no direction and not whether they fly or ride | `full`, `pin` or `hidden` |
| `hide` | Never shows players there or then | `world:world_nether`, `sneaking`, `creative`, `adventure`, `survival`, `underground` |
| `people` | Little people close up. With `false` all are pins | `true` |
| `names` | When pins show names: under the mouse, or always. In a crowd, names take room from other pins | `hover` or `always` |
| `every` | How often pages hear where players are. What hides somebody works within a second all the same | `1` to `10` seconds |

- `underground` means that no light of the sky reaches a player and that there is stone, earth or sand above. So caves and cellars count, and rooms without a window do not.
- Spectators and invisible or vanished players never show, and no setting changes that. The same goes for whoever has the permission `prettymap.unseen`, which nobody has at first, not even operators. A permissions plugin gives it to whoever has all permissions (`*`), so set it to `false` for them if they should be on the map: `/lp user Steve permission set prettymap.unseen false`.
- Players who used `/prettymap show` before the version that brought `at-first` count as never having chosen.
