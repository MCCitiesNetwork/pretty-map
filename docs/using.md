# Using PrettyMap

## Opening the map

The map starts once you have run `/prettymap accept`. Then open it in a browser:

- On the same computer as the server: `http://localhost:8110`
- From anywhere else: the address of your server with the port, such as `http://play.example.com:8110`

The port must be open in your firewall. On a rented server, your host must assign you a port for the map. Set it as `port` in `plugins/PrettyMap/settings/web.yml` and run `/prettymap reload`. `/prettymap status` tells you whether somebody from outside has opened the map.

Everybody who can reach the port can see the map. For your own address, see [Https and reverse proxies](https.md).

## How the map opens

Each world in `plugins/PrettyMap/settings/worlds.yml` can have a `start`. It sets the place in the middle, how many blocks fit in the window, and the view: flat, angled, 3D or [free flight](#free-flight). Without it, the map opens from above and shows the whole world, or the drawn part while the map is new.

In `page.yml`, `icon-names` sets whether icon names show always or on hover, and `icon-names-side` on which side of the icon. For themes, colours, a link to your website and more, see [Settings](settings.md#pageyml).

## Links to a place

The address in the browser follows the map. `?at=2989,2893,350,48,30` is x, z, the distance of the camera, its tilt and its direction. Worlds other than the first have their name in front: `?at=world_nether/120,-40,350`. In [free flight](#free-flight), x and z are the position of the camera itself, and a sixth number is its height.

To share a place, copy the address. Or click something and press "Copy link", which also opens its details in the panel. Older links with a `#` still work.

Discord and other chats show a picture of the place below the link. To get these pictures:

1. Set `link` in `web.yml` to the address of the map. Chats must be able to open it without logging in.
2. Run `/prettymap reload`.

To turn them off, set `link-previews: false`.

The plugin draws at most 20 pictures a minute, and none while a tick takes more than 45 ms (`pause-above-mspt` in `server.yml`). The chat then shows the link without a picture. Links with a `#` only show the whole map.

## Large worlds

A map can reach up to a million blocks from its middle if the server has enough memory. Set `radius` and `radius-z` in `worlds.yml`. A new map covers everything inside the world border. If the border is over 40,000 blocks away, the map starts with 3,000 blocks around the spawn, and the console tells you so.

Land where nobody has been costs almost no time or space. [Compared with other maps](comparison.md) shows how much a city takes. After a stop, a restart or `/prettymap pause`, drawing continues where it was.

An area of 196,608 x 98,304 blocks, one third land and the rest sea like on Earth, needs:

- About 160 MB of memory. If it were all land, we estimate 300 MB, or 1,000 bytes for each 256 x 256 blocks.
- About 20 s of processor time at each start before the map opens.

These figures come from generated test data.

A long, narrow area needs more memory, because the server and each open page keep rough heights for a square as wide as the longer side: 20 MB for 200,000 blocks, 80 MB for 400,000 and 2 GB for 2 million.

If an area could need more than half of the server's memory, the map of that world does not open, and the console says why. If that world already has a map, it keeps its old area instead.

Versions before 0.1.6 ended every map 40,000 blocks from its middle, even with a larger `radius`. Such a map keeps its size after the update. To let it grow, run `/prettymap reload` twice within five minutes. The first time tells you how much larger it would become.

## As an app

Visitors can install the map as an app with its own icon and window: on an iPhone with Share and "Add to Home Screen", in Chrome and Edge with "Install", which needs [https](https.md). The app needs a connection.

The app is named after `title` in `page.yml`. For your own icon, save a square PNG, ideally 512 pixels wide, as `plugins/PrettyMap/settings/app-icon.png` and run `/prettymap reload`. Avoid transparent parts: an iPhone turns them black.

## Several worlds

List the worlds in `worlds.yml`. The page opens with the first one, and visitors switch worlds next to the search. The Nether is drawn without its roof.

An old file without a list still works, and its map stays as it is. If you change it to a list, put your existing world first.

To shrink or move the map of a world, change its `radius` or its middle and run `/prettymap reload`. It tells you how much drawn land is outside the new area. **A second reload within five minutes deletes that land from the map.** The world itself is never touched. If you make the map larger again, that land is drawn again.

## As a globe

A world can curve into a ball when visitors zoom far out, with its names, lines, areas and players on it. While the whole ball is in view, it only spins, with north at the top. Closer up, visitors can move, tilt and turn it freely. Up close the map is flat.

It is off by default. Set `globe` for a world in `worlds.yml`:

- `part` puts the land on one side of the ball, with sea all around. This suits any world.
- `whole` wraps the map around the whole ball, west to east and pole to pole. This is for maps of the whole Earth or another planet. Set `radius` and `radius-z` too, which make the map a rectangle. It should be twice as wide as it is long.

```yaml
worlds:
  - world: earth
    title: Earth
    middle-x: 0
    middle-z: 0
    radius: 16000
    radius-z: 8000
    globe: whole
```

With `whole`, a round patch in the colour of its surroundings covers each pole. It hides what is built there until you zoom in.

Visitors can turn the globe off under "Map look", the upper button on the right. Their browser remembers it.

## Free flight

With "Free flight" under "Map look", visitors fly the camera itself: into houses, under bridges and airships, through walls, and looking in any direction, including up. In 2D and 3D it stays above roofs and trees.

| | |
|---|---|
| W, A, S, D or the arrows | Fly forwards, backwards and sideways, always level |
| Space and Shift | Up and down |
| Drag with the mouse | Look around |
| Wheel, + and − | Forwards and backwards. The wheel goes towards the pointer, the keys towards the middle of the picture |
| One finger | Look around |
| Two fingers | Spread or pinch: forwards and backwards. Move together: sideways, up and down |

Flight is slow near the ground and fast high up. It ends 1000 blocks outside the world and a little below the ground. Rooms and halls that no daylight reaches are not on the map, so you can see through the walls there.

"Leave flight" at the top, or 2D and 3D, go back to the land you are looking at. A search, typed coordinates and following a player also end free flight. Links copied in free flight open the same view.

- To open a world in free flight, set `start.view: free-flight` in `worlds.yml`.
- To remove the button, set `hide: [free-flight]` in `page.yml`. Links made in free flight then open in 3D.
- There is no free flight with `only-flat: true` or `steepest`, or in worlds with `nearest`.

## Only from above

With `only-flat: true` in `page.yml`, nobody can tilt or turn the map, and the 2D and 3D buttons are gone.

## Search

Visitors can search for:

- players
- markers by name, in all layers of the open world, including layers that are turned off
- coordinates, such as `120 -40` or, as the map copies them, `2814 ~ 4152`

From three letters on, the search also finds icons by their details, such as a town by its mayor.

## What the panel tells

Click a marker, a player or bare ground to see its details in the panel. For bare ground, the panel shows the height.

- "Look closer" flies there.
- "Copy link" copies a link that opens the same details.
- A click on the coordinates copies them as `2814 ~ 4152`, ready for commands such as `/tp`. To copy only the numbers, set `copy-coordinates-as: '{x} {z}'` in `page.yml`.
- A click on a command in a marker's text copies the command.
- The arrow, Escape and the browser's back button go back.

"List what is in view" lists the markers and players in the picture by kind, with their distance from the middle in blocks. Hover over one to mark it on the map.

The bottom right shows the coordinates under the mouse (x, height, z) and the time in the world. A day there lasts 20 minutes and starts at 06:00. Right-click to copy the coordinates of a place without opening the panel. On a phone the panel is at the bottom and can be pulled up, and the coordinates and clock are left out.

## Measuring

Press "Measure" under "Map look". Or click bare ground and press "Measure" next to "Copy link" to start from there.

- Click or tap the map to add a point. Click the first point to close the line.
- With the keyboard, move the map and press Enter to add a point in the middle.
- Escape ends measuring. The points are kept until you press Clear, switch worlds, or press "Measure" on another place.

The panel shows the length, the height difference between the ends (or the area, if the line is closed), the steepest slope, and the height of the ground along the line.

Heights are not exact. There is one for each 8 x 8 blocks, in steps of 2 blocks. In a test on one world, 9 of 10 places with grass or a road were within 5 blocks. Steep rock was often 10 blocks off, and sometimes 30. Slopes are measured over 16 blocks. Lines longer than 16,000 blocks show no slope and no heights along the way. On a map of a whole planet, a line never crosses the west or east edge, so it can go the long way round.

## Night, heights and the sea

These are all under "Map look", the upper button on the right.

- **Day**, **Night** and **World time** set how light the map is.
  - Night makes the world dark, with lamplight on streets and walls. Up close, lamps also light the space under roofs and bridges, and windows glow if a lamp shines behind them.
  - World time follows the time in the game, including when players sleep or somebody sets the time. The sun and the shadows do not move.
  - `time-of-day` in `page.yml` sets how the map opens: `day` (the default), `night` or `world`.
  - New lamps take some minutes to show, until the server has saved the land around them.
  - The Nether and the End have no night. To turn it off everywhere, set `night: false` in `server.yml`.
  - On a map with `globe: whole`, near the line where west and east meet, lamps only shine on your side, and pictures below links end at that line.
- **Height colours** go from violet for low land through green to yellow for high land. The sea keeps its own colour.
- **Contour lines** are drawn at every 5 blocks of height, also around buildings, and at every 10, 20 or more as you zoom out. `contour-step` in [`page.yml`](settings.md#pageyml) changes the step.
- **Grid of in-game maps** shows the edges of the maps that players hold, in yellow, which helps with map art. Each square is 128 x 128 blocks, like a new map, and 0, 0 is in the middle of one. From far away only every second line shows, then every fourth. Those are the edges of larger maps.
- **Sea level** has a slider that raises the sea by up to 100 blocks and shows what would be under water. Deeper water is darker. It shows all land below that height, even behind a dam, and not how water would really flow.

Up close, heights are exact to the block. They get rougher from far away, and more so on the globe. The Nether and the End have no sea to raise. Grid lines are drawn over whatever is on top, including roofs, trees and the sea.

## Players

Players only show with the [module](modules.md) `prettymap-players`.

- **Near the camera** they are little people with their own skins, who walk through the streets and disappear behind houses and trees. They sneak, swim, crawl, sleep, fly and glide as in the game, and their name is above them.
- **Farther away**, from straight above, and when something is in front of them, they are faces on pins, with their name on hover. In a crowd not all pins fit. Zoom in or use the list.
- **Riding:** the map draws horses, donkeys, mules, camels, llamas, pigs, striders, happy ghasts, boats, minecarts and cushions, with their saddle, harness, armour, carpet or chests. It leaves them out if one of the riders is hidden or shown only as a pin.
- **Never on the map:** spectators, players hidden by a vanish plugin, players who used `/prettymap hide`, and players whose permission `prettymap.shown` is `false`.
- **Invisible players** are hidden unless you change that in the settings.

[The settings](settings.md#players) control how much the map shows of players by default and at most. They can also hide players in certain worlds, sneaking players or those underground.

The panel lists who is on the map. Click a player there or on the map to follow them. "Following" and their name then show at the top. Press the cross to stop. Moving the map also stops it, and "Follow again" resumes. While following, the camera also goes under things that float above the player, and only moves up when something other than the player's own roof hides them.

Visitors can turn players off in the panel. A player they follow stays visible.

Your server downloads each skin once from `crafthead.net`, or from the website in `skins-from`, and keeps it in `plugins/PrettyMap/generated/players/faces/`. Visitors' browsers only contact your server. With `faces: false` in the module's settings, all players are plain grey people and white pins.

## Finding the map

Once the map has a link, `/map` gives it to everybody. The link is also in the game's pause menu for players who join after that. `game-menu` in `server.yml` renames or removes that entry.

A link in a chat such as Discord shows the `title` from `page.yml` and a picture of [the place](#links-to-a-place). To use your own picture for links to the whole map, save it as `preview.png` in `plugins/PrettyMap/settings/`. This needs `link` in `web.yml`. The browser tab shows your server's `server-icon.png`.

## Commands

| Command | What it does | Permission |
| --- | --- | --- |
| `/prettymap` | Gives a link to the map | `prettymap.use` |
| `/prettymap here` | Gives a link to where you stand. Only you see it | `prettymap.here` |
| `/prettymap accept` | Agrees to the download of Minecraft's textures and starts the map. Also tries again after a failed start | `prettymap.admin` |
| `/prettymap link <address>` | Sets the address that players get | `prettymap.admin` |
| `/prettymap status` | Shows how much of each world is drawn and about how long the rest takes, the port and link, how many pages are open, whether somebody from outside has opened the map, which modules run, and how much disk space the map takes. Admins also see which settings files wait for a reload | `prettymap.moderate` |
| `/prettymap redraw` | Draws everything again. The old map stays visible meanwhile | `prettymap.moderate` |
| `/prettymap pause` | Stops drawing, even after a restart. The map stays open | `prettymap.moderate` |
| `/prettymap resume` | Continues drawing, including what was built during the pause | `prettymap.moderate` |
| `/prettymap layers` | Lists the ids and names of all layers | `prettymap.moderate` |
| `/prettymap page <file>` | Copies a file of the page for you to [change](own-page.md#changing-a-file-of-the-page). Without a file, lists which files of yours the page uses | `prettymap.admin` |
| `/prettymap reload` | Reads all [settings](settings.md) again. Open pages update too | `prettymap.admin` |
| `/prettymap hide` | Hides you from the map, even after a restart. Needs the players module | `prettymap.hide` |
| `/prettymap show` | Shows you on the map, including when you fly, glide or ride. This is the default, unless the module's settings say otherwise. If they allow less, the command tells you. Needs the players module | `prettymap.hide` |
| `/prettymap show pin` | Shows you only as a pin with your face and name. It does not show your height, where you look, or whether you fly, glide or ride. Needs the players module | `prettymap.hide` |

`/map` is the same as `/prettymap`. Change or add names with `aliases` in `server.yml`.

`accept`, `link` and `pause` are saved in `plugins/PrettyMap/settings/by-command.properties`. Commands never change your own files. A `link` in `web.yml` overrides the one set by command.

Everybody has `prettymap.use`, `prettymap.here` and `prettymap.hide`. Operators have `prettymap.moderate` and `prettymap.admin`, which includes `moderate`, `use` and `here`. Without operators, use your permissions plugin, such as `/lp group admin permission set prettymap.admin true` in LuckPerms. The console can use everything except `here`, `hide` and `show`.

## Your own resource packs

List your packs under `resource-packs` in `server.yml`. After changing a pack, run `/prettymap reload`. For Nexo, use the [module](modules.md) `prettymap-nexo`, which picks up pack changes by itself. Check that you are allowed to show a pack's textures on a website.
