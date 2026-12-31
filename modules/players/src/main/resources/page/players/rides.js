// What players ride: where the little people sit on it, how large it is drawn and how it moves. mount-models.js has its boxes, and
// mount-painter.js, which loads once one is near, draws it.
//
// A mount and its riders are drawn larger together, around its feet, so nobody slides off or sinks in.
import { roster } from './roster.js';

/** How far the bottom of the world lies below 0. */
const BOTTOM = 64;
/** Whoever sits has the feet this far below the seat. */
const FEET = .6;
/** Turning, and beginning and ending to move, takes about this long, in milliseconds. */
const SOFT = 120;
/** Slower than this, in blocks a second, nothing moves. */
const STANDING = .2;
const CIRCLE = 2 * Math.PI;

const TENTACLES = Array.from({ length: 9 }, (_, i) => i);

/**
 * By the kinds that the server names. A kind that is missing here is not drawn, and its riders look as they always did.
 *
 * seats: where they are from the feet of the mount, to its left, up and ahead, by their numbers.
 * high:  how high the highest rider is, which says how large all of it is drawn.
 * steps: how far its legs swing for each block, and at most in a second.
 * fast:  at this speed in blocks a second they swing as far as they go.
 * leads: whether riders look where it goes, and only turn their heads.
 * shadow: how wide its shadow is to each side, or 0 for what flies or swims.
 * turns: how its parts are turned, from the place in a step and how much it moves, between 0 and 1.
 */
export const KINDS = {
	'happy-ghast': {
		seats: [[0, 4, 1.7], [-1.7, 4, 0], [0, 4, -1.7], [1.7, 4, 0]],
		high: 5.3, steps: [Infinity, 6], fast: 2, leads: true, shadow: 0,
		turns: (step, moving) => Object.fromEntries(TENTACLES.map(i => [`tentacle${i}`, [.4 + .2 * Math.sin(step + i) * moving, 0, 0]])),
	},
};

/** Turns something from its own directions into those of the world. */
const turned = ([x, y, z], turn) => [x * Math.cos(turn) + z * Math.sin(turn), y, z * Math.cos(turn) - x * Math.sin(turn)];

/** The shortest way from one direction to another, in radians. */
export const between = (from, to) => {
	const way = to - from;
	return way - Math.round(way / CIRCLE) * CIRCLE;
};

export class Ride {
	/** Where its feet are, with heights as the picture counts them, and the way it looks, in radians from south to east. */
	at = [0, 0, 0];
	turn;
	/** How many times larger than it is it is drawn. */
	scale = 1;
	/** Whether the camera is close enough to see more than pins. */
	isNear = false;
	#step = 0;
	#moving = 0;
	#steppedAt = null;

	constructor(mount) {
		this.mount = mount;
		this.kind = KINDS[mount.kind];
		this.turn = this.#wanted;
	}

	/** The game counts degrees from south to west. */
	get #wanted() {
		return -this.mount.turn * Math.PI / 180;
	}

	/** Goes to where it is now. */
	step(now) {
		const [x, y, z] = this.mount.at(now), last = this.at, passed = now - this.#steppedAt;
		this.at = [x, y + BOTTOM, z];
		if (this.#steppedAt === null || passed > 1000) {
			this.turn = this.#wanted;
			this.#moving = 0;
		} else if (passed > 0) {
			const share = 1 - Math.exp(-passed / SOFT), speed = Math.hypot(...this.at.map((value, i) => value - last[i])) / passed * 1000;
			const { steps: [each, most], fast } = this.kind, isMoving = speed > STANDING;
			this.#moving += ((isMoving ? Math.min(1, speed / fast) : 0) - this.#moving) * share;
			if (this.#moving < .01 && !isMoving) this.#moving = 0;
			this.#step = (this.#step + Math.min(isMoving ? speed * each : 0, most) * passed / 1000) % (CIRCLE * 100);
			const rest = between(this.turn, this.#wanted);
			this.turn += Math.abs(rest) < .01 ? rest : rest * share;
		} else {
			return;
		}
		this.#steppedAt = now;
	}

	/** @param larger how many times larger a player on foot would be drawn there, @param isNear whether they would be drawn at all */
	see(larger, isNear) {
		this.isNear = isNear;
		// The higher all of it is, the less it takes to be seen
		this.scale = Math.max(1, larger / Math.sqrt(this.kind.high / 1.875));
	}

	/** Where the feet of whoever sits there are, with heights as the picture counts them. */
	seat(number) {
		const [x, y, z] = this.kind.seats[number] ?? this.kind.seats[0];
		return turned([x, y - FEET, z], this.turn).map((value, i) => this.at[i] + value * this.scale);
	}

	/** How its parts are turned, see mount-models.js. */
	get turns() {
		return this.kind.turns(this.#step, this.#moving);
	}

	/** Whether it will look different in the next picture. */
	get isMoving() {
		return this.mount.isGliding(this.#steppedAt) || this.#moving > 0 || Math.abs(between(this.turn, this.#wanted)) > .004;
	}

	/** Another picture is needed when this changed. */
	get look() {
		return [...this.at, this.turn, this.#step, this.#moving, this.mount.look].join();
	}
}

let painter = null, isLoading = false;
/** By what the roster has of them. */
let rides = new Map();

/** By the players on them, each as its ride and the number of the seat. Only what this version can draw. */
export function findRides() {
	const now = new Map(), riders = new Map();
	for (const mount of roster.mounts) {
		if (!KINDS[mount.kind]) continue;
		const ride = rides.get(mount) ?? new Ride(mount);
		now.set(mount, ride);
		for (const { player, seat } of mount.riders) if (player) riders.set(player, { ride, seat });
	}
	rides = now;
	return riders;
}

/** Whether all that is needed to draw it is here. What is missing is sent for, and `tell` is called when something came. */
export function canDrawRide(ride, tell) {
	if (!painter && !isLoading) load(tell);
	return painter?.isReady(ride) ?? false;
}

async function load(tell) {
	isLoading = true;
	try {
		const { makeMountPainter } = await import('./mount-painter.js');
		painter = await makeMountPainter(view.gl, tell);
		tell();
	} catch (error) {
		// Riders sit in the air instead
		console.warn(error);
	}
}

/** Draws them all. `depth` is what `view.moving` gets. */
export function drawRides(all, camera, depth) {
	painter?.draw(all, camera, depth);
}
