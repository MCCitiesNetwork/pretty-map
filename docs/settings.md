# Settings

All settings are in `plugins/PrettyMap/settings/`. The plugin writes each file once and never changes it again.

| File | What is in it |
|---|---|
| `worlds.yml` | The worlds on the map, and the piece of each that is shown |
| `page.yml` | How the page looks and what it does |
| `web.yml` | Address, link, certificate, and what other websites may ask |
| `server.yml` | Drawing, resource packs, and the names of the command |
| `markers.yml`, `icons/` | [Your own markers](markers.md) |
| `style.css` | Optional: [your own styles](#stylecss) for the page |
| `modules/` | A file for each [module](modules.md) that has settings |

`/prettymap reload` reads them again, and pages that are open follow at once. When a file has a mistake it says which, and all stays as it was. The area of a world, `resource-packs`, `aliases` and new jars of modules need a restart.

A setting that is missing works as in the file that came with the plugin. Those files are in `generated/defaults/`, so after an update you can look up there what is new.

`plugins/PrettyMap/generated/` is what the plugin makes itself: the map, and what it downloads. You can delete it while the server is off, and the map is drawn again. `plugins/PrettyMap/modules/` has only the jars of modules.

## From version 0.1.4 and older

Those had everything in one `settings.yml` beside the map. The first start with a newer version moves it all to its new place, and nothing is drawn again. Your files from before are in `settings/old/`, also with whatever you had written beside the settings.

## worlds.yml

The file has an example of a world with most of what it can have. These are about how a world looks, and all of them can be left out:

| Setting | What it does | Values |
|---|---|---|
| `start.x`, `start.z` | The place in the middle when somebody opens the world | Blocks. Without them the middle of the world |
| `start.blocks` | How many blocks fit across the shorter side of the window | Without it the whole world |
| `start.view` | How the camera leans | `flat`, `angled`, `3d` |
| `start.turn` | Which way is up, to the right from north. With `only-flat: true` it is always north | Degrees: `90` for east |
| `sky` | The colour around the world and far away | `'#rrggbb'` |
| `brightness` | How light the world is by day | 50 to 150 percent |
| `haze` | How far away the haze begins | 25 to 170 percent |
| `nearest` | How close anybody can go, counted like `start.blocks` | Up to 1000 blocks |
| `farthest` | How far away anybody can go, counted the same. A world with a `globe` ignores it | Blocks, no less than `nearest` |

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
| `hide` | Leaves out parts of the page. Without `coordinates` a right-click offers none either | `search`, `worlds`, `layers`, `coordinates`, `clock`, `ruler`, `globe`, `zoom`, `time-of-day` |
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
| Of the page | `:players`, `:colours`, `:lines`, `:sea`, `:maps`, `:globe`, and `:time` for the buttons for day and night |
| Of `markers.yml` | A colon and the name there, such as `:places` |
| Of modules and plugins | `prettymap:griefprevention.claims`, `prettymap:realty.for-sale` and so on. The [web API](api.md) lists all of them |

`:players: {show: never}` only takes players off the page. To keep them on your server, remove the module.

### style.css

For everything else there is `plugins/PrettyMap/settings/style.css`, with up to 20 KB of CSS. It comes after all other styles. `@import` is left out. An update of the plugin can change what the parts of the page are called, so look at the page after each one.

```css
:root { --box: #fffbe8; }
```

## web.yml

Each setting is explained in the file.

## server.yml

Each setting is explained in the file.

## Modules

What each module can do is in [docs/modules.md](modules.md).
