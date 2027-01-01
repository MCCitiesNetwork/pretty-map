# Using PrettyMap

## How the map opens

In `plugins/PrettyMap/settings/worlds.yml` each world can have a `start`: the place in the middle, how many blocks the window shows, and whether the view is flat, angled, 3D, which looks along the streets, or [free flight](#free-flight). Without it the whole world is shown from above, or what is there of a new one. `icon-names` in `page.yml` says whether the names of icons always show, or only under the mouse, and `icon-names-side` on which side of the icon. A theme, your own colours, a link to your website and more are in [Settings](settings.md#pageyml).

## Links to a place

The address in the browser follows the map: `?at=2989,2893,350,48,30` is x, z, the distance of the camera, how far it is tilted and which way it is turned. For a world other than the first, its name comes before that: `?at=world_nether/120,-40,350`. In [free flight](#free-flight) x and z are where the camera itself is, and a sixth number is its height. Copy the address to show somebody the place, or press "Copy link" about anything that was clicked: such a link also opens what the panel says about it. Older links with a `#` still work.

Discord and other chats show a picture of the place from above below such a link. The plugin draws it when a chat asks for it, from the files of the map, and never saves it: it stays in memory for a minute. The game comes first: a thread that gives way to all others draws at most 20 a minute, one at a time, and none while a tick takes more than 45 ms, or what `pause-above-mspt` in `server.yml` says. A chat then shows the link without a picture. Links with a `#` only show the whole map, as servers do not hear what comes after it.

For the pictures, set `link` in `web.yml` to the address of the map, which chats have to be able to open without logging in, and run `/prettymap reload`. With `link-previews: false` there are none.

## Large worlds

A map can reach up to a million blocks from its middle, if the server has the memory for that: say so with `radius` and `radius-z` in `worlds.yml`. A new map begins with all within the border of the world. When the border is over 40,000 blocks away, the map begins with 3,000 blocks around the spawn, and the console says so and where to change it.

Land where nobody has been costs next to no time and no space. What is there takes about as much space as its [pictures need](comparison.md), and drawing goes on where it was after a stop, a restart or `/prettymap pause`.

Measured for an area of 196,608 x 98,304 blocks, of which a third is land and the rest sea, as on the Earth:

- About 160 MB of memory, added up from its parts. Were all of it land, it would be about 300 MB by our estimate, or 1,000 bytes for each 256 x 256 blocks. When an area could need more than half of the memory that the server has, the map of that world stays away and the console says why.
- About 20 s of processor time at each start before the map opens.
- While nothing is left to draw, the list of what was drawn is written at most every 25 minutes instead of every 5. What changes still shows within seconds, and nothing is lost when the server is killed.

A long and narrow area takes more than its land, as the server and each open page keep rough heights for a square on its longer side: 20 MB for 200,000 blocks, 80 MB for 400,000 and 2 GB for 2 million.

Versions before 0.1.6 ended every map 40,000 blocks from its middle, also when `radius` was larger, and told nobody. Such a map stays as it is after the update. The console says how much more it would become, and `/prettymap reload`, twice within five minutes, lets it grow.
When `radius` needs more memory than there is, the map stays as it was drawn as well.

That comes from made-up notes and heights, and from a server with a map of this size, where only some places had land. We have not drawn all of such a world yet.

## As an app

People can install the map as an app, with its own icon and window: on an iPhone with Share and "Add to Home Screen", in Chrome and Edge with "Install". Chrome and Edge offer that only over [https](https.md). The map still needs a connection.

The app has the name in `title` of `page.yml`. For your own icon, put a square PNG file, best 512 pixels wide, into `plugins/PrettyMap/settings/app-icon.png` and run `/prettymap reload`. Use one without transparent parts, as an iPhone makes them black.

## Several worlds

`worlds.yml` lists what is on the map. The name of the open world then stands beside the search, with the others behind it. The page opens with the first one. The Nether is drawn without its roof.

A file from before there was a list still works, and its map stays as it is. When you change to the list, put the world you already have first.

Give a world a smaller `radius` or another middle and run `/prettymap reload`. It says how much drawn land lies outside then, and with a second reload the map deletes that, a little at a time while there is nothing to draw. This never touches the world itself. If you make the map larger again, it draws that land anew.

## As a globe

A world can curve into a ball when somebody zooms far out, with everything on it: names, lines, areas and players. While all of the ball is in view it only spins, with north on top. Closer up one can move, tilt and turn it freely, and up close it is as flat as ever. It is off until you set `globe` for a world in `worlds.yml`:

- `part` puts the land on one side of the ball, with sea all around. This suits any world.
- `whole` wraps the map right around the ball, west to east and pole to pole. This is for maps of the whole Earth or another planet. Give those `radius` and `radius-z`, which make the map a rectangle, best twice as wide as long.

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

With `whole`, everything runs together in one point at the top and bottom of the ball. A round patch in the colour of the land or sea around it covers that, and hides what is built there until one zooms in.

Visitors who prefer a flat map can switch the globe off under "Map look", the upper button at the right. Their browser remembers it.

## Free flight

In 2D and 3D the camera looks at a place on the land and stays above roofs and trees. "Free flight" under "Map look" lets go of that: people fly the camera itself, into houses, under bridges and airships, and look in any direction, also up. Nothing stands in the way, as it goes through walls.

| | |
|---|---|
| W, A, S, D or the arrows | Fly ahead, back and to the sides, always level |
| Space and Shift | Up and down |
| Drag with the mouse | Look around |
| Wheel, + and − | Ahead and back: with the wheel towards the pointer, otherwise the middle of the picture |
| One finger | Look around |
| Two fingers | Apart and together: ahead and back. Moved together: sideways, up and down |

Close to the ground it goes slowly, and high up fast. It ends 1000 blocks beside the world and a little below the ground. Rooms and halls that no daylight reaches are not on the map, so there one sees through the walls.

"Leave flight" at the top, 2D and 3D bring people back to the land they look at. A search, typed coordinates and following a player end free flight as well. A link made in it opens the very same picture.

With `start.view: free-flight` in `worlds.yml` a world opens that way. `hide: [free-flight]` in `page.yml` takes the button away, and links made in free flight then open in 3D. There is no free flight with `only-flat: true` either, nor in a world with `nearest` or where `steepest` is set, as it would lead past those limits.

## Only from above

With `only-flat: true` in `page.yml` nobody can tilt or turn the map, and its buttons for 2D and 3D are gone.

## Search

People can search for players, for the names of markers in all layers of the open world, also in those that are switched off, and for coordinates such as `120 -40`. From three letters on they also find icons by what the panel says about them, such as a town by its mayor. Coordinates can also be pasted as the map copies them, `2814 ~ 4152`.

## What the panel tells

A click on anything opens what the map knows about it, in place of what the panel shows otherwise: markers and players, and also bare ground, with its height. "Look closer" flies there, "Copy link" copies a link that opens the same again, and a click on the coordinates copies them as `2814 ~ 4152`, which can be pasted into commands such as `/tp`. With `copy-coordinates-as: '{x} {z}'` in `page.yml` it is the numbers alone. Commands in the text of a marker are copied by a click as well. The arrow, Escape and the browser's own way back lead out of it.

"List what is in view" lists the markers and players in the picture by kind, with how many blocks each is from the middle. Below the mouse each one is marked on the map.

At the bottom right stand the coordinates under the mouse, x, height and z, and the time in the world: a day there lasts 20 minutes, and begins at 06:00. A right-click offers the coordinates of a place without opening the panel. On a phone the panel is at the bottom and can be pulled up, and there is no room for the coordinates and the clock.

## Measuring

"Measure" under "Map look" starts it, or beside "Copy link" after a click on bare ground, with that place as the first point. Each click or tap on the map adds a point, and a click on the first point closes the line. The panel shows how long the line is, the height difference between its ends or the area it goes around, the steepest slope, and how high the ground is along it. With the keyboard, move the map and press Enter for a point in the middle. Escape ends it; the points are still there when it is opened again, until Clear, another world, or "Measure" on another place.

Heights are not exact: the map knows one for each 8 x 8 blocks, in steps of 2 blocks. In a test on one world the height was within 5 blocks for 9 of 10 places with grass or a road, but on steep rock it was often 10 blocks off, and sometimes 30. Slopes are measured over 16 blocks. A line longer than 16,000 blocks shows no slope and no heights along the way. On a map of a whole planet a line never crosses the edge in the west or east, so it can go the long way round.

## Night, heights and the sea

"Map look", the upper button at the right, has what paints over the map.

- **Day**, **Night** and **World time** say how light the map is. Night makes the world dark, with the light of its lamps on streets and walls. With World time it gets dark and light again as in the game, also when players sleep or somebody sets the time; the sun and the shadows stay where they are. Maps open by day, or as `time-of-day` in `page.yml` says: `day`, `night` or `world`. Up close lamps also light what lies under roofs and bridges, and windows glow where a lamp shines behind them. New lamps show once the server has saved the land around them, which takes some minutes. The Nether and the End have no night, and with `night: false` in `server.yml` no world has one. On a map with `globe: whole`, close to the line where west and east meet, lamps shine only on the side you are on, and pictures of links end there.
- **Height colours** go from violet for low land over green to yellow for what is high. The sea keeps its own colour.
- **Contour lines** run at every 5 blocks of height, also around buildings, and at every 10, 20 or more the farther away you are. `contour-step` in [`page.yml`](settings.md#pageyml) sets another step.
- **Grid of in-game maps** shows in yellow where the maps that players hold in the game begin and end, which helps with map art. Each square is 128 x 128 blocks, what a new map shows, and 0, 0 is in the middle of one. From far away only every second line is left, then every fourth: those are the borders of larger maps.
- **Sea level** has a slider that raises the sea by up to 100 blocks and shows what would be under water: the deeper, the darker. It says which land lies lower than that, also behind a dam, and not how water would flow there.

Close up heights are exact to the block. From far away the map is drawn in cells of several blocks, which count as high as their top, and on the globe heights are rougher still. The Nether and the End have no sea to raise. The lines of the grid run over whatever is on top, also over roofs, trees and the sea.

## Players

With the module players, players are on the map of the world they are in. Near the camera they are little people with their own skin, who walk through the streets and disappear behind houses and trees. Who sneaks stoops, who swims, crawls or sleeps lies flat, who flies leans forward, who glides lies in the air with wings, and who rides sits on their horse, donkey, mule, camel, llama, pig, strider or happy ghast, in their boat or minecart, or on their cushion, with the saddle, harness, armour, carpet or chests that it has. None of these is drawn while somebody sits on it whom the map does not show, or only as a pin. Farther away, from straight above, and where something stands before them, each is a face on a pin. Close up everybody has their name, and otherwise it shows under the mouse. Where many stand in one spot, not all pins have room: come closer, or use the list. Spectators, invisible players, players hidden by a vanish plugin and those who used `/prettymap hide` are not on the map. Without the module nobody is.

[Its settings](settings.md#players) say how much the map shows of players at first and at most, and can leave out worlds, sneaking players or those underground, or show invisible ones. Whoever has the permission `prettymap.shown` set to `false` never shows.

The panel shows who is on the map. A click on somebody there or on the map follows them, and "Following" and their name stand at the top until the cross beside it is pressed. Whoever moves the map meanwhile lets go, and "Follow again" goes back. People can switch the players off for themselves in the panel. A player they follow stays on the map. While somebody is followed, the camera also goes under what floats above them. It goes up only when something other than their own roof hides them.

For this your server gets the skins of players on the map from `crafthead.net`, or from the website in `skins-from`, once for each skin, and keeps them in `plugins/PrettyMap/generated/players/faces/`. The browsers of visitors only ever ask your server. With `faces: false` in the module's settings all look the same: plain grey people and white pins.

## Finding the map

Once the map has a link, `/map` gives it to everybody. It also stands in the game's pause menu, for players who join from then on. `game-menu` in `server.yml` gives it another name there, or takes it out.

A link in a chat such as Discord shows the `title` of `page.yml` and a picture of [the place](#links-to-a-place). Put a picture named `preview.png` into `plugins/PrettyMap/settings/`, and links to the whole map show that instead. The browser's tab has the `server-icon.png` of your server.

## Commands

| Command | What it does | Permission |
| --- | --- | --- |
| `/prettymap` | Gives a link to the map | `prettymap.use` |
| `/prettymap here` | Gives a link to the place where you stand. Only you see it | `prettymap.here` |
| `/prettymap accept` | Agrees to the download of Minecraft's textures and starts the map; tries again when that went wrong | `prettymap.admin` |
| `/prettymap link <address>` | Says where players can open the map | `prettymap.admin` |
| `/prettymap status` | Says how much is left to draw, how many pages are open, and whether somebody from outside could open the map. Admins also hear which settings wait for a reload | `prettymap.moderate` |
| `/prettymap redraw` | Draws everything again; the old map stays on show | `prettymap.moderate` |
| `/prettymap pause` | Stops drawing, also after a restart. The map stays open | `prettymap.moderate` |
| `/prettymap resume` | Goes on, and draws what was built meanwhile | `prettymap.moderate` |
| `/prettymap layers` | Lists the ids and names of all layers | `prettymap.moderate` |
| `/prettymap page <file>` | Copies a file of the page for you to [change](own-page.md#changing-a-file-of-the-page). Without a file it says which ones of yours the page has | `prettymap.admin` |
| `/prettymap reload` | Reads all [settings](settings.md) again, also for pages that are open | `prettymap.admin` |
| `/prettymap hide` | Takes you off the map, also after a restart. Needs the module players | `prettymap.hide` |
| `/prettymap show` | Shows you on the map, also when you fly, glide or ride. This is how everybody begins, unless the module's settings say otherwise. When they allow less, the answer says so. Needs the module players | `prettymap.hide` |
| `/prettymap show pin` | Shows you only as a pin with your face and name, not your height, which way you look or whether you fly, glide or ride. Needs the module players | `prettymap.hide` |

`/map` does the same as `/prettymap`. `aliases` in `server.yml` changes that name or adds more.

What you choose with `accept`, `link` and `pause` is kept in `plugins/PrettyMap/settings/by-command.properties`. Your own files are never changed, and a link in `web.yml` counts more.

Everybody has `prettymap.use`, `prettymap.here` and `prettymap.hide`. Operators have `prettymap.moderate` and `prettymap.admin`, which includes `moderate`, `use` and `here`. Without operators, give it with your permissions plugin, such as `/lp group admin permission set prettymap.admin true` in LuckPerms. The console may use every command except `here`, `hide` and `show`.

## Your own resource packs

`resource-packs` in `server.yml` takes your own packs, and `/prettymap reload` shows what is new in them. For Nexo, take the [module](modules.md) `prettymap-nexo`, which follows its pack by itself. Check that you may show their textures on a website.
