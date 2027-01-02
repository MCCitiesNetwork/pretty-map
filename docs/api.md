# API

Plugins on the same server can ask the map for heights. Websites and programs can use the web API.

## Heights for plugins

[Markers](markers.md#from-a-plugin) explains how to compile against the API and get `PrettyMapApi`. Then:

```java
map.heights(world, 120, -40).ifPresent(heights ->
        getLogger().info("Ground at " + heights.ground() + ", roof at " + heights.roof()));
```

- Needs `prettymap-api` 0.1.5 or newer.
- Works from any thread. It loads no chunks and reads nothing from disk, so you can call it thousands of times in one tick.
- The result is empty if the world is not on the map, or nothing has been drawn at that place.

[How exact heights are](#how-exact-heights-are) applies to plugins too. To try it, run `/markersample heights 120 -40` with the sample plugin in `src/sample`.

## Web API

The web API is off by default. To turn it on, set `web-api: true` in `web.yml` and run `/prettymap reload`. With `false`, all of its addresses return 404.

To leave out parts of it, list them under `api-hide` in `web.yml`: `players`, `markers`, `heights` or `worlds`.

Anybody who can open the map can use the API, from any website. It only contains what the page shows, but makes that easier to collect, such as where players are.

All responses are JSON. Put the address of your map in front of each path. `world` is the `id` of a world. Without it you get the first one.

| Address | What it returns |
| --- | --- |
| `/api/v1/worlds` | The worlds on the map |
| `/api/v1/height?x=120&z=-40` | The height at one place |
| `/api/v1/heights/line?from=0,0&to=800,300&points=5` | Heights along a line, 2 to 512 points |
| `/api/v1/heights/area?west=0&north=0&size=16` | Heights in a square, up to 512 blocks wide |
| `/api/v1/markers` | The markers of a world, or of one layer |
| `/api/v1/players` | The players in a world. Needs the players module |

### Worlds

`/api/v1/worlds`

```json
{"worlds":[{"id":"overworld","name":"Overworld","kind":"land","middle":[0,0],"radius":3000,"sea":63}]}
```

- `kind` is `land`, `roofed` (like the Nether) or `floating` (like the End).
- `middle` is x and z. The map is a circle with this `middle` and `radius`.
- A rectangular map also has `half`: how far it reaches from the middle to the east and to the south. `radius` is then the larger of the two.

### Heights

`/api/v1/height?world=overworld&x=120&z=-40`

```json
{"world":"overworld","x":120,"z":-40,"ground":64,"roof":86}
```

`/api/v1/heights/line?from=0,0&to=800,300&points=5`

```json
{"world":"overworld","from":[0,0],"to":[800,300],"ground":[64,64,66,70,null],"roof":[64,86,66,92,null]}
```

The points are evenly spaced and include both `from` and `to`.

`/api/v1/heights/area?west=0&north=0&size=16`

```json
{"world":"overworld","west":0,"north":0,"step":8,"columns":2,"rows":2,"ground":[64,64,64,66],"roof":[64,86,64,66]}
```

There is one number for each 8 x 8 blocks, west to east, then row by row to the south. `west` and `north` are rounded down to a multiple of 8, so you can get one more column and row than you expect. For a larger area, request several squares.

`null` means that nothing is drawn there.

#### How exact heights are

These are the heights that the map shows from far away:

- There is one height for each 8 x 8 blocks, rounded down to steps of 2 blocks. Single masts and small gaps do not count.
- A height is where a player would stand: 64 if the highest block is at 63.
- `roof` is the highest thing there: a roof, a treetop, water, or the ground itself.
- `ground` is close to the lowest point in the 72 x 72 blocks around the place. That leaves out houses and trees, but on a slope it is lower than the place itself. In the middle of a dense block of houses it can be a roof.
- In the Nether both are below its roof.

### Markers

`/api/v1/markers?world=overworld`

```json
{"world":"overworld","layers":[
  {"id":":shops","name":"Shops","order":1,"shown":true,"count":1,"markers":[
    {"id":"bakery","point":[120,66,-40],"label":"Bakery","colour":14037612}]},
  {"id":"realty:plots","name":"Plots","order":2,"shown":false,"count":900}]}
```

- The `id` of a layer starts with the plugin that made it. Layers from `markers.yml` have nothing before the colon.
- `shown` says whether the layer is visible at first.
- A layer that is hidden at first and has more than 100 markers comes without `markers`. Request it by its `id`: `/api/v1/markers?layer=realty:plots`.

[The files of a map](map-format.md#markers) lists everything a marker can have.

### Players

`/api/v1/players?world=overworld`

```json
{"world":"overworld","players":[
  {"id":"00000000-0000-0000-0000-000000000001","name":"Ann","x":120.5,"y":64.0,"z":-39.5,"turn":270,"doing":"on-foot","face":"data/parts/players/0a1b2c.png"}]}
```

- `turn` is the direction they look in, in degrees as in the game: 0 is south, 90 is west.
- `doing` is `on-foot`, `flying`, `gliding` or `riding`.
- `pose` is there only if a player on foot is not standing or walking: `sneaking`, `swimming`, `crawling` or `sleeping`.
- `feet` is for players asleep in a bed: the direction from the pillow to their feet, in degrees like `turn`. `turn` still says where they look.
- `mount` is what they ride: `happy-ghast`, `horse`, `donkey`, `mule`, `skeleton-horse`, `zombie-horse`, `camel`, `llama`, `pig`, `strider`, `boat`, `raft`, `minecart` or `cushion`. More can be added later. It is missing if the map does not draw that mount, with `mounts: false`, or if another rider is hidden or only a pin.
- `face` is the path of a picture, below the address of the map. It is missing if there is no picture.
- Players shown only as a pin, by their own choice or by [the settings](settings.md#players), have no `turn` and no `doing`. Their `y` is the height of the ground.
- Players who are not on the map are not in the list: those who used `/prettymap hide`, spectators, vanished players, invisible players unless the settings show them, and those hidden by the settings.

The server looks for players once a second, or as often as [`every`](settings.md#players) says, and only while somebody asks. So a response can take a second.

### Limits and errors

- Each visitor can send 100 requests in 10 seconds (`api-questions` in `web.yml`). After that the response is 429, and `Retry-After` says how many seconds to wait. IPv6 visitors are counted by the first half of their address.
- Identical requests within a second get the same response.
- Every error says what is wrong, except for one kind of 503 (see below): `{"error":"points has to be a whole number from 2 to 512."}`

| Status | What it means |
| --- | --- |
| 400 | Something in the address is missing, wrong or too large |
| 404 | There is no such address, world or layer, or it is turned off |
| 429 | Too many requests |
| 503 | The server is too busy, for example to look for players. `Retry-After` can say how many seconds to wait. If you have not finished reading earlier responses, you get a 503 without JSON |

**Behind a reverse proxy** such as Caddy or nginx, the map reads the visitor's address from `X-Forwarded-For`. It only trusts that header from the same computer, a private network, or the `trusted-proxies` in `web.yml`. It reads the addresses from last to first, and the first one that is not a trusted proxy is the visitor. All requests through one proxy together can be 30 times the limit of one visitor, by default 3000 in 10 seconds. Caddy sends the header by itself. nginx needs the line in [https.md](https.md#nginx). Without it, all visitors share those 3000.

**With only Cloudflare in front**, visitors who come through the same Cloudflare machine share the 100 requests, unless `trusted-proxies` has [Cloudflare's addresses](https.md#who-visits). Do not add `/api/` to the cache rule in [https.md](https.md#cloudflare): browsers could then keep old responses for hours, including where players were.

### For modules

A module can answer `/api/v1/<name>` too, where `<name>` is the name of its `PagePart`. It calls `LiveFeed.answer` for each world. For an example that does no work until somebody asks, see `PlayerAnswers` in the players module.
