// The list of layers, to switch each on and off: those of the markers, and of modules. The browser remembers what was chosen.
import { forGood } from './keep.js';
import { panel } from './panel.js';
import { settings } from './settings.js';

const KEY = 'layers';
const list = document.querySelector('#layers');
/** What each part of the page has in the list, by the name of that part. */
const groups = new Map();

const chosen = (() => {
	try {
		return JSON.parse(forGood.get(KEY)) ?? {};
	} catch {
		return {};
	}
})();

/** What the owner of the server wants of a layer of the page. The server itself sees to those of markers. */
const wishFor = ({ id, setting = id }) => settings.about.layers?.[setting] ?? {};

/** Whether the owner does not want it on the page at all. */
export const isLeftOut = layer => wishFor(layer).show === 'never';

/** `part` is where it is switched, as `hide` in page.yml calls that. Where that is hidden nobody could take back an older choice. */
export function isShown(layer) {
	const { show } = wishFor(layer), { id, shown, part = 'layers' } = layer;
	if (show === 'never') return false;
	return (settings.about.hide?.includes(part) ? null : chosen[id]) ?? (show ? show === 'at-first' : shown);
}

/** Switches one on or off, for good. */
export function toggle(layer) {
	chosen[layer.id] = !isShown(layer);
	forGood.set(KEY, JSON.stringify(chosen));
}

/**
 * Lists the layers of a part of the page, in their order. `onSwitch` is called after a click on any of them. The element
 * `beside` of a layer stands at the free end of its row. One with a `row` is not switched here: that element stands in the list.
 */
export function listLayers(group, layers, onSwitch) {
	groups.set(group, [...layers].map(layer => ({ layer, onSwitch })));
	showList();
}

function showList() {
	const sorted = [...groups.values()].flat().filter(({ layer }) => !isLeftOut(layer))
		.map(({ layer, onSwitch }) => ({ layer, onSwitch, name: wishFor(layer).name ?? layer.name, order: wishFor(layer).order ?? layer.order }))
		.sort((a, b) => a.order - b.order || a.name.localeCompare(b.name));
	const buttons = new Map([...list.children].map(button => [button.dataset.id, button]));
	const wanted = sorted.map(({ layer, onSwitch, name }) => {
		if (layer.row) return layer.row;
		// The same button stays, or the keyboard would lose its place in the list with every change
		const button = buttons.get(layer.id) ?? document.createElement('button');
		button.type = 'button';
		button.dataset.id = layer.id;
		if (button.textContent !== name) button.textContent = name;
		button.setAttribute('aria-pressed', isShown(layer));
		button.onclick = () => {
			toggle(layer);
			button.setAttribute('aria-pressed', isShown(layer));
			onSwitch();
		};
		return layer.beside ? [button, layer.beside] : button;
	}).flat();
	if (wanted.length !== list.children.length || wanted.some((button, i) => list.children[i] !== button)) {
		list.replaceChildren(...wanted);
	}
	panel.offer(list, wanted.length > 0);
}

settings.onChange(() => {
	showList();
	for (const tell of new Set([...groups.values()].flat().map(({ onSwitch }) => onSwitch))) tell();
});
