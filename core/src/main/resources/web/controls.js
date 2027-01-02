// Mouse, fingers, keys and buttons.
import { lead } from './lead.js';
import { touch, wake } from './redraw.js';
import { settings } from './settings.js';
import { shareOf, Spring } from './spring.js';
import { leadOf, nextDistance, travel } from './travel.js';
import { TwoFingers } from './two-fingers.js';

const DEGREES_PER_PIXEL = .3;
/** How many blocks a held key moves per millisecond, for each block of distance. */
const KEY_SPEED = .0012, KEY_TURN = .08;
/** How long the map takes to get going with a key, and to come to rest after it, in milliseconds. */
const KEY_START = 50, KEY_STOP = 80;
/** The keys that do the same as the buttons, and what is left of each step while one is held and comes many times a second. */
const ZOOM_KEYS = { '+': .5, '=': .5, '-': 2 }, HELD = .15;
/** How fast buttons and keys zoom and lean, and how fast the wheel zooms, see spring.js. */
const PACE = 100, WHEEL_PACE = 80;
/** Below so many pixels at a time it is a touchpad, which moves smoothly by itself and only needs its steps rounded off. */
const NOTCH = 40, TOUCHPAD_PACE = 20;
/** What is further away than so many times the camera's distance does not stay under the pointer: there a pixel is a long way. */
const HORIZON = 9;
const KEYS = { forward: ['w', 'arrowup'], back: ['s', 'arrowdown'], left: ['a', 'arrowleft'], right: ['d', 'arrowright'], up: [' '], down: ['shift'] };
/** A finger that only taps slips about this far, in pixels. */
const SLIP = 6;
/** How long the map glides on after a hand has thrown it, in milliseconds, and how much longer a ball does. */
const GLIDE = 160, BALL_GLIDE = 440;
/** A ball glides on by no more than this share of the window, or a quick flick would spin it all the way around. */
const FARTHEST_GLIDE = .5;
/** How far the camera leans in 3D, and to look at one place, in degrees. Up to FLAT_TO it is flat. */
const ANGLED = 55, LOW = 66, FLAT_TO = 15;
/** From farther away than FAR nobody sees that anything is 3D, so it comes as near as NEAR. One place is looked at from CLOSE. In blocks. */
const FAR = 900, NEAR = 420, CLOSE = 200;
/** How much more the compass turns and leans the map than a hand on the map does. */
const COMPASS_TURNS = 2.7, COMPASS_LEANS = 1.7;
const between = (value, least, most) => Math.min(most, Math.max(least, value));

/** Gets going and comes to rest, instead of starting and stopping at once. */
function follow(pull, wanted, dt) {
	const next = pull + (wanted - pull) * shareOf(dt, wanted ? KEY_START : KEY_STOP);
	return wanted || Math.abs(next) > .01 ? next : 0;
}

/**
 * Safari takes a pinch for its overview of tabs, and a swipe for going back, unless the page says at once that a finger is
 * its own. That also takes away the clicks of fingers, so whoever waits for taps on the map listens to pointers.
 */
function claimFingers(canvas) {
	for (const kind of ['touchstart', 'touchmove']) {
		canvas.addEventListener(kind, event => event.cancelable && event.preventDefault(), { passive: false });
	}
	// Also when one of two fingers is on a button. Only Safari has these.
	for (const kind of ['gesturestart', 'gesturechange']) {
		document.addEventListener(kind, event => event.preventDefault(), { passive: false });
	}
}

export class Controls {
	#canvas;
	#camera;
	#flat = document.querySelector('#flat');
	#solid = document.querySelector('#solid');
	#fly = document.querySelector('#fly');
	#compass = document.querySelector('#compass');
	#needle = this.#compass.firstElementChild;
	/** How the needle stands. */
	#pointed = '';
	/** Somebody wants to fly freely, and it begins with the next frame in which nothing else moves the camera: its class, see free-flight.js. */
	#takesOff = null;
	#keys = new Set();
	/** How the camera should lean and turn, or null. */
	#goal = null;
	#leaning = new Spring(PACE);
	#turning = new Spring(PACE);
	/** Where it zooms to: { distance, at }, with the point of the window that keeps its place, or null for the middle. */
	#zoom = null;
	#zooming = new Spring(PACE);
	/** How the keys move the map: ahead, to the right, round, and up in free flight, each between -1 and 1. */
	#pull = [0, 0, 0, 0];
	#speed = [0, 0];
	#lastMove = 0;
	#dragged = 0;
	#onPan;
	#onRest;
	#two = null;
	/** Whether free flight went on in the last frame. */
	#wasGoing = false;
	/** The place that a zoom keeps under a point of the window, and how the camera was then: { place, at, x, z, p, r }. */
	#kept = null;
	/** Zooms towards the middle of the picture instead of the pointer. */
	keepsMiddle = false;
	/** Fingers on the map, or the mouse while its button is down: where each was last. */
	hands = new Map();

	/**
	 * @param onRest is called when the last movement of a hand is over
	 * @param onPan is called when a hand or a key moves the map to another place
	 */
	constructor(canvas, camera, onRest, onPan) {
		this.#canvas = canvas;
		this.#camera = camera;
		this.#onPan = onPan;
		this.#onRest = onRest;
		this.#flat.onclick = () => {
			this.land();
			this.#lean(0, 0);
		};
		this.#solid.onclick = () => {
			if (this.land()) return;
			this.#lean(ANGLED, camera.r || 30);
			if (camera.d > FAR) this.#zoomBy(NEAR / camera.d);
		};
		document.querySelector('#leave').onclick = () => this.land();
		this.#listenToCompass();
		this.#fly.onclick = () => {
			// So that the address hears of it as soon as the camera is up there
			this.#wasGoing = true;
			this.fly().catch(error => console.warn(error));
		};
		for (const button of document.querySelectorAll('[data-zoom]')) button.onclick = () => this.#zoomBy(+button.dataset.zoom);
		canvas.oncontextmenu = event => event.preventDefault();
		claimFingers(canvas);
		canvas.onpointerdown = event => this.#grab(event);
		canvas.onpointermove = event => this.#drag(event);
		canvas.onpointerup = canvas.onpointercancel = event => {
			this.#release(event);
			onRest();
		};
		canvas.addEventListener('wheel', event => {
			event.preventDefault();
			// Two fingers on a touchpad arrive as a wheel with the ctrl key held down, except in Safari
			const isNotch = Math.abs(event.deltaY) >= NOTCH, speed = isNotch ? (settings.about.wheelSpeed ?? 100) / 100 : 1;
			const factor = Math.exp(between(event.deltaY, -60, 60) * (event.ctrlKey ? .01 : .0035) * speed);
			if (event.ctrlKey && !isNotch) this.zoom(factor, event.clientX, event.clientY);
			else this.#zoomBy(factor, [event.clientX, event.clientY], isNotch ? WHEEL_PACE : TOUCHPAD_PACE);
		}, { passive: false });
		// Safari tells of two fingers on a touchpad in its own way. Fingers on a screen come as pointers as well
		let scale = 1;
		canvas.addEventListener('gesturestart', () => scale = 1);
		canvas.addEventListener('gesturechange', event => {
			if (!this.hands.size && event.scale > 0) this.zoom(scale / event.scale, event.clientX, event.clientY);
			scale = event.scale;
		});
		addEventListener('keydown', event => {
			if (event.metaKey || event.ctrlKey || /INPUT|TEXTAREA/.test(event.target.tagName)) return;
			if (ZOOM_KEYS[event.key]) this.#zoomBy(ZOOM_KEYS[event.key] ** (event.repeat ? HELD : 1));
			if (event.key === ' ' && camera.flight) {
				const { target } = event;
				// Whoever finds buttons with the keyboard presses them with it. With a mouse the last one would go on and off
				if (target !== this.#fly && target.matches(':focus-visible')) return;
				event.preventDefault();
				if (target !== document.body) target.blur();
			}
			this.#keys.add(event.key.toLowerCase());
		});
		addEventListener('keyup', event => this.#keys.delete(event.key.toLowerCase()));
		addEventListener('blur', () => this.#keys.clear());
		settings.onChange(() => this.showButtons());
		this.showButtons();
	}

	#lean(p, r) {
		this.#goal = { p, r };
		touch();
	}

	/** Glides to a place and leans and turns on the way: x, z, distance, pitch and turn, as in addresses. */
	goTo([x, z, d, p, r]) {
		travel.to(x, z, d);
		this.#lean(p, r);
	}

	/** Looks at one place from close by. @param isLed whether it is about whoever the camera may follow. Then it goes on with them */
	lookAt([x, z], isLed = false) {
		const camera = this.#camera, d = Math.min(camera.d, CLOSE);
		if (!isLed) lead.stop();
		if (!lead.isTaken) return this.goTo([x, z, d, LOW, camera.r || 30]);
		this.#lean(LOW, camera.r || 30);
		this.#zoomBy(d / camera.d);
	}

	/** A click turns the map north, and when it is there, flat. Dragged, the compass turns and leans the map: that takes only one hand. */
	#listenToCompass() {
		const compass = this.#compass, camera = this.#camera;
		let from = null, isDragged = false;
		compass.onpointerdown = event => {
			from = [event.clientX, event.clientY];
			isDragged = false;
			compass.setPointerCapture(event.pointerId);
		};
		compass.onpointermove = ({ clientX, clientY }) => {
			if (!from) return;
			const dx = clientX - from[0], dy = clientY - from[1];
			if (!isDragged && Math.hypot(dx, dy) < SLIP) return;
			isDragged = true;
			from = [clientX, clientY];
			this.#swing(dx * COMPASS_TURNS, dy * COMPASS_LEANS);
		};
		compass.onpointerup = compass.onpointercancel = () => {
			from = null;
			if (isDragged) this.#onRest();
		};
		compass.onclick = event => {
			// The keyboard clicks too, and drags nothing
			if (isDragged && event.detail) return;
			const isNorth = Math.abs((camera.r % 360 + 540) % 360 - 180) < 1;
			this.#lean(isNorth ? 0 : camera.p, 0);
		};
	}

	#showNeedle() {
		const { p, r } = this.#camera, now = `rotateX(${Math.min(60, p * .8).toFixed(1)}deg) rotate(${r.toFixed(1)}deg)`;
		if (now === this.#pointed) return;
		this.#pointed = this.#needle.style.transform = now;
	}

	/** Not every world has all of them. */
	showButtons() {
		const camera = this.#camera;
		this.#flat.hidden = this.#solid.hidden = this.#compass.hidden = camera.isOnlyFlat;
		this.#fly.hidden = !camera.mayFly;
		if (!camera.mayFly) this.land();
		if (camera.isOnlyFlat) this.#stopLeaning();
		this.showPitch();
	}

	/** Marks the button that fits the camera. */
	showPitch() {
		const { flight, p } = this.#camera, now = flight ? this.#fly : p < FLAT_TO ? this.#flat : this.#solid;
		if (now.ariaPressed === 'true') return;
		// Then it says how to steer, and the compass, which leans the usual view, is not there
		document.documentElement.classList.toggle('flying', Boolean(flight));
		for (const button of [this.#flat, this.#solid, this.#fly]) button.ariaPressed = button === now;
	}

	/**
	 * Flies freely from now on. The camera takes off from where it is, once it leans and is near enough. Or it is up there already, as
	 * high as a link says.
	 */
	async fly(height = null) {
		const camera = this.#camera, wish = this.#takesOff = {}, { FreeFlight } = await import('./free-flight.js');
		// Somebody has chosen something else meanwhile
		if (this.#takesOff !== wish || camera.flight || !camera.mayFly) return;
		if (height !== null) {
			this.#takesOff = null;
			camera.flight = new FreeFlight(camera, height);
			this.showPitch();
			return touch();
		}
		this.#onPan();
		this.#takesOff = FreeFlight;
		if (camera.p < FLAT_TO) this.#goal = { p: ANGLED, r: camera.r || 30 };
		if (camera.d > camera.highest) this.#zoomBy(camera.highest / camera.d);
		touch();
	}

	#takeOff() {
		const camera = this.#camera;
		// On its way to a place somebody has clicked meanwhile, or the heights are not here yet
		if (this.#goal || this.#zoom || !camera.isSettled) return wake();
		this.#speed = [0, 0];
		this.#aim();
		camera.flight = new this.#takesOff(camera);
		this.#takesOff = null;
		this.showPitch();
	}

	/** Back from free flight to the land that it looks at. Says whether there was any. */
	land() {
		const { flight } = this.#camera;
		this.#takesOff = null;
		if (!flight) return false;
		flight.end();
		this.stop();
		this.showPitch();
		this.#onRest();
		return true;
	}

	stop() {
		this.#takesOff = null;
		this.stopZoom();
		this.#stopLeaning();
		this.#speed = [0, 0];
		this.#pull = [0, 0, 0, 0];
	}

	stopZoom() {
		this.#zoom = null;
		this.#zooming.stop();
	}

	#stopLeaning() {
		this.#goal = null;
		this.#leaning.stop();
		this.#turning.stop();
	}

	/** Goes on with whatever is moving. */
	move(dt) {
		this.#showNeedle();
		if (this.#goal) this.#approach(dt);
		if (this.#zoom) this.#comeCloser(dt);
		if (typeof this.#takesOff === 'function') this.#takeOff();
		this.#moveByKeys(dt);
		if (!this.hands.size && Math.hypot(...this.#speed) > .01) {
			this.#slide(this.#speed[0] * dt, this.#speed[1] * dt);
			this.#speed = this.#speed.map(speed => speed * Math.exp(-dt / (GLIDE + BALL_GLIDE * (this.#camera.ball?.amount ?? 0))));
		}
	}

	#approach(dt) {
		const camera = this.#camera, goal = { p: Math.min(this.#goal.p, camera.steepest), r: camera.turnWithin(this.#goal.r) }, turn = (goal.r - camera.r + 540) % 360 - 180;
		const lean = this.#leaning.move(goal.p - camera.p, dt, .05), rest = this.#turning.move(turn, dt, .05);
		camera.p = between(goal.p - lean, 0, camera.steepest);
		camera.r += turn - rest;
		if (!lean && !rest) {
			Object.assign(camera, goal);
			this.#goal = null;
		}
		touch();
		this.showPitch();
	}

	/** Zooms towards a point of the window, or the middle of the picture. Several clicks and notches add up. */
	#zoomBy(factor, at = null, pace = PACE) {
		if (this.#camera.flight) return this.#goAhead(factor, at);
		const camera = this.#camera, goal = this.#zoom?.distance ?? camera.d;
		// Who turns the wheel back does not have to wait for the rest of the way
		const isTooLate = at && (goal - camera.d) * (factor - 1) < 0 && (goal * factor - camera.d) * (factor - 1) < 0;
		let distance = (isTooLate ? camera.d : goal) * factor;
		// A flick on a touchpad asks for far more than anybody wants. It ends soon after the fingers do
		if (at) distance = between(distance, camera.d * Math.exp(-leadOf(pace)), camera.d * Math.exp(leadOf(pace)));
		this.#zoom = { distance: camera.reachable(distance), at };
		this.#zooming.pace = pace;
		touch();
	}

	#comeCloser(dt) {
		const camera = this.#camera, { distance, at } = this.#zoom;
		this.#goAway(nextDistance(this.#zooming, camera, distance, dt), at);
		if (camera.d !== camera.reachable(distance)) return;
		this.stopZoom();
		this.#onRest();
	}

	/** In free flight what zooms in goes towards a point of the window instead, or straight ahead. */
	#goAhead(factor, at) {
		const { clientWidth, clientHeight } = this.#canvas;
		this.#camera.flight.goAhead(-Math.log(factor), this.ray(...at ?? [clientWidth / 2, clientHeight / 2]));
	}

	#moveByKeys(dt) {
		const camera = this.#camera, isHeld = name => KEYS[name].some(key => this.#keys.has(key));
		const wanted = [isHeld('forward') - isHeld('back'), isHeld('right') - isHeld('left'), this.#keys.has('e') - this.#keys.has('q'),
			camera.flight ? isHeld('up') - isHeld('down') : 0];
		// Not while it only comes to rest, or it would end what somebody has started since
		if (wanted[0] || wanted[1]) this.#onPan();
		this.#pull = this.#pull.map((pull, i) => follow(pull, wanted[i], dt));
		const [ahead, aside, turn, up] = this.#pull;
		if (camera.flight) {
			camera.flight.move(dt, [ahead, aside, up]);
			// Nobody lets go of a hand then, so the address would never hear of it
			const isGoing = ahead || aside || turn || up || camera.flight.isGoing;
			if (this.#wasGoing && !isGoing) this.#onRest();
			this.#wasGoing = Boolean(isGoing);
		} else if (ahead || aside) {
			this.#aim();
			const step = camera.d * KEY_SPEED * dt;
			camera.x += (camera.forward[0] * ahead + camera.right[0] * aside) * step;
			camera.z += (camera.forward[2] * ahead + camera.right[2] * aside) * step;
			touch();
		}
		if (turn && !camera.isOnlyFlat) {
			camera.r += turn * dt * KEY_TURN;
			touch();
		}
	}

	#aim() {
		this.#camera.aim(this.#canvas.width, this.#canvas.height);
	}

	/** The place on the ground under a point of the window. */
	ground(clientX, clientY) {
		return this.#camera.groundAt(...this.#inPicture(clientX, clientY));
	}

	/** The direction from the camera through a point of the window. */
	ray(clientX, clientY) {
		return this.#camera.rayAt(...this.#inPicture(clientX, clientY));
	}

	#inPicture(clientX, clientY) {
		const { left, top } = this.#canvas.getBoundingClientRect();
		this.#aim();
		return [clientX - left, clientY - top, this.#canvas.clientWidth, this.#canvas.clientHeight];
	}

	/** Zooms at once, for fingers: they are smooth by themselves. The place under the pointer stays under it. */
	zoom(factor, clientX, clientY) {
		this.stopZoom();
		if (this.#camera.flight) return this.#goAhead(factor, [clientX, clientY]);
		this.#goAway(this.#camera.reachable(this.#camera.d * factor), [clientX, clientY]);
	}

	/** Changes the distance, while the place under a point of the window stays under it. */
	#goAway(distance, at) {
		const camera = this.#camera;
		if (!at || this.keepsMiddle) camera.d = distance;
		else this.#carry(at, at, () => camera.d = distance);
		touch();
	}

	/** Changes the camera so that the place under one point of the window is under another afterwards. Says whether that worked. */
	#carry(from, to, change) {
		const camera = this.#camera, isFromAfar = camera.isHeld || this.#keptNow(), before = this.#placeAt(from);
		const isNear = before && Math.hypot(before[0] - camera.x, before[1] - camera.z) < camera.d * HORIZON;
		change();
		const after = isNear && this.ground(...to);
		if (!after) return false;
		camera.x += before[0] - after[0];
		camera.z += before[1] - after[1];
		[camera.x, camera.z] = camera.within(camera.x, camera.z);
		this.#kept = isFromAfar ? this.#keep(before, to) : null;
		return true;
	}

	/**
	 * What a zoom keeps under a point of the window. All of a ball only spins, so a place in the north slips away from there at first.
	 * It is remembered until something else moves the camera, and comes back as soon as the ball may tip. It stays until the zoom ends
	 * near the ground, as the camera goes up and down with the hills on its way.
	 */
	#placeAt(at) {
		const kept = this.#keptNow();
		return kept && Math.hypot(kept.at[0] - at[0], kept.at[1] - at[1]) < 1 ? kept.place : this.ground(...at);
	}

	#keptNow() {
		const camera = this.#camera, kept = this.#kept;
		// At the edge of the world its place is rounded
		if (!kept || Math.hypot(kept.x - camera.x, kept.z - camera.z) > .01) return null;
		// All of a ball does not turn, however much fingers try to
		return camera.isHeld || kept.p === camera.p && kept.r === camera.r ? kept : null;
	}

	#keep(place, at) {
		const { x, z, p, r } = this.#camera;
		return { place, at, x, z, p, r };
	}

	#slide(dx, dy) {
		const camera = this.#camera;
		this.#aim();
		const across = 2 * camera.reach / camera.zoom / this.#canvas.clientHeight;
		const along = across / Math.max(.3, Math.cos(camera.lean * Math.PI / 180));
		// Near the poles of a whole planet it is a shorter way around
		camera.x -= (camera.right[0] * dx * across - camera.forward[0] * dy * along) / (camera.ball?.narrow ?? 1);
		camera.z -= camera.right[2] * dx * across - camera.forward[2] * dy * along;
		touch();
	}

	#swing(dx, dy) {
		if (this.#camera.isOnlyFlat) return;
		this.#camera.r += dx * DEGREES_PER_PIXEL;
		this.#camera.p = between(this.#camera.p - dy * DEGREES_PER_PIXEL, 0, this.#camera.steepest);
		this.#stopLeaning();
		touch();
		this.showPitch();
	}

	#grab(event) {
		this.#canvas.setPointerCapture(event.pointerId);
		this.hands.set(event.pointerId, [event.clientX, event.clientY]);
		this.#speed = [0, 0];
		if (!this.#camera.flight) this.#pull = [0, 0, 0, 0];
		this.#dragged = 0;
		this.#kept = null;
		this.#lastMove = event.timeStamp;
		this.#countFingers();
	}

	#drag(event) {
		const was = this.hands.get(event.pointerId);
		if (!was) return;
		const is = [event.clientX, event.clientY], dx = is[0] - was[0], dy = is[1] - was[1], { flight } = this.#camera, before = [...this.hands.values()];
		this.hands.set(event.pointerId, is);
		// The wheel still turns, and the place goes along with the hand
		if (this.#zoom?.at) this.#zoom.at = is;
		if (flight) {
			const now = [...this.hands.values()], { clientHeight } = this.#canvas;
			if (now.length > 1) flight.carry(before, now, clientHeight);
			else flight.look(dx, dy, clientHeight);
		} else if (this.#two) {
			this.#moveByTwo();
		} else if (!this.#camera.isOnlyFlat && (event.buttons & 2 || event.ctrlKey || event.shiftKey)) {
			this.#swing(dx, dy);
		} else {
			this.#dragged += Math.hypot(dx, dy);
			if (this.#dragged > SLIP) this.#onPan();
			this.#slide(dx, dy);
			const ms = Math.max(4, event.timeStamp - this.#lastMove);
			this.#speed = [this.#speed[0] * .6 + dx / ms * .4, this.#speed[1] * .6 + dy / ms * .4];
		}
		this.#lastMove = event.timeStamp;
	}

	#countFingers() {
		this.#two = this.hands.size === 2 ? new TwoFingers([...this.hands.values()]) : null;
	}

	#moveByTwo() {
		const done = this.#two.move([...this.hands.values()]);
		if (!done) return;
		if (done.tilt !== undefined) return this.#camera.isOnlyFlat ? this.#slide(0, done.tilt) : this.#swing(0, done.tilt);
		const { from, to, zoom, turn } = done;
		const camera = this.#camera, change = () => {
			camera.d = camera.reachable(camera.d * zoom);
			if (!camera.isOnlyFlat) camera.r = camera.turnWithin(camera.r - turn);
		};
		this.stopZoom();
		if (turn) this.#stopLeaning();
		if (this.keepsMiddle) change();
		else if (!this.#carry(from, to, change)) this.#slide(to[0] - from[0], to[1] - from[1]);
		touch();
	}

	#release(event) {
		this.hands.delete(event.pointerId);
		this.#countFingers();
		// A hand that held still before it let go does not throw the map
		if (event.timeStamp - this.#lastMove > 60 || this.hands.size) this.#speed = [0, 0];
		if (!this.#camera.ball) return;
		const most = this.#canvas.clientHeight * FARTHEST_GLIDE / (GLIDE + BALL_GLIDE), share = Math.min(1, most / (Math.hypot(...this.#speed) || most));
		this.#speed = this.#speed.map(speed => speed * share);
	}
}
