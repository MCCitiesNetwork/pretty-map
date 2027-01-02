# Changing the page yourself

This is for people who know HTML, CSS and JavaScript. You can add to the map's page, and you can change every file it is made of. There is no build step: write a file and run `/prettymap reload`. Open pages reload by themselves.

**Anybody who can write to this folder can run code in the browser of everybody who opens your map.** Only give access to people you trust with that, and do not add scripts you do not understand.

## Which way to take

Use the first one that does what you need. Updates are more likely to break the later ones.

| What | Good for | After an update |
| --- | --- | --- |
| `settings/style.css` | Colours, sizes, hiding things | Keeps working, unless a part of the page was renamed |
| `settings/page/extra.html` and `extra.js` | A banner, a button, your own part in the panel | Keeps working if you only use [what stays the same](#what-your-script-can-count-on) |
| A changed copy of a file of the page | Everything else | You must redo it whenever an update changes that file |

All paths are relative to `plugins/PrettyMap/`. The `page` folder does not exist at first. Create it, or let the first `/prettymap page <file>` do it.

## Adding something

`extra.html` is added at the end of the page. `extra.js` is a module and starts once the map is ready. Put everything else into a folder named `own`. No update or module will ever use that name.

```html
<!-- extra.html -->
<div id="hello">
	<img src="own/castle.svg" alt="" width="20" height="20">
	<button type="button" id="to-castle">To the castle</button>
	<span id="clicked"></span>
</div>
<div id="rules" hidden><p>Do not build within 10 blocks of others.</p></div>
```

```css
/* style.css */
#hello {
	position: fixed;
	left: 12px;
	bottom: 12px;
	display: flex;
	align-items: center;
	gap: 4px;
	padding: 4px 12px;
	border-radius: 6px;
	background: var(--box);
	color: var(--text);
}

/* On a phone the panel is at the bottom */
@media (max-width: 600px) {
	#hello {
		bottom: auto;
		top: 12px;
	}
}

#rules p {
	margin: 0;
	padding: 8px 12px;
	line-height: 20px;
}
```

```js
// extra.js
import './own/castle.js';
import './own/clicks.js';
import './own/rules.js';
import './own/hello.js';
```

`style.css` goes into `settings/`, the other files into `settings/page/`. The scripts in `own` are shown below.

- **Names** can have lowercase letters, digits, `-` and `_`. Folders can be nested up to four deep. Symbolic links are not followed, and nothing outside the folder is ever served.
- **File types:** `js`, `css`, `html`, `json`, `svg`, `png`, `jpg`, `jpeg`, `webp`, `avif`, `gif`, `woff2`, `woff`, `ttf`.
- **Limits:** 5 MB per file, 20 MB and 500 files in total, 1 MB for `style.css`, and 200 KB each for `extra.html` and `index.html`, which are sent with every visit. Open pages take over a `style.css` of up to 20 KB without reloading.
- **Linking to a file:** write `own/castle.svg` in `extra.html` and `style.css`. In a script, write `new URL('./castle.svg', import.meta.url)`. In other style sheets, paths are relative to the style sheet. Never start a path with `/`, because the map can be in a subfolder of a website.

## What your script can count on

Your script can load everything that the page itself loads, but most of that can change with any update. These stay the same:

| What | Import from | What it does |
| --- | --- | --- |
| `view.about.id`, `view.about.name` | Nothing to import | The open world and its title |
| `view.cam.x`, `.z`, `.d`, `.p`, `.r` | Nothing to import | Where the camera looks, its distance in blocks, its tilt and its direction, both in degrees. In free flight, `.x` and `.z` are the position of the camera itself, `.d` is roughly its height above the land, and `.p` is over 90 when it looks up. Read only |
| `view.enter(world, [x, z, distance, lean, turn])` | Nothing to import | Opens a world at a place. The numbers are the same as in the address |
| `travel.to(x, z, distance)` | `travel.js` | Glides to a place. Without a distance, the camera stays as far away as it is |
| `onClick(({ x, y, z }) => { })` | `land.js` | Runs on [clicks on the land](modules.md#hearing-clicks-on-the-map). Return `true` to keep the click for yourself |
| `panel.add(name, element)`, `panel.open(element)`, `panel.close()` | `panel.js` | Adds a button to the start of the panel. It opens your element there, with its name and a back button. The element needs an `id` |
| `listLayers(group, layers, onSwitch)`, `isShown(layer)` | `layers.js` | Adds switches to the layers in the panel. Layers with `over: true` go under "Map look" instead. The browser remembers what the visitor chose |

These colours stay available in styles: `--box`, `--text`, `--quiet`, `--fill`, `--line`, `--action` and `--chosen`. `:root[data-theme=dark]` matches when the page is dark.

Each of the following scripts is a file in `own`, so the page's own files are one folder up. Never import `view.js`. `view` already exists when your script starts.

```js
// own/castle.js
import { travel } from '../travel.js';

document.querySelector('#to-castle').onclick = () => travel.to(40, -25, 150);
```

```js
// own/clicks.js
import { onClick } from '../land.js';

onClick(({ x, y, z }) => {
	document.querySelector('#clicked').textContent = [x, y, z].map(Math.floor).join(' ');
});
```

```js
// own/rules.js
import { panel } from '../panel.js';

panel.add('Rules', document.querySelector('#rules'));
```

```js
// own/hello.js
import { isShown, listLayers } from '../layers.js';

const layer = { id: 'own:hello', name: 'Castle button', order: 100, shown: true };
const show = () => {
	document.querySelector('#hello').hidden = !isShown(layer);
};
listLayers('own', [layer], show);
show();
```

Points, lines and areas need no script: see [Markers](markers.md). To get players, heights and markers as data, use the [web API](api.md).

**Names of players, warps and claims and the text on signs are written by players.** Put them into the page with `textContent`, never with `innerHTML`, or a player can run code in everybody's browser.

## Changing a file of the page

`/prettymap page map.css` puts a copy of `map.css` into `settings/page/`. After the next reload the map uses your copy instead of its own. Tab completion lists all files, including those of modules, such as `players/players.css`. The command never overwrites a file. `/prettymap page` without a file lists which files of yours the page uses.

The first line of a copy says which version it was made from. If an update changes the original, your copy is no longer used, because it could break the map. The file stays, and the log and `/prettymap reload` tell you. Rename it, get a new copy and make your changes again. If you remove the first line, your file is always used, and you must check it yourself after updates.

Changed scripts and `index.html` can depend on each other. If one of them cannot be used, none of them is used until you fix it. `extra.js`, styles and pictures keep working.

- **Updates often change** `index.html`, `map.css`, `view.js`, `camera.js`, and the files that draw, such as `shaders.js` and `painter.js`. To change a few colours, write a `style.css` instead of copying `map.css`.
- **In `index.html`**, keep the comments and lines that the server fills in, such as `<!-- styles of modules -->` and `const known = null;`. File names in quotes, such as `"camera.js"`, automatically get an address with the version.
- **To read the original files**, open the jar and look in the folder `web`, or see them [on GitHub](https://github.com/MCCitiesNetwork/pretty-map/tree/master/core/src/main/resources/web).

## When something is wrong

- **The server checks** names, sizes, links, missing lines in `index.html`, and scripts that import something that does not exist. If a file fails, visitors get the original instead. The reason is in the log, after `/prettymap reload` and in `/prettymap page`.
- **Other mistakes**, such as a typo in a script, show up in the browser console. If one stops the map from starting, the page says that you have changed files and has a button to open it without them.
- **To compare**, open the map with `?page=built-in` at the end of the address. That page has none of your files except a `style.css` of up to 20 KB. Everybody can open it, so you cannot use your files to hide anything from visitors.
- **To undo everything**, rename the `page` folder and run `/prettymap reload`.

## Browsers and web servers in front

You do not need to clear any cache. Every file has a version in its address, as in `page/1a2b3c4d/map.css`, which changes with every change you make. So browsers and [Cloudflare](https.md#cloudflare) can keep files forever. Only files linked in `style.css` have no version. Browsers ask for those again after ten seconds.

Without files of yours, the page is byte for byte the original.
