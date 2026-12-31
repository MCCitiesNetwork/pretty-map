# Changing the page yourself

For those who know HTML, CSS and JavaScript. You can add to the page of the map, and you can change every file that it is made of. There is nothing to build: write a file, run `/prettymap reload`, and pages that are open load anew.

**Whoever can write into this folder runs code in the browser of everybody who opens your map.** Give access only to people you trust with that, and put in no script that you do not understand.

## Which way to take

Take the first one that does what you want. The further down, the more an update can get in its way.

| What | Good for | After an update |
| --- | --- | --- |
| `settings/style.css` | Colours, sizes, hiding things | Goes on, unless a part of the page has another name |
| `settings/page/extra.html` and `extra.js` | A banner, a button, a part of your own in the panel | Goes on, if you keep to [what stays](#what-your-script-can-count-on) |
| A changed copy of a file of the page | Everything else | Made anew whenever an update changes that file |

All paths are from `plugins/PrettyMap/`. The folder `page` is not there at first: make it, or let the first `/prettymap page <file>` do it.

## Adding something

`extra.html` goes to the end of the page. `extra.js` is a module, and starts when the map is there. Put everything else into a folder named `own`: no update and no module will ever use that name.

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

Remember that `style.css` lies in `settings/`, and the others in `settings/page/`. The scripts in `own` follow below.

- **Names** have small letters, digits, `-` and `_`. Folders may lie in each other, up to four deep. Links are not followed, and nothing outside of the folder is ever given out.
- **Endings:** `js`, `css`, `html`, `json`, `svg`, `png`, `jpg`, `jpeg`, `webp`, `avif`, `gif`, `woff2`, `woff`, `ttf`.
- **Sizes:** 5 MB for a file, 20 MB for all, 1 MB for `style.css`, and 200 KB for `extra.html` and `index.html`, which come anew with each visit. A `style.css` of up to 20 KB shows on open pages without loading them anew.
- **Naming a file:** write `own/castle.svg` in `extra.html` and `style.css`. In a script write `new URL('./castle.svg', import.meta.url)`, and in other styles count from where they lie. Never begin with `/`, as the map may be in a folder of a website.

## What your script can count on

Your script can load everything that the page itself loads, but most of that may change with any update. This stays:

| What | Where it is from | What it does |
| --- | --- | --- |
| `view.about.id`, `view.about.name` | Everywhere | Which world is open, and its title |
| `view.cam.x`, `.z`, `.d`, `.p`, `.r` | Everywhere | Where the camera looks, how many blocks away it is, how far it leans and where it is turned, both in degrees. In free flight `.x` and `.z` are where the camera itself is, `.d` is about how high above the land, and `.p` is over 90 when it looks up. Only for reading |
| `view.enter(world, [x, z, distance, lean, turn])` | Everywhere | Opens a world at a place. The numbers are those in the address |
| `travel.to(x, z, distance)` | `travel.js` | Glides there. Without a distance it stays as far away |
| `onClick(({ x, y, z }) => { })` | `land.js` | Hears of [clicks on the land](modules.md#hearing-clicks-on-the-map). Return `true` to keep a click for yourself |
| `panel.add(name, element)`, `panel.open(element)`, `panel.close()` | `panel.js` | Adds a button to the start of the panel. The element opens in place of that, with its name and a way back, and needs an `id` |
| `listLayers(group, layers, onSwitch)`, `isShown(layer)` | `layers.js` | Adds switches to the layers in the panel, or with `over: true` in a layer to those under "Map look". The browser remembers what was chosen |

In styles the colours stay: `--box`, `--text`, `--quiet`, `--fill`, `--line`, `--action` and `--chosen`. `:root[data-theme=dark]` says that the page is dark.

Each of these scripts is a file in `own`, so everything of the page is one folder up. Never load `view.js`: `view` is there when your script starts.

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

Points, lines and areas need no script: see [Markers](markers.md). For players, heights and markers as data there is the [web API](api.md).

**Names of players, warps, claims and signs are written by players.** Put them into the page with `textContent`, never with `innerHTML`, or a player can run code in the browsers of all others.

## Changing a file of the page

`/prettymap page map.css` puts a copy of `map.css` into `settings/page/`, and the map uses it in place of its own from the next reload on. While you type, the command lists all files, also those of modules, such as `players/players.css`. It never overwrites a file. `/prettymap page` alone says which files of yours the page has.

The first line of a copy says which version it was made from. When an update brings another version of that file, yours could break the map. It is not used then, but stays as it is, and the log and `/prettymap reload` say so. Rename it, get a new copy, and make your changes again. If you take the first line out, your file is always used, and you have to look after updates yourself.

A changed script may need another changed script, or something in your `index.html`. So as soon as one of those cannot be used, none of them is until it is right. `extra.js`, styles and pictures go on.

- **Often changed by updates:** `index.html`, `map.css`, `view.js`, `camera.js`, and whatever draws, such as `shaders.js` and `painter.js`. For a few colours do not copy `map.css`, but write a `style.css`.
- **In `index.html`** keep the comments and lines that the server fills in, such as `<!-- styles of modules -->` and `const known = null;`. Names of files in quotes, such as `"camera.js"`, get an address with the version by themselves.
- **Reading files from disk** while you try things: the page is in the jar in the folder `web`, or [on GitHub](https://github.com/MCCitiesNetwork/pretty-map/tree/master/src/main/resources/web).

## When something is wrong

- **What the server can see** it checks before anybody gets the file: names, sizes, links, places missing in `index.html`, and scripts that load what is not there. It goes on with its own file and says why in the log, after `/prettymap reload` and with `/prettymap page`.
- **What only a browser can see**, such as a typing mistake in a script, is in the console of the browser. When the map does not start for that reason, the page says that you have changed files, and has a button to open it without them.
- **To compare**, open the map with `?page=built-in` at the end of the address. That page has nothing of yours but a `style.css` of up to 20 KB. Everybody can open it like that, so your files cannot hide anything from visitors.
- **To take everything back**, rename the folder `page` and run `/prettymap reload`.

## Browsers and web servers in front

You need not empty any cache. The addresses of all files have a version, as in `page/1a2b3c4d/map.css`, and it changes with every change of yours, so browsers and [Cloudflare](https.md#cloudflare) can keep each for good. Only what you name in `style.css` has no version, and is asked for again after ten seconds. Without any files of yours the page is, to the byte, what it is for everybody else.
