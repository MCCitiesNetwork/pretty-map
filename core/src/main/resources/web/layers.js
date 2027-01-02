// The layers, to switch each on and off: those of the markers and of modules stand in the panel, and those that change how the
// map looks beside it, with the button for that. The browser remembers what was chosen.
import { forGood } from './keep.js';
import { pictureOf } from './pictures-of.js';
import { settings } from './settings.js';

const KEY = 'layers';
/** So many are in the panel at first. The others are behind one button. */
const FRONT = 5;
const inPanel = document.querySelector('#layers'), overMap = document.querySelector('#over');
const more = document.createElement('button');
more.type = 'button';
more.id = 'more';
/** What each part of the page has in the list, by the name of that part. */
const groups = new Map();
/** Called when others than before are listed, or one was switched. */
const listeners = [];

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
 * Lists the layers of a part of the page, in their order. `onSwitch` is called after a click on any of them. One that is `over` the map
 * changes how all of it looks. The element `beside` of a layer stands below it, and `sign` is its picture, see pictures-of.js. One with a
 * `row` is not switched here: that element stands in the list.
 */
export function listLayers(group, layers, onSwitch) {
	groups.set(group, [...layers].map(layer => ({ layer, onSwitch })));
	showList();
}

export const onLayers = tell => listeners.push(tell);

/** Which stand in front, and of which layers they were chosen. It stays while somebody switches them, so that no button moves away. */
let front = new Set(), chosenFrom = '';
let isWide = false;

function chooseFront(sorted) {
	const from = sorted.map(({ layer }) => layer.id).join('\n');
	if (from === chosenFrom) return;
	chosenFrom = from;
	front = new Set([...sorted].sort((a, b) => isShown(b.layer) - isShown(a.layer)).slice(0, FRONT).map(({ layer }) => layer.id));
}

function showList() {
	const sorted = [...groups.values()].flat().filter(({ layer }) => !isLeftOut(layer))
		.map(({ layer, onSwitch }) => ({ layer, onSwitch, name: wishFor(layer).name ?? layer.name, order: wishFor(layer).order ?? layer.order }))
		.sort((a, b) => Boolean(b.layer.row) - Boolean(a.layer.row) || a.order - b.order || a.name.localeCompare(b.name));
	fill(overMap, sorted.filter(({ layer }) => layer.over).flatMap(one => one.layer.row ?? [buttonFor(one, overMap), one.layer.beside ?? []].flat()));
	const others = sorted.filter(({ layer }) => !layer.over);
	chooseFront(others);
	const isLong = others.length > FRONT + 1, shown = isLong && !isWide ? others.filter(({ layer }) => front.has(layer.id)) : others;
	more.textContent = isWide ? say('fewer', 'Fewer') : say('more', '{count} more').replace('{count}', others.length - FRONT);
	fill(inPanel, [...shown.map(one => buttonFor(one, inPanel)), ...isLong ? [more] : []]);
	listeners.forEach(tell => tell());
}

function buttonFor({ layer, onSwitch, name }, list) {
	// The same button stays, or the keyboard would lose its place in the list with every change
	const button = [...list.children].find(({ dataset }) => dataset.id === layer.id) ?? document.createElement('button');
	const sign = layer.sign ? JSON.stringify(layer.sign) : '';
	button.type = 'button';
	button.dataset.id = layer.id;
	if (button.textContent !== name || (button.dataset.sign ?? '') !== sign) {
		button.dataset.sign = sign;
		button.replaceChildren(...layer.sign ? [pictureOf(layer.sign)] : [], name);
	}
	button.setAttribute('aria-pressed', isShown(layer));
	button.onclick = () => {
		toggle(layer);
		button.setAttribute('aria-pressed', isShown(layer));
		onSwitch();
		listeners.forEach(tell => tell());
	};
	return button;
}

function fill(list, wanted) {
	if (wanted.length !== list.children.length || wanted.some((button, i) => list.children[i] !== button)) list.replaceChildren(...wanted);
	list.hidden = !wanted.length;
}

more.onclick = () => {
	isWide = !isWide;
	showList();
	more.focus();
};
settings.onChange(() => {
	showList();
	for (const tell of new Set([...groups.values()].flat().map(({ onSwitch }) => onSwitch))) tell();
});
