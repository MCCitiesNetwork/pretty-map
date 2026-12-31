# Markers

Markers are points, lines and areas on the map. They lie in layers, which people switch on and off on the page. The
browser remembers what they chose. A click on a marker shows its name and details, and another click on the same place
shows the next one there.

## Without a plugin

Edit `plugins/PrettyMap/settings/markers.yml` and run `/prettymap reload`. The file has an example of every kind of marker. Open
pages change at once. A mistake leaves out only that marker, and the answer to the command says which one.

Your own icons are PNG files in `plugins/PrettyMap/settings/icons/`. `icons/house.png` is the icon `house`. The page draws them 36
pixels high, so 108 stays sharp on every screen. Pictures up to 32 pixels high are taken for pixel art and keep their hard edges.

## From a plugin

Compile against the small jar with only the API:

```kotlin
repositories {
    maven("https://maven.minecraftcitiesnetwork.com/releases")
}

dependencies {
    compileOnly("com.minecraftcitiesnetwork:prettymap-api:0.1.3")
}
```

`./gradlew apiJar` builds the same jar. Tell the server that your plugin comes after PrettyMap. In `paper-plugin.yml`:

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
- Changes reach open pages within about a second, and only what is different is sent. `replaceAll` with thousands of
  markers is fine: those that stayed the same are not sent.
- When your plugin is disabled, its layers and icons go away.
- The API also knows [how high the land is](api.md#heights-for-plugins).
- Markers are not saved. Add them again each time your plugin starts.

`src/sample` holds a plugin that tries out everything (`./gradlew sampleJar`).

| You want | Use |
| --- | --- |
| A shop or station | `Marker.point`, with an icon |
| The name of a town | `Marker.point(...).icon("none").size(1.8)`, with a high `importance`, and `distance(700, 1e9)` so that it goes when people come near |
| A railway | `Marker.line` |
| A plot from the bottom of the world to the sky | `Marker.ground`, which is painted onto all that stands there, with `hole` for each gap in it |
| A room, a flat or a floor | `Marker.box`, or `Marker.area` with a height from and to |
| A room or a roof with gaps | `Marker.area`, with `hole` for each of them |
| An area around a place | `Marker.circle` |

For a border or an outline alone, use `Marker.ground` with `fill(colour, 0)`. A click inside it then goes to what lies there.

`Marker.area` with one height is flat and does not follow hills. `Marker.ground` lies on cliffs, roofs and trees as well. Lines behind a building shine through faintly, but not those of `Marker.ground`. Icons and names lie over everything.

An area can have 10,000 corners, those of its holes included, and a line 10,000 points.

## Text

Names are plain text. Details take a few marks:

| Written | Shown |
| --- | --- |
| `**bold**` | bold |
| `*slanted*` | slanted |
| `[text](https://example.com)` | a link, `http` and `https` only |
| a line break | a line break |
| `\*` | the character after the backslash as it is |

Put names and texts of players through `Marker.plain`, so that marks in them do nothing.

Other maps, such as BlueMap, dynmap, squaremap and Pl3xMap, let plugins send HTML. PrettyMap does not: one plugin that
forgets to clean a player's text would let that player run scripts in the browser of everybody who opens the map. If
you come from one of them, turn your HTML into the marks above. Pictures and tables inside the details are not
possible.

The name of an icon shows while the mouse is over it, or always, as `icon-names` in `page.yml` says. Names without an
icon always show. With `layer.setNamesShown(true)` those of a layer always show, where there is room.

This is also missing: details that show while the mouse is over a marker, dashed lines, and one marker with several
separate areas. Use one marker for each area, with the same label.
