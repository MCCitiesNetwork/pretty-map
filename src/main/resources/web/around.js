// The list of what is in the picture: whoever modules know of first, then the markers of the layers that are on, the nearest to the middle
// of the picture first.
import { onLayers, isShown } from './layers.js';
import { book } from './marker-book.js';
import { panel } from './panel.js';
import { parts } from './parts.js';
import { pictureOf } from './pictures-of.js';
import { showRing } from './ring.js';
import { rowFor } from './row.js';
import './view.js';

const ZERO = 64, NEAR = .4;
/** So many of each kind are listed at first, and at most after a click. */
const FEW = 4, MOST = 200;
/** While the map moves the list is made anew this often, in milliseconds. */
const EVERY = 350;

const part = document.querySelector('#around'), opener = document.querySelector('#see');
let wide = null, waiting = null, known = '';
/** What was chosen last, as its kind and name: the way back from its card leads there. */
let last = null;

/** Where a marker is, as x, y and z. Lines are in many places, and areas have one only once they are made. */
function placeOf({ point, line, shape }) {
	if (point) return point;
	const [x, z] = view.about.middle;
	return line || !shape ? null : [shape.reach[0] + x, shape.reach[1], shape.reach[2] + z];
}

/** How far a place is from the middle of the picture, in blocks. Null when it is not in the picture. */
function awayFrom([x, y, z]) {
	const { cam } = view, { left, top, depth, seen } = cam.toScreen(x, y + ZERO, z);
	if (depth <= NEAR || !(seen > 0) || left < 0 || top < 0 || left > innerWidth || top > innerHeight) return null;
	return Math.hypot(cam.nearest(x) - cam.x, z - cam.z);
}

/** Everything with a name that is in the picture, by kinds: { name, list }. */
function look() {
	const kinds = [];
	const add = (name, all) => {
		const list = all.map(one => ({ ...one, away: one.place && awayFrom(one.place) })).filter(({ away }) => away !== null && away !== undefined).sort((a, b) => a.away - b.away);
		if (list.length) kinds.push({ name, list });
	};
	for (const { kind, kinds: name = kind, all } of parts.finders) add(name, all());
	const ours = kinds.length;
	for (const layer of book.layers.values()) {
		if (!isShown(layer)) continue;
		add(layer.name, [...layer.markers.values()].filter(({ label }) => label).map(marker => ({ name: marker.label, place: placeOf(marker), sign: marker,
			choose: async from => (await import('./markers.js')).showFound(layer.id, marker.id, from) })));
	}
	// The kind that is closest first, but for whoever modules know of
	return [...kinds.slice(0, ours), ...kinds.slice(ours).sort((a, b) => a.list[0].away - b.list[0].away)];
}

const inWords = blocks => Math.round(blocks).toLocaleString(view.about.language ?? 'en');

function sectionFor({ name, list }) {
	const section = document.createElement('section'), title = document.createElement('h2'), rows = document.createElement('ul');
	const isWide = wide === name;
	title.append(name);
	if (list.length > FEW) {
		const all = document.createElement('button');
		all.type = 'button';
		all.textContent = isWide ? say('fewer', 'Fewer') : say('show-all', 'All {count}').replace('{count}', inWords(list.length));
		all.onclick = () => {
			wide = isWide ? null : name;
			renew();
			// This button is gone, and another one is in its place
			[...part.querySelectorAll('h2')].find(({ firstChild }) => firstChild.data === name)?.querySelector('button')?.focus();
		};
		title.append(all);
	}
	rows.append(...list.slice(0, isWide ? MOST : FEW).map(({ name: own, place, sign, away, decorate, choose }) => {
		const id = `${name}\n${own}`;
		const row = rowFor({ name: own, small: inWords(away), picture: sign && pictureOf(sign), decorate, choose() {
			last = id;
			choose(part);
		} });
		if (id === last) row.firstChild.dataset.last = '';
		row.onpointerenter = () => showRing([place[0], place[2]]);
		row.onpointerleave = () => showRing();
		return row;
	}));
	section.append(title, rows);
	return section;
}

function renew() {
	if (part.hidden) return;
	const kinds = look(), now = JSON.stringify([wide, kinds.map(({ name, list }) => [name, list.slice(0, wide === name ? MOST : FEW).map(({ name, away }) => [name, Math.round(away)]), list.length])]);
	if (now === known) return;
	known = now;
	const nothing = document.createElement('p'), { scrollTop } = part;
	nothing.textContent = say('nothing-here', 'Nothing here. Move the map, or switch on more layers.');
	part.replaceChildren(...kinds.length ? kinds.map(sectionFor) : [nothing]);
	part.scrollTop = scrollTop;
}

function later() {
	if (part.hidden || waiting) return;
	waiting = setTimeout(() => {
		waiting = null;
		// Whoever goes through the list by keys would lose their place
		if (!part.querySelector(':focus-visible')) renew();
	}, EVERY);
}

const offer = () => {
	opener.hidden = !book.layers.size && !parts.finders.length;
	later();
};
view.afterPicture.push(later);
onLayers(offer);
panel.listeners.push(open => {
	showRing();
	if (open !== part) return;
	known = '';
	renew();
});
offer();
