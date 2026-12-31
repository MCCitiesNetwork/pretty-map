// Tells the coordinates under the mouse, and how high the ground is there. Without a mouse, or while it is not on the map, those
// in the middle of the picture. Whoever types others there gets to that place. A click on the map with the right button offers to
// copy those of that place.
import { canCopy, clear, copyFrom, readCoordinates, tell } from './coordinates.js';
import { BOTTOM } from './heights.js';
import { knowLand, placeAt } from './land.js';
import { lead } from './lead.js';
import { travel } from './travel.js';
import './view.js';

/** With the right button down the mouse turns the map. When it moved further than this, in pixels, it did not click. */
const STILL = 6;
/** Space between what is offered and the edge of the window. */
const EDGE = 12;
/** So many milliseconds lie between two numbers while the map moves. The browser lays out and paints the page anew for each. */
const SELDOM = 100;

const box = document.querySelector('#where'), height = box.querySelector('b'), spot = document.querySelector('#spot');
const fields = [...box.querySelectorAll('input')];
const ruler = document.querySelector('#ruler');
let mouse = null, waiting = 0, pressed = null, ground = null;

/** In free flight the camera itself is nowhere in the picture, but looks at something. Before the first picture nobody knows at what. */
const inTheMiddle = () => view.cam.flight && view.eye() ? [innerWidth / 2, innerHeight / 2] : null;
const shown = () => {
	const point = mouse ?? inTheMiddle();
	return (point && placeAt(...point) || [view.cam.x, view.cam.z]).map(Math.floor);
};

/** How high the ground is. Null as long as that is not known: it is on its way then, and brings a new picture. */
function heightOf(x, z) {
	let height = null;
	// From so far away that the world is a ball each move of the mouse is another place, and its height would send for a file
	const isKnown = ground && !view.cam.ball && view.whenHeights(ground.blocksBeside(x, z), heights => {
		height = Math.round(ground.steepLandOf(heights)(x, z));
	});
	return isKnown && height > BOTTOM ? height : null;
}

/** Offers the coordinates of a place, right where it was clicked. */
function offer(x, y) {
	const place = placeAt(x, y)?.map(Math.floor);
	if (!place || view.about.hide?.includes('coordinates')) return;
	clear(spot);
	tell(spot, place);
	spot.onclick = async () => {
		if (await copyFrom(spot, place)) spot.hidden = true;
	};
	spot.hidden = false;
	// Not over the edge of the window
	spot.style.left = `${Math.min(x, innerWidth - spot.offsetWidth - EDGE)}px`;
	spot.style.top = `${Math.min(y, innerHeight - spot.offsetHeight - EDGE)}px`;
}

function renew() {
	waiting = 0;
	// Not while somebody types
	if (box.contains(document.activeElement)) return;
	const place = shown(), high = String(heightOf(...place) ?? '');
	fields.forEach((field, i) => write(field, place[i]));
	if (height.textContent !== high) height.textContent = high;
}

function write(field, number) {
	if (field.value === String(number)) return;
	field.value = number;
	fit(field);
}

/** The strip keeps its width while the numbers change, but shows long ones as a whole. */
const fit = field => field.style.setProperty('--letters', Math.max(4, field.value.length));

/** Reads what was typed: one number in each field, or both in one, as they are copied. */
function typed(field) {
	const both = readCoordinates(field.value);
	return both ?? (fields.every(({ value }) => /^\s*-?\d{1,8}\s*$/.test(value)) ? fields.map(({ value }) => +value) : null);
}

function goFrom(field) {
	const place = typed(field);
	if (!place) return field.select();
	field.blur();
	lead.stop();
	// To the middle of the block, so that it is this one that the strip tells
	travel.to(place[0] + .5, place[1] + .5);
}

const later = () => {
	waiting ||= requestAnimationFrame(renew);
};

view.canvas.addEventListener('pointermove', event => {
	mouse = event.pointerType === 'mouse' ? [event.clientX, event.clientY] : null;
	later();
});
view.canvas.addEventListener('pointerleave', () => {
	mouse = null;
	later();
});
for (const field of fields) {
	let isNew = false;
	field.onfocus = () => {
		isNew = true;
	};
	field.onclick = () => {
		if (isNew) field.select();
		isNew = false;
	};
	field.oninput = () => fit(field);
	field.onblur = later;
	field.onkeydown = event => {
		if (event.key !== 'Enter' && event.key !== 'Escape') return;
		// The panel stays open, and no marker opens
		event.stopPropagation();
		event.preventDefault();
		if (event.key === 'Enter') goFrom(field);
		else field.blur();
	};
}
if (canCopy) {
	view.canvas.addEventListener('pointerdown', event => {
		pressed = event.button === 2 ? [event.clientX, event.clientY] : null;
	});
	view.canvas.addEventListener('pointerup', event => {
		if (event.button !== 2 || !pressed || Math.hypot(event.clientX - pressed[0], event.clientY - pressed[1]) > STILL) return;
		offer(event.clientX, event.clientY);
	});
	const close = ({ target }) => {
		if (!spot.contains(target)) spot.hidden = true;
	};
	addEventListener('pointerdown', close, true);
	addEventListener('wheel', close, { capture: true, passive: true });
	addEventListener('keydown', event => {
		if (event.key !== 'Escape' || spot.hidden) return;
		spot.hidden = true;
		// The panel stays open
		event.stopPropagation();
	}, true);
}
let nextTime = 0;
view.afterPicture.push(() => {
	nextTime ||= setTimeout(() => {
		nextTime = 0;
		later();
	}, SELDOM);
});
renew();
box.hidden = false;
// Only once the map is there, as nothing waits for it
knowLand().then(part => {
	ground = part;
	later();
});
// What measures loads with the first click, and takes the button over
ruler.onclick = () => import('./measure.js').then(({ start }) => start()).catch(error => console.warn(error));
ruler.hidden = false;
