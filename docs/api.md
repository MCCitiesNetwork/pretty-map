# API

Two ways to use what the map knows: from another plugin on the same server, or over the web from any website or program.

## Heights for plugins

[Markers](markers.md#from-a-plugin) says how to compile against the API and get `PrettyMapApi`. Then:

```java
map.heights(world, 120, -40).ifPresent(heights ->
        getLogger().info("Ground at " + heights.ground() + ", roof at " + heights.roof()));
```

- It needs `prettymap-api` 0.1.5 or newer.
- It works from any thread, loads no chunks and reads nothing from the disk, so you may ask thousands of times in one tick.
- The answer is empty when the world is not on the map, or nothing is drawn at that place, or not yet.

[How exact heights are](#how-exact-heights-are) holds for plugins as well. `/markersample heights 120 -40` of the sample plugin in `src/sample` tries it out.

## Web API

It is off at first. Set `web-api: true` in `web.yml` and run `/prettymap reload`. With `false` all of these addresses answer 404 and cost nothing. `api-hide` in `web.yml` does the same for only some of them: `players`, `markers`, `heights` or `worlds`.

Anybody who can open the map can then use it, from any website. It tells nothing that the page does not tell as well, but it makes it easier to collect, such as where players are.

All answers are JSON. `world` is the `id` of a world. Without it you get the first one. Put the address of your map before each path.

| Address | What it gives |
| --- | --- |
| `/api/v1/worlds` | The worlds on the map |
| `/api/v1/height?x=120&z=-40` | The height of one place |
| `/api/v1/heights/line?from=0,0&to=800,300&points=5` | Heights along a line, 2 to 512 points |
| `/api/v1/heights/area?west=0&north=0&size=16` | Heights in a square, up to 512 blocks wide |
| `/api/v1/markers` | The markers of a world, or of one layer |
| `/api/v1/players` | The players in a world. Needs the module players |

### Worlds

`/api/v1/worlds`

```json
{"worlds":[{"id":"overworld","name":"Overworld","kind":"land","middle":[0,0],"radius":3000,"sea":63}]}
```

`kind` is `land`, `roofed` as the Nether, or `floating` as the End. The map is round, with this `middle` (x, z) and `radius`. One with corners also has `half`: how far it reaches from the middle to the east and to the south. `radius` is the larger of both then.

### Heights

`/api/v1/height?world=overworld&x=120&z=-40`

```json
{"world":"overworld","x":120,"z":-40,"ground":64,"roof":86}
```

`/api/v1/heights/line?from=0,0&to=800,300&points=5`

```json
{"world":"overworld","from":[0,0],"to":[800,300],"ground":[64,64,66,70,null],"roof":[64,86,66,92,null]}
```

The points lie evenly between `from` and `to`, and both ends are among them.

`/api/v1/heights/area?west=0&north=0&size=16`

```json
{"world":"overworld","west":0,"north":0,"step":8,"columns":2,"rows":2,"ground":[64,64,64,66],"roof":[64,86,64,66]}
```

One number for each 8 x 8 blocks, from west to east, and row by row to the south. `west` and `north` go down to a multiple of 8, so there can be one more column and row than you expect. Ask for several squares to get a larger one.

`null` stands for places where nothing is drawn.

#### How exact heights are

They are what the map shows from afar:

- There is one height for each 8 x 8 blocks, rounded down to steps of 2 blocks. Single masts and small gaps do not count.
- A height is where somebody would stand: 64 when the highest block is at 63.
- `roof` is the highest thing there: a roof, a treetop, water, or the ground itself.
- `ground` is what lies near the lowest in the 72 x 72 blocks around the place. That leaves out houses and trees, but on a slope it is lower than the place itself. In the middle of a dense block of houses it can be a roof.
- In the Nether both are below its roof.

### Markers

`/api/v1/markers?world=overworld`

```json
{"world":"overworld","layers":[
  {"id":":shops","name":"Shops","order":1,"shown":true,"count":1,"markers":[
    {"id":"bakery","point":[120,66,-40],"label":"Bakery","colour":14037612}]},
  {"id":"realty:plots","name":"Plots","order":2,"shown":false,"count":900}]}
```

The `id` of a layer begins with the plugin that made it, and with nothing for those of `markers.yml`. `shown` says whether people see the layer at first. A layer that they do not see at first and that has more than 100 markers comes without `markers`. Ask for it alone, with its `id`: `/api/v1/markers?layer=realty:plots`. [The files of a map](map-format.md#markers) explains what a marker can have.

### Players

`/api/v1/players?world=overworld`

```json
{"world":"overworld","players":[
  {"id":"00000000-0000-0000-0000-000000000001","name":"Ann","x":120.5,"y":64.0,"z":-39.5,"turn":270,"doing":"on-foot","face":"data/parts/players/0a1b2c.png"}]}
```

- `turn` is which way they look in degrees, as in the game: 0 is south and 90 is west.
- `doing` is `on-foot`, `flying`, `gliding` or `riding`.
- `pose` says how somebody is on foot who does not just stand or walk: `sneaking`, `swimming`, `crawling` or `sleeping`.
- `feet` is the way from the pillow to the feet of who sleeps in a bed, in degrees like `turn`, which still says where they look.
- `mount` is what they ride: `happy-ghast`, `horse`, `donkey`, `mule`, `skeleton-horse`, `zombie-horse`, `camel`, `llama`, `pig`, `strider`, `boat`, `raft`, `minecart` or `cushion`. More may come. It is missing for anything the map does not draw, with `mounts: false` in the settings, and while somebody sits on it too whom the map does not show, or only as a pin.
- `face` is a picture, at this path below the address of the map. It is missing while there is none.
- Whoever the map shows only as a pin, by their own choice or by [the settings](settings.md#players), has no `turn` and no `doing`, and `y` is the height of the ground there.
- Whoever the map does not show is not in the list: who used `/prettymap hide`, spectators, vanished players, invisible ones unless the settings show them, and those whom the settings hide.

The server looks for players only while somebody asks, once a second or as often as [`every`](settings.md#players) says, so an answer can take a second.

### Limits and errors

- One visitor can ask 100 times in 10 seconds, or as `api-questions` in `web.yml` says. After that the answer is 429, and `Retry-After` says how many seconds to wait. Whoever has IPv6 counts by the first half of their address.
- Whoever asks the same within a second gets the same answer.
- Every error says what is wrong, except for one 503 below: `{"error":"points has to be a whole number from 2 to 512."}`

| Status | What it means |
| --- | --- |
| 400 | Something in the address is missing, wrong or too large |
| 404 | There is no such address, world or layer, or it is switched off |
| 429 | You ask too often |
| 503 | The server is too busy, for example to look for players. `Retry-After` may say how many seconds to wait. Whoever has not taken their earlier answers yet gets a 503 without any JSON |

**Behind a web server** such as Caddy or nginx, the map finds the visitor in `X-Forwarded-For`. It only believes that from the same computer, a private network, or the `trusted-proxies` in `web.yml`. It reads the addresses from the last one back, and the first that is none of these is the visitor. All that comes through one web server can ask 30 times as often as one visitor, so usually 3000 times in 10 seconds. Caddy sends the header by itself. nginx needs the line in [https.md](https.md#nginx), or all visitors only have those 3000 together.

**With Cloudflare in front and nothing else**, visitors who come through the same machine of Cloudflare share the 100, unless `trusted-proxies` has [the addresses of Cloudflare](https.md#who-visits). Do not add `/api/` to the cache rule in [https.md](https.md#cloudflare): browsers could then keep old answers for hours, also of where players were.

### For modules

A module can answer `/api/v1/<name>` as well, where `<name>` is that of its `PagePart`. It calls `LiveFeed.answer` for each world. `PlayerAnswers` in the module players is an example that leaves the server alone until somebody asks.
