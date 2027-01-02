// Measures on the map: each click adds a point, and a click on the first one closes the line. where.js loads this once
// somebody wants to. It goes on for as long as its part of the panel is open, and the points are still there afterwards.
import { placeAt } from './land.js';
import { smoothLandOf } from './marker-ground.js';
import { areaOf, blocksOf, cornersOf, isCrossed, isTooLong, lengthOf, placesOn, steepestOf } from './measure-line.js';
import { MeasurePicture } from './measure-picture.js';
import { panel } from './panel.js';
import { parts } from './parts.js';
import './view.js';

/** A hand that moved further, or stayed longer, did not click. In pixels and milliseconds. */
const STILL = 6, STILL_FINGER = 10, BRIEF = 500;
/** So near the first point a click closes the line, in pixels. */
const NEAR = 10, NEAR_FINGER = 22;
/** More points than this nobody sets by hand. */
const MOST = 500;
/** The chart is at least so many blocks high, and at least this part of its width. */
const FLAT = 8, FLATTEST = 200;
/** From this part of its height on it has room for two numbers above each other. */
const ROOM = .4;
/** Stands where there is no number to tell. */
const NONE = '\u2013';

const { canvas } = view, opener = document.querySelector('#ruler');
const box = document.createElement('section');
box.id = 'measure';
box.ariaLabel = say('measure', 'Measure');
box.innerHTML = `<header><strong></strong><button type="button"></button><button type="button"></button>
<button type="button" class="close"></button></header>
<dl aria-live="polite"><div><dt></dt><dd></dd></div><div><dt></dt><dd></dd></div><div><dt></dt><dd></dd></div></dl>
<figure><svg preserveAspectRatio="none" aria-hidden="true"><path/><path/></svg><span></span><span></span></figure>`;
const [undo, clear, close] = box.querySelectorAll('button'), [length, other, slope] = box.querySelectorAll('dd');
const [lengthName, otherName, slopeName] = box.querySelectorAll('dt'), chart = box.querySelector('svg'), [area, line] = chart.children;
const [highest, lowest] = box.querySelectorAll('span');
// Never as HTML, as anything may stand in the texts of the owner
box.querySelector('strong').textContent = say('measure', 'Measure');
undo.textContent = say('undo', 'Undo');
clear.textContent = say('clear', 'Clear');
close.ariaLabel = say('close', 'Close');
lengthName.textContent = say('length', 'Length');
slopeName.textContent = say('steepest', 'Steepest');
const picture = new MeasurePicture(canvas);

const isReady = new Promise(done => {
	const styles = document.createElement('link');
	styles.rel = 'stylesheet';
	styles.href = new URL('measure.css', import.meta.url);
	styles.onload = styles.onerror = done;
	// Before the styles of the owner, which have the last word
	document.querySelector('#own').before(styles);
});

let points = [], isClosed = false, world = view.about.id;
/** Stops listening. Null while nobody measures. */
let ending = null;
let hand = null, last = null, isByKeys = false;

const inBlocks = number => `${Math.round(number).toLocaleString(view.about.language ?? 'en')} ${Math.round(number) === 1 ? say('block', 'block') : say('blocks', 'blocks')}`;

/** Something about the line is different. */
function renew() {
	const corners = cornersOf(points, isClosed), places = isTooLong(corners) ? null : placesOn(corners), me = last = {};
	length.textContent = inBlocks(lengthOf(corners));
	otherName.textContent = isClosed ? say('area', 'Area') : say('height-difference', 'Height difference');
	// A line that crosses itself goes around some parts the other way, so there is no one area
	if (isClosed) other.textContent = isCrossed(points) ? NONE : inBlocks(areaOf(points));
	const drawn = places ?? corners;
	const showWith = isExact => known => {
		if (me !== last) return;
		const groundAt = smoothLandOf(known, view.about.sea), heights = drawn.map(([x, z]) => groundAt(x, z));
		picture.take(drawn.map(([x, z], i) => [x, heights[i], z]), points.map(([x, z]) => [x, groundAt(x, z), z]), isClosed);
		picture.draw();
		if (!isExact) {
			if (!isClosed) other.textContent = NONE;
			slope.textContent = NONE;
			return showChart([], heights);
		}
		const difference = points.length ? Math.round(heights.at(-1) - heights[0]) + 0 : 0;
		if (!isClosed) other.textContent = `${difference > 0 ? '+' : ''}${inBlocks(difference)}`.replace('-', '\u2212');
		slope.textContent = places ? `${points.length ? Math.round(steepestOf(places, heights) * 100) : 0}%` : NONE;
		showChart(places && points.length > 1 ? places : [], heights);
	};
	// The line is there at once, and what it tells of heights once those are here
	if (!view.whenHeights(blocksOf(drawn), showWith(true))) view.whenHeights([], showWith(false));
}

/** Draws how high the ground is along the line, from its start on the left to its end. */
function showChart(places, heights) {
	const isShown = places.length > 0, wide = places.at(-1)?.[2] ?? 1, least = Math.min(...heights), rise = Math.max(...heights) - least;
	// Hills are drawn higher than they are, but what is nearly flat should look so
	const high = Math.max(rise, FLAT, wide / FLATTEST), top = rise / high;
	const course = places.map(([, , along], i) => `${along},${high - heights[i] + least}`).join('L');
	chart.setAttribute('viewBox', `0 0 ${wide} ${isShown ? high : 1}`);
	line.setAttribute('d', isShown ? `M${course}` : '');
	area.setAttribute('d', isShown ? `M${course}V${high}H0Z` : '');
	highest.textContent = isShown ? Math.round(least + rise) : '';
	// Beside the highest place, and the lowest only where there is room for both
	highest.style.bottom = `calc(${top} * (100% - 1em))`;
	lowest.textContent = isShown && top > ROOM ? Math.round(least) : '';
}

function click(x, y, near) {
	if (isClosed || points.length >= MOST) return;
	if (points.length > 2 && picture.isAtFirst(x, y, near)) {
		isClosed = true;
		return renew();
	}
	// Where heights are still missing the place is a little off, and only with a view from the side
	const place = placeAt(x, y)?.map(at => Math.floor(at) + .5);
	if (!place || place.join() === points.at(-1)?.join()) return;
	points.push(place);
	renew();
}

function forget() {
	points = [];
	isClosed = false;
	renew();
}

function showMiddle(isShown) {
	isByKeys = isShown;
	picture.showMiddle(isShown);
}

/** Or Enter would press the button again, instead of adding a point. */
function goOnByKeys(button) {
	if (!button.matches(':focus-visible')) return;
	button.blur();
	showMiddle(true);
}

function draw() {
	// Coordinates mean another place in another world
	if (world !== view.about.id) {
		world = view.about.id;
		forget();
	}
	picture.draw();
}

/** All of these hear of a click before the map, markers and players do. */
function listen() {
	const control = new AbortController();
	const on = (kind, hear) => addEventListener(kind, hear, { capture: true, signal: control.signal });
	on('pointerdown', event => {
		const isClick = event.target === canvas && event.isPrimary && event.button === 0 && !event.ctrlKey;
		// A second finger means that none of them is a tap
		hand = isClick ? { x: event.clientX, y: event.clientY, since: event.timeStamp } : null;
	});
	on('pointermove', event => event.target === canvas && isByKeys && showMiddle(false));
	on('pointerup', event => {
		if (event.target !== canvas) return;
		// The panel would close
		event.preventDefault();
		const from = hand, isFinger = event.pointerType === 'touch', { clientX: x, clientY: y } = event;
		hand = null;
		if (!from || event.timeStamp - from.since > BRIEF || Math.hypot(x - from.x, y - from.y) > (isFinger ? STILL_FINGER : STILL)) return;
		click(x, y, isFinger ? NEAR_FINGER : NEAR);
	});
	on('pointercancel', () => {
		hand = null;
	});
	on('keydown', event => {
		if (event.target.closest?.('button, a, input, textarea')) return;
		if (event.key !== 'Escape' && !event.metaKey && !event.ctrlKey && !event.altKey) showMiddle(true);
		if (event.key !== 'Enter') return;
		// Not the nearest marker
		event.stopPropagation();
		if (!event.repeat) click(canvas.clientWidth / 2, canvas.clientHeight / 2, NEAR);
	});
	view.afterPicture.push(draw);
	return () => {
		control.abort();
		view.afterPicture.splice(view.afterPicture.indexOf(draw), 1);
	};
}

/** Whatever opens or closes the panel begins and ends it. */
function follow(open) {
	if ((open === box) === (ending !== null)) return;
	if (ending) {
		ending();
		ending = null;
		// Its own button is in a box that is closed by now
		if (!open && isByKeys) document.querySelector('#looks').focus();
	} else {
		ending = listen();
		// Or Enter would close it again, instead of adding a point
		const last = document.activeElement, hadKeys = last.matches(':focus-visible');
		last.blur();
		showMiddle(hadKeys);
		draw();
	}
	canvas.classList.toggle('measuring', ending !== null);
	picture.show(ending !== null);
}

panel.join(opener, box);
panel.listeners.push(follow);
parts.claims.push(() => ending !== null);
undo.onclick = () => {
	if (isClosed) isClosed = false;
	else points.pop();
	renew();
	goOnByKeys(undo);
};
clear.onclick = () => {
	forget();
	goOnByKeys(clear);
};
close.onclick = () => panel.close();
renew();

/** @param from the x and z of the first point of a new line. Without it the one from before goes on */
export async function start(from) {
	await isReady;
	panel.open(box);
	if (!from) return;
	forget();
	points.push(from);
	renew();
}
