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

What each module can do is in [docs/modules.md](modules.md).
