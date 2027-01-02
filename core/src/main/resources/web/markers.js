// Points, lines and areas on the map. Loaded once there are any.
import { radiusOf } from './globe.js';
import { isShown, listLayers } from './layers.js';
import { heightAt, knowLand, placeAt } from './land.js';
import { book } from './marker-book.js';
import { Card } from './marker-card.js';
import { MarkerPainter, PARTS } from './marker-painter.js';
import { LONGEST, makeShape, standOn } from './marker-shapes.js';
import { pick } from './marker-pick.js';
import { Signs } from './marker-signs.js';
import { inTurns } from './turns.js';
import { touch } from './redraw.js';
import { lead } from './lead.js';
import { parts } from './parts.js';
import { isOpen as isPlaceOpen } from './place-card.js';
import { travel } from './travel.js';
import './view.js';

const ZERO = 64;
/** A hand that moved further, or stayed longer, did not click. In points of the screen, and milliseconds. */
const STILL = 5, BRIEF = 500;
/** How far off a click may be. */
const MOUSE = 4, FINGER = 12;
/** From where something that was searched for is looked at: a point at most this far away, and a shape this many times its size. */
const NEAR = 250, AROUND = 3, LEAST = 120;
/** Something found is on the map while its card is open, also when its layer is switched off. This is its own layer. */
const GUEST = 'found';
/** So near the place of a link a point is what the link is about, in blocks. */
const AT_PLACE = 2;

const { canvas, gl } = view;
const painter = new MarkerPainter(gl), signs = new Signs(gl, () => view.about);
/** Something found leaves the map with its card. */
const card = new Card(() => {
	touch();
	if (!guest) return;
	guest = null;
	showLayers();
});
/** Ids of layers whose lines and areas have to be made before they can be seen. */
const unmade = new Set();
let shownLayers = [], camera, hand, lastClick, guest = null;
/** The guest that the camera goes to as soon as its shape is made, and the part of the panel that the way back from its card leads to. */
let coming = null, cameFrom = null;
/** The place of a link, until it is known what stands there. */
let { toShow } = view;

const middle = () => view.about.middle;
/** Where areas on the ground lie, as marker-shapes.js wants to know it. */
function landNow() {
	const { half, radius, sea, globe } = view.about, all = half ? Math.hypot(...half) : radius;
	return { middle: middle(), radius: all, sea, rangeIn: view.rangeIn, longest: globe ? radiusOf(view.about) / PARTS : LONGEST };
}
/** By the ids of layers: for whom their shapes are being made. Whoever comes later takes the place. */
const making = new Map();
const shapesShown = () => shownLayers.flatMap(({ markers }) => [...markers.values()].filter(marker => marker.shape));
const hasSomethingToSay = ({ label, detail }) => label || detail;

/** @param changes the layers that changed, and for each whether its lines or areas did. Null: everything */
function take(changes) {
	if (!changes) {
		painter.clear();
		making.clear();
	}
	for (const [id, haveShapes] of changes ?? [...book.layers.keys()].map(id => [id, true])) {
		const layer = book.layers.get(id);
		if (!layer) forget(id);
		else if (haveShapes) unmade.add(id);
	}
	for (const layer of book.layers.values()) layer.sign = signOf(layer);
	listLayers('markers', book.layers.values(), showLayers);
	showLayers();
}

/** What a layer looks like in a list: as its first marker with an icon, or else as its first one. */
function signOf({ markers }) {
	let first = null;
	for (const { icon, colour } of markers.values()) {
		if (icon && icon !== 'none' && icon !== 'dot') return { icon };
		first ??= { colour };
	}
	return first ?? {};
}

function forget(id) {
	painter.drop(id);
	making.delete(id);
}

/**
 * Makes the lines and areas of a layer that are not made yet. There can be thousands, so other work gets its turn in between. What was
 * made stays when the layer changes meanwhile.
 */
async function make(layer) {
	const { id, markers } = layer, me = {};
	making.set(id, me);
	const isOver = () => making.get(id) !== me, shapes = [...markers.values()].filter(({ point, shape }) => !point && !shape), land = landNow();
	await inTurns(shapes, marker => {
		marker.shape = makeShape(marker, land);
	}, isOver);
	if (isOver()) return;
	making.delete(id);
	painter.take(layer);
	touch();
	if (!coming?.shape) return;
	if (coming === guest) arrive(coming);
	coming = null;
}

/** Something was built or torn down: areas on the ground have to reach as high as it does. */
function measureAgain() {
	const land = landNow();
	// Hidden layers as well, as nobody makes theirs anew once they show again
	for (const layer of new Set([...book.layers.values(), ...shownLayers])) {
		let isNew = false;
		for (const { shape } of layer.markers.values()) if (shape?.rings) isNew = standOn(shape, land) || isNew;
		if (isNew && !making.has(layer.id) && !unmade.has(layer.id)) painter.take(layer);
	}
}

function showLayers() {
	refreshCard();
	shownLayers = [...book.layers.values()].filter(isShown).sort((a, b) => a.order - b.order);
	for (const { id, isHere } of shownLayers) if (!isHere) book.bring(id);
	forget(GUEST);
	if (guest && !shownLayers.some(({ id }) => id === card.layer)) {
		const layer = { id: GUEST, markers: new Map([[guest.id, guest]]) };
		make(layer);
		shownLayers.push(layer);
	}
	for (const layer of shownLayers) if (unmade.delete(layer.id)) make(layer);
	signs.take(shownLayers.flatMap(({ markers, names = false }) => {
		const points = [...markers.values()].filter(({ point }) => point);
		for (const point of points) point.hasNameShown = names;
		return points;
	}));
	touch();
}

/** The marker of the open card may be another one now, or gone. */
function refreshCard() {
	const { marker } = card;
	if (!marker) return;
	const layer = book.layers.get(card.layer), now = (guest || layer && isShown(layer)) && layer?.markers.get(marker.id);
	if (!now) return card.hide();
	if (now === marker) return;
	if (guest) guest = now;
	show(now, now.point ?? card.place, { from: cameFrom, isSame: true });
}

/** The x and z that a card tells. */
const spotOf = ({ point, line }, place) => line ? null : point ? [point[0], point[2]] : [place[0], place[2]];

function show(marker, place, more) {
	card.show(marker, place, book.layers.get(card.layer)?.name ?? '', spotOf(marker, place), more);
}

/** Shows a marker of any layer that somebody searched for or chose from the part `from` of the panel, and goes there. */
export function showFound(layer, id, from = null) {
	const marker = book.layers.get(layer)?.markers.get(id);
	if (marker) goTo(layer, marker, from);
}

function goTo(layer, marker, from) {
	guest = marker;
	cameFrom = from;
	card.layer = layer;
	showLayers();
	// Shapes know their size only once they are made
	coming = marker.point || marker.shape ? null : marker;
	if (!coming) arrive(marker);
}

function arrive(marker) {
	const { point, shape, nearest = 0, farthest = Infinity } = marker, now = view.cam;
	const [x, y, z, size] = point ?? [shape.reach[0] + middle()[0], shape.reach[1], shape.reach[2] + middle()[1], shape.reach[3]];
	const wanted = point ? Math.min(now.d, NEAR) : Math.max(LEAST, size * AROUND);
	show(marker, [x, y, z], { from: cameFrom });
	card.focus();
	lead.stop();
	travel.to(x, z, Math.max(nearest * 1.2, Math.min(farthest * .6, wanted)));
	touch();
}

function open(marker, place) {
	cameFrom = null;
	if (marker !== guest) {
		guest = null;
		showLayers();
		card.layer = shownLayers.find(({ markers }) => markers.get(marker.id) === marker).id;
	}
	show(marker, marker.point ?? place);
	card.uncover();
	touch();
}

/** What there is to show at a point of the screen. */
const findAt = (x, y, slack) => pick(x, y, slack, { signs: signs.shown, shapes: shapesShown(), camera, middle: middle(), canvas, ground: groundAt(x, y) })
	.filter(hasSomethingToSay);

/** Returns whether there was anything. */
function click(x, y, slack) {
	const found = findAt(x, y, slack);
	if (!found.length) return false;
	// Another click on the same place shows the next one there
	const isAgain = lastClick && Math.hypot(lastClick[0] - x, lastClick[1] - y) < STILL;
	const next = isAgain ? found[(found.indexOf(card.marker) + 1) % found.length] : found[0];
	lastClick = [x, y];
	const ground = view.ground(x, y) ?? [camera.x, camera.z];
	// Who flies freely may be so low that the height of the camera's ground says nothing
	open(next, camera.flight && groundAt(x, y) || [ground[0], camera.y, ground[1]]);
	return true;
}

/** The name of a point under the mouse shows. */
function hover(point) {
	if (point === signs.hovered) return;
	signs.hovered = point;
	canvas.style.cursor = point ? 'pointer' : '';
	touch();
}

canvas.addEventListener('pointerdown', event => {
	hand = event.isPrimary && event.button === 0 ? { x: event.clientX, y: event.clientY, since: event.timeStamp } : null;
});
canvas.addEventListener('pointerup', event => {
	if (!hand || !event.isPrimary) return;
	const isTouch = event.pointerType === 'touch', { x, y, since } = hand;
	hand = null;
	const moved = Math.hypot(event.clientX - x, event.clientY - y);
	if (parts.claims.some(isClaimed => isClaimed(event, isTouch))) return;
	const isClick = moved < (isTouch ? STILL * 2 : STILL) && event.timeStamp - since < BRIEF;
	// The panel closes with any click that was for nobody
	if (isClick && click(x, y, isTouch ? FINGER : MOUSE)) event.preventDefault();
});
canvas.addEventListener('pointermove', event => {
	if (event.buttons || event.pointerType === 'touch' || !camera) return;
	const [point = null] = pick(event.clientX, event.clientY, MOUSE, { signs: signs.shown, shapes: [], camera, middle: middle(),
		canvas }).filter(hasSomethingToSay);
	hover(point);
});
canvas.addEventListener('pointerleave', () => hover(null));
addEventListener('keydown', event => {
	if (event.key !== 'Enter' || event.target.closest('button, a, input, textarea')) return;
	const x = innerWidth / 2, y = innerHeight / 2;
	const away = ({ sign: { box, labelBox } }) => {
		const [left, top, right, bottom] = box ?? labelBox;
		return Math.hypot((left + right) / 2 - x, (top + bottom) / 2 - y);
	};
	const [nearest] = signs.shown.filter(hasSomethingToSay).sort((a, b) => away(a) - away(b));
	if (nearest) open(nearest);
	else if (!click(x, y, MOUSE)) return;
	card.focus();
});

/** The land under a point of the window, for `pick`. */
function groundAt(x, y) {
	const place = placeAt(x, y);
	return place && [place[0], heightAt(...place.map(Math.floor)), place[1]];
}

/** A link names only a place. What stands there says more than the place itself. */
function showLinked() {
	if (!isPlaceOpen()) {
		// Somebody has gone on
		toShow = null;
		return;
	}
	if (making.size || !view.isComplete()) return;
	const [x, z] = toShow.map(at => at + .5), [east, south] = view.about.middle;
	toShow = null;
	const points = shownLayers.flatMap(({ markers }) => [...markers.values()]).filter(({ point }) => point && Math.hypot(point[0] - x, point[2] - z) < AT_PLACE);
	const { left, top } = camera.toScreen(x, heightAt(Math.floor(x), Math.floor(z)) + ZERO, z);
	const areas = pick(left, top, 0, { signs: [], shapes: shapesShown(), camera, middle: [east, south], canvas, ground: [x, heightAt(Math.floor(x), Math.floor(z)), z] });
	const marker = [...points, ...areas].find(hasSomethingToSay);
	if (marker) open(marker, [x, heightAt(Math.floor(x), Math.floor(z)), z]);
}

view.overlay = {
	measureAgain,
	draw(now, dt, picture) {
		camera = now;
		if (!shownLayers.length) return;
		signs.place(camera, middle(), canvas, dt, card.marker);
		painter.draw(camera, middle(), shownLayers.map(({ id }) => id), signs, card.marker, picture);
		card.mark();
		if (toShow) showLinked();
	},
};
// A click has to find the land itself
knowLand();
book.onChange = take;
take(null);
