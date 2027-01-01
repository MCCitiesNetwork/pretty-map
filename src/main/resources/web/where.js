// Tells the coordinates under the mouse, and how high the ground is there. Without a mouse, or while it is not on the map, those
// in the middle of the picture. A click on the map with the right button offers to copy those of that place.
import { clear, copyFrom, tell, written } from './coordinates.js';
import { BOTTOM } from './heights.js';
import { knowLand, placeAt } from './land.js';
import { settings } from './settings.js';
import './view.js';

/** With the right button down the mouse turns the map. When it moved further than this, in pixels, it did not click. */
const STILL = 6;
/** Space between what is offered and the edge of the window. */
const EDGE = 12;

const box = document.querySelector('#where'), numbers = [...box.children], spot = document.querySelector('#spot');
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
		if (await copyFrom(spot, written(place))) spot.hidden = true;
	};
	spot.hidden = false;
	// Not over the edge of the window
	spot.style.left = `${Math.min(x, innerWidth - spot.offsetWidth - EDGE)}px`;
	spot.style.top = `${Math.min(y, innerHeight - spot.offsetHeight - EDGE)}px`;
}

function renew() {
	waiting = 0;
	// On a phone, and where the owner hides them
	if (!box.getClientRects().length) return;
	const [x, z] = shown();
	[x, heightOf(x, z) ?? '', z].forEach((number, i) => {
		if (numbers[i].textContent !== String(number)) numbers[i].textContent = number;
	});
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
view.afterPicture.push(later);
settings.onChange(later);
box.hidden = false;
renew();
// Only once the map is there, as nothing waits for it
knowLand().then(part => {
	ground = part;
	later();
});
/** Measures on the map, from a place if there is one. What does that loads with the first click, and takes the button over. */
export const measure = from => import('./measure.js').then(({ start }) => start(from)).catch(error => console.warn(error));
ruler.onclick = () => measure();
ruler.hidden = false;
