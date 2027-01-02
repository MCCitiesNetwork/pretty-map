// Finds markers, coordinates and what modules know of in the open world.
import { book } from './marker-book.js';
import { readCoordinates } from './coordinates.js';
import { findMarkers, fold, IN_CARD, score } from './found.js';
import { isShown } from './layers.js';
import { panel } from './panel.js';
import { parts } from './parts.js';
import { pictureOf } from './pictures-of.js';
import { goToPlace } from './place-card.js';
import { rowFor } from './row.js';
import './view.js';

/** So many are listed, and of one kind only FEW while there are others, or a thousand plots would hide the one town. */
const MOST = 16, FEW = 4;

const part = document.querySelector('#search'), field = document.querySelector('#bar input');
const list = part.querySelector('ul'), nothing = part.querySelector('p');
const byName = new Intl.Collator(undefined, { numeric: true, sensitivity: 'base' });

function find(text) {
	const layers = [...book.layers.values()].sort((a, b) => isShown(b) - isShown(a));
	const found = findMarkers(layers, text).map(({ layer, marker, ...one }) => ({ ...one, group: one.rank === IN_CARD ? IN_CARD : layer, sign: marker, choose: () => showMarker(layer, marker.id) }));
	for (const { kind, all } of parts.finders) {
		for (const { name, ...more } of all()) {
			const rank = score(fold(name), text);
			if (rank !== null) found.push({ name, rank, importance: 0, kind, group: kind, comesFirst: true, ...more });
		}
	}
	found.sort((a, b) => a.rank - b.rank || b.importance - a.importance || byName.compare(a.name, b.name));
	return [...findCoordinates(text), ...byKind(found).slice(0, MOST)];
}

/** Kinds stay together: whoever modules know of, such as players, then the kind with the best name, and last what only cards tell. */
function byKind(found) {
	const kinds = new Map();
	for (const one of found) {
		if (!kinds.has(one.group)) kinds.set(one.group, []);
		kinds.get(one.group).push(one);
	}
	const lists = [...kinds.values()].sort(([a], [b]) => Boolean(b.comesFirst) - Boolean(a.comesFirst) || (a.group === IN_CARD) - (b.group === IN_CARD) || a.rank - b.rank);
	return lists.length > 1 ? lists.flatMap(list => list.slice(0, FEW)) : lists.flat();
}

function findCoordinates(text) {
	const place = readCoordinates(text);
	return place ? [{ name: place.join(', '), kind: say('coordinates', 'Coordinates'), sign: { mask: 'pin' }, choose: () => goToPlace(...place) }] : [];
}

// What draws markers is loaded only when it is needed
const showMarker = async (layer, id) => (await import('./markers.js')).showFound(layer, id);

const isAllHere = () => [...book.layers.values()].every(({ isHere }) => isHere);

/** Sends for the markers of all layers, also of those that are switched off: whoever searches wants to find them. */
async function bringAll() {
	if (isAllHere()) return;
	await Promise.all([...book.layers.keys()].map(book.bring));
	if (!part.hidden) look();
}

function look() {
	const text = fold(field.value.trim()), found = text ? find(text) : [];
	list.replaceChildren(...found.map(({ name, kind, sign, decorate, choose }) => rowFor({ name, small: kind, picture: sign && pictureOf(sign), decorate, choose() {
		panel.close();
		field.value = '';
		// The keyboard of a phone goes too
		field.blur();
		choose();
	} })));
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
