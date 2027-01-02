// Glides the camera to a place, until it is there or somebody moves the map.
import { touch } from './redraw.js';
import { Spring } from './spring.js';

/** How fast the camera gets there, see spring.js. */
const PACE = 95;
/** What lies further away than this many times the camera's distance is skipped instead of flown over and loaded. */
const SKIP = 6;
/** Closer than this part of the distance is less than a pixel. */
const THERE = .0003, NEAR_ENOUGH = .001;
/** No zoom is faster than this, as a share of the distance in each millisecond: beyond it the eye sees a jump. */
const FASTEST = .004;

/** Moves the camera a little further with each frame. */
export class Flight {
	#x;
	#z;
	#distance;

	constructor(pace) {
		[this.#x, this.#z, this.#distance] = [0, 0, 0].map(() => new Spring(pace));
	}

	/** Goes on towards a place. Returns whether it is there. */
	moveTo(camera, wantedX, z, dt) {
		const x = camera.nearest(wantedX);
		const east = x - camera.x, south = z - camera.z, least = camera.d * THERE;
		const near = Math.min(1, camera.d * SKIP / Math.hypot(east, south));
		const left = [this.#x.move(east * near, dt, least), this.#z.move(south * near, dt, least)];
		camera.x = x - left[0];
		camera.z = z - left[1];
		return !left[0] && !left[1];
	}

	/** Goes on towards a distance. Returns whether it is there. */
	zoomTo(camera, wanted, dt) {
		camera.d = nextDistance(this.#distance, camera, wanted, dt);
		return camera.d === camera.reachable(wanted);
	}

	stop() {
		for (const spring of [this.#x, this.#z, this.#distance]) spring.stop();
	}
}

/** How far away the camera is after this frame. Each doubling takes as long as any other. */
export function nextDistance(spring, camera, wanted, dt) {
	const distance = camera.reachable(wanted), rest = Math.log(distance / camera.d), most = leadOf(spring.pace);
	const near = Math.min(most, Math.max(-most, rest));
	return distance * Math.exp(near - rest - spring.move(near, dt, NEAR_ENOUGH));
}

/** With this much ahead of it, as a logarithm, a spring of that pace goes as fast as a zoom may. */
export const leadOf = pace => 2 * pace * FASTEST;

const flight = new Flight(PACE);
let goal = null, lastDistance;

export const travel = {
	/** Called before it begins to move the camera. */
	onStart: () => {},
	/** Called when the camera is there. */
	onRest: () => {},
	/** Called when it is about to change how far away the camera is. */
	onZoom: () => {},

	/** @param distance how far the camera ends up from the place. Without one it stays as far as it is */
	to(x, z, distance = null) {
		// The camera would never come back from there
		if (!Number.isFinite(x + z)) return;
		this.onStart();
		// On the way already, it only takes a turn
		if (!goal) flight.stop();
		if (distance !== null) this.onZoom();
		goal = { x, z, distance };
		lastDistance = undefined;
		touch();
	},

	stop() {
		goal = null;
	},

	/** Moves the camera on, once for each frame. */
	move(camera, dt) {
		if (!goal) return;
		// Somebody zooms, and knows better
		if (lastDistance !== undefined && camera.d !== lastDistance) goal.distance = null;
		if (goal.distance !== null && flight.zoomTo(camera, goal.distance, dt)) goal.distance = null;
		lastDistance = camera.d;
		if (flight.moveTo(camera, ...camera.within(goal.x, goal.z), dt) && goal.distance === null) {
			goal = null;
			this.onRest();
		}
		touch();
	},
};
