# Markers

Markers are points, lines and areas on the map. They are grouped in layers, which visitors can turn on and off. The browser remembers their choice. Click a marker to see its name and details. Click the same place again for the next marker there.

## Without a plugin

Edit `plugins/PrettyMap/settings/markers.yml` and run `/prettymap reload`. The file has an example of every kind of marker. Open pages update at once. If a marker has a mistake, only that marker is left out, and the command tells you which one.

Your own icons are PNG files in `plugins/PrettyMap/settings/icons/`. `icons/house.png` is the icon `house`. The page draws icons 36 pixels high, so a height of 108 looks sharp on every screen. Pictures up to 32 pixels high are treated as pixel art and keep their hard edges.

## From a plugin

Compile against the small API jar:

```kotlin
repositories {
    maven("https://maven.minecraftcitiesnetwork.com/releases")
}

dependencies {
    compileOnly("com.minecraftcitiesnetwork:prettymap-api:0.1.3")
}
```

`heights` needs version 0.1.5 or newer, and `setNamesShown` needs 0.2.0.

`./gradlew apiJar` builds the same jar. Your plugin must load after PrettyMap. In `paper-plugin.yml`:

```yaml
dependencies:
  server:
    PrettyMap:
      load: BEFORE
      required: false
      join-classpath: true
```

or in `plugin.yml`: `softdepend: [PrettyMap]`. Then:

```java
@Override
public void onEnable() {
    if (getServer().getPluginManager().getPlugin("PrettyMap") == null) {
        return;
    }
    PrettyMapApi map = getServer().getServicesManager().load(PrettyMapApi.class);
    MarkerLayer plots = map.layer(this, "plots", "Plots");
    plots.put(world, "plot-7", Marker.box(100, 60, 200, 131, 90, 231)
            .label("Plot 7")
            .detail("**Owner:** " + Marker.plain(ownerName) + "\nPrice: 2500")
            .colour(0x2B8A3E)
            .distance(0, 1500)
            .build());
}
```

- Every method works from any thread and returns at once.
- Changes reach open pages within about a second. Only differences are sent, so you can call `replaceAll` with thousands of markers.
- When your plugin is disabled, its layers and icons are removed.
- Markers are not saved. Add them again each time your plugin starts.
- The API also has [the height of the land](api.md#heights-for-plugins).

`platforms/paper/plugin/src/sample` has a plugin that tries out everything (`./gradlew sampleJar`).

| You want | Use |
| --- | --- |
| A shop or station | `Marker.point`, with an icon |
| The name of a town | `Marker.point(...).icon("none").size(1.8)`, with a high `importance`, and `distance(700, 1e9)` to hide it close up |
| A railway | `Marker.line` |
| A plot from the bottom of the world to the sky | `Marker.ground`, which is painted onto everything that stands there, with a `hole` for each gap |
| A room, a flat or a floor | `Marker.box`, or `Marker.area` with a lower and an upper height |
| A room or a roof with gaps | `Marker.area`, with a `hole` for each gap |
| An area around a place | `Marker.circle` |

For a border or an outline, use `Marker.ground` with `fill(colour, 0)`. Clicks inside it then go to whatever is there.

`Marker.area` with one height is flat and does not follow hills. `Marker.ground` covers cliffs, roofs and trees as well. Lines behind a building show through faintly, except those of `Marker.ground`. Icons and names are drawn on top of everything.

An area can have 10,000 corners, including those of its holes. A line can have 10,000 points.

## Text

Names are plain text. Details can have simple formatting:

| You write | It shows |
| --- | --- |
| `**bold**` | bold |
| `*slanted*` | italic |
| `[text](https://example.com)` | a link, `http` and `https` only |
| a line break | a line break |
| `\*` | the character after the backslash as it is |

Pass player names and other text from players through `Marker.plain`, so that it is not formatted.

BlueMap, dynmap, squaremap and Pl3xMap let plugins send HTML. PrettyMap does not. If one plugin forgot to clean a player's text, that player could run scripts in the browser of everybody who opens the map. If you are moving from one of those maps, convert your HTML to the formatting above. Pictures and tables in details are not possible.

The name of an icon shows on hover or always, depending on `icon-names` in `page.yml`. Names without an icon always show. `layer.setNamesShown(true)` always shows the names in that layer, where there is room.

Not supported: details on hover, dashed lines, and one marker with several separate areas. For the last one, use one marker per area with the same label.
