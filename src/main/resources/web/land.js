// Finds the land under a point of the window, and tells modules where the map was clicked.
//
// It must not import view.js, as index.html loads it early. The view is there before anybody can call this.
import { BOTTOM, GROUND, ROOFS } from './heights.js';

/** No land is higher than this. */
const HIGHEST = 320;
/** So many looks along the line from the eye find the land it meets first, and so many more find where. */
const LOOKS = 200, CLOSER = 10;

/** In free flight whatever is so close is known to the block, and everything else only as well as heights are. */
const CLOSE = 200;

/** A hand that moved further, or stayed longer, did not click. In pixels and milliseconds. */
const STILL = 6, BRIEF = 500;
const TRY_AGAIN = 5000;

let ground = null, loading = null;

/** Loads what knows the land itself. Without it hills count as lower than they are, as GROUND lies deep inside them. */
export const knowLand = () => loading ??= bringLand();

async function bringLand() {
	for (;;) {
		try {
			ground = await import('./marker-ground.js');
			return ground;
		} catch (error) {
			console.warn(error);
			await new Promise(done => setTimeout(done, TRY_AGAIN));
		}
	}
}

/** Tells whether a place with this height is inside the land, as far as heights are here. */
function landNow() {
	if (!ground) return (x, height, z) => height < view.heightAt(x, z, GROUND);
	const { kind, sea } = view.about;
	let land;
	view.whenHeights([], heights => {
		land = ground.insideLandOf(heights, kind === 'floating' ? BOTTOM : sea);
	});
	return land;
}

/** The x and z of the land under a point of the window, also on hills. Buildings do not count, unless the
 * camera is under a roof itself or flies freely close to them. Null in the sky. */
export function placeAt(clientX, clientY) {
	// Around a planet one comes back to the same places
	const onMap = ([x, z]) => [view.cam.nearest(x, view.about.middle[0]), z];
	if (view.cam.flight && view.cam.d < CLOSE) {
		const [x, y, z] = view.eye(), met = view.cam.blocks.firstOn([onMap([x, z])[0], y + BOTTOM, z], view.ray(clientX, clientY), 0);
		if (met) return onMap([met[0], met[2]]);
	}
	const ground = view.ground(clientX, clientY);
	// From so far away that the world is a ball hills do not matter
	if (!ground || view.cam.ball) return ground && onMap(ground);
	const isInLand = landNow(), eye = view.eye(), to = [ground[0], view.cam.y - BOTTOM, ground[1]];
	const at = share => eye.map((from, i) => from + (to[i] - from) * share);
	const shareAt = height => (height - BOTTOM - eye[1]) / (to[1] - eye[1]);
	// Under a roof the heights of the land are of no use, as it counts as higher than the floor
	const [eastOfEye, southOfEye] = onMap([eye[0], eye[2]]);
	if (eye[1] + BOTTOM < view.heightAt(eastOfEye, southOfEye, ROOFS)) {
		const direction = to.map((v, i) => v - eye[i]), met = view.cam.blocks.firstOn([eastOfEye, eye[1] + BOTTOM, southOfEye], direction);
		if (met) return onMap([met[0], met[2]]);
	}
	const isInside = share => {
		const [x, y, z] = at(share);
		const [east, south] = onMap([x, z]);
		return isInLand(east, y + BOTTOM, south);
	};
	let above = Math.max(0, shareAt(HIGHEST)), step = (shareAt(BOTTOM) - above) / LOOKS;
	for (let i = 0; i < LOOKS; i++, above += step) {
		if (!isInside(above + step)) continue;
		for (let j = 0; j < CLOSER; j++) {
			step /= 2;
			if (!isInside(above + step)) above += step;
		}
		const [x, , z] = at(above + step);
		return onMap([x, z]);
	}
	return onMap(ground);
}

const hearers = [];
/** Hears of clicks that nobody else took. */
let last = null;
let hand = null;

/**
 * Calls `hear` with { x, y, z } whenever somebody clicks or taps the map, but not a marker or a player. When it returns true
 * the click was meant for it: nobody else hears of it, and the panel stays open.
 */
export function onClick(hear) {
	hearers.push(hear);
	listen();
}

/** Calls `hear` with every click on the map that was meant for nobody else, also not for a marker or a player. There is only one like this. */
export function onOtherClick(hear) {
	last = hear;
	listen();
}

let isListening = false;

function listen() {
	if (isListening) return;
	isListening = true;
	// Markers and players listen to the canvas, and the panel to the window. In between it is known whose the click is
	document.addEventListener('pointerdown', press);
	document.addEventListener('pointerup', release);
	// where.js tells heights with it too, so it comes in any case
	knowLand();
}

/** The height that where.js would tell, as far as heights are here. */
export function heightAt(x, z) {
	let height = view.heightAt(x, z, GROUND);
	if (ground) {
		view.whenHeights([], heights => {
			height = Math.round(ground.steepLandOf(heights)(x, z));
		});
	}
	// No heights are here yet when somebody clicks a globe. Without a number the camera would be lost
	return Number.isFinite(height) ? height : view.about.sea;
}

function press({ isPrimary, button, ctrlKey, target, clientX, clientY, timeStamp }) {
	// With ctrl it is a right click on a Mac. A second finger means that none of them taps
	const mayClick = isPrimary && button === 0 && !ctrlKey && target === view.canvas;
	hand = mayClick ? { x: clientX, y: clientY, since: timeStamp } : null;
}

function release(event) {
	if (!hand || !event.isPrimary) return;
	const { x, y, since } = hand;
	hand = null;
	if (event.defaultPrevented || event.timeStamp - since > BRIEF) return;
	if (Math.hypot(event.clientX - x, event.clientY - y) > STILL) return;
	const place = placeAt(x, y);
	if (!place) return;
	const [east, south] = place, spot = { x: east, y: heightAt(Math.floor(east), Math.floor(south)), z: south };
	if (hearers.some(hear => hear(spot) === true)) return event.preventDefault();
	if (!last) return;
	last(spot);
	event.preventDefault();
}
