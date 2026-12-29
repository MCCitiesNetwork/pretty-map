// Finds markers, coordinates and what modules know of in the open world.
import { book } from './marker-book.js';
import { readCoordinates } from './coordinates.js';
import { panel } from './panel.js';
import { parts } from './parts.js';
import './view.js';

const MOST = 12;
/** Shorter texts are found only where a word begins, or nearly everything would match. */
const INSIDE_FROM = 3;

const part = document.querySelector('#search'), field = document.querySelector('#bar input');
const list = part.querySelector('ul'), nothing = part.querySelector('p');
const byName = new Intl.Collator(undefined, { numeric: true, sensitivity: 'base' });

/** Small letters without accents. Markers never change, so theirs are worked out once. */
const fold = text => text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
const folded = new WeakMap();
function foldedLabel(marker) {
	if (!folded.has(marker)) folded.set(marker, fold(marker.label));
	return folded.get(marker);
}

/** The lower, the better. Null when the name does not match. */
function score(name, text) {
	const at = name.indexOf(text);
	if (at === 0) return name === text ? 0 : 1;
	if (at < 0) return null;
	for (let i = at; i > 0; i = name.indexOf(text, i + 1)) if (/[\s(\-_'"]/.test(name[i - 1])) return 2;
	return text.length < INSIDE_FROM ? null : 3;
}

function find(text) {
	const found = [];
	const add = (name, folded, more) => {
		const rank = score(folded, text);
		if (rank !== null) found.push({ name, rank, importance: 0, ...more });
	};
	for (const { kind, all } of parts.finders) {
		for (const { name, ...more } of all()) add(name, fold(name), { kind, ...more });
	}
	for (const { id, name: kind, markers } of book.layers.values()) {
		for (const marker of markers.values()) {
			if (!marker.label) continue;
			add(marker.label, foldedLabel(marker), { kind, importance: marker.importance ?? 0, choose: () => showMarker(id, marker.id) });
		}
	}
	found.sort((a, b) => a.rank - b.rank || b.importance - a.importance || byName.compare(a.name, b.name));
	return [...findCoordinates(text), ...found.slice(0, MOST)];
}

function findCoordinates(text) {
	const place = readCoordinates(text);
	return place ? [{ name: place.join(', '), kind: say('coordinates', 'Coordinates'), choose: () => showSpot(...place) }] : [];
}

// What draws markers is loaded only when it is needed
const showMarker = async (layer, id) => (await import('./markers.js')).showFound(layer, id);
const showSpot = async (x, z) => (await import('./markers.js')).showSpot(x, z);

function rowFor({ name, kind, decorate, choose }) {
	const row = document.createElement('li'), button = document.createElement('button');
	const label = document.createElement('span'), small = document.createElement('small');
	button.type = 'button';
	label.textContent = name;
	small.textContent = kind;
	button.append(label, small);
	decorate?.(button);
	button.onclick = () => {
		panel.close();
		field.value = '';
		// The keyboard of a phone goes too
		field.blur();
		choose();
	};
	row.append(button);
	return row;
}

const isAllHere = () => [...book.layers.values()].every(({ isHere }) => isHere);

/** Sends for the markers of all layers, also of those that are switched off: whoever searches wants to find them. */
async function bringAll() {
	if (isAllHere()) return;
	await Promise.all([...book.layers.keys()].map(book.bring));
	if (!part.hidden) look();
}

function look() {
	const text = fold(field.value.trim()), found = text ? find(text) : [];
	list.replaceChildren(...found.map(rowFor));
	list.scrollTop = 0;
	nothing.hidden = found.length > 0 || !isAllHere();
	if (text) panel.open(part);
	else if (!part.hidden) panel.close();
}

field.oninput = () => {
	look();
	if (field.value) bringAll();
};
// By the time something is typed they are mostly here
field.onfocus = bringAll;
// A search that was left for something else is still there, and typing replaces it
field.onclick = () => {
	if (!part.hidden) return;
	field.select();
	look();
};
field.onkeydown = event => {
	if (event.key === 'ArrowDown' && part.hidden) look();
	if (event.key === 'Escape') {
		field.value = '';
		look();
		field.blur();
	}
	if (event.key !== 'Enter') return;
	// Or the same key would also press the button that has the focus afterwards
	event.preventDefault();
	const text = field.value;
	const choose = () => {
		look();
		list.querySelector('button')?.click();
	};
	if (isAllHere() || findCoordinates(text.trim()).length) choose();
	else bringAll().then(() => field.value === text && choose());
};
// This script comes last. The buttons come together, so that none of them moves
document.querySelector('#panel').hidden = false;
