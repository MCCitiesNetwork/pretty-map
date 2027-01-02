// What players ride: where the little people sit on it, how large it is drawn and how it moves. mount-models.js has its boxes, and
// mount-painter.js, which starts once one is near, draws it.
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
/** What walks like the game's animals: so far for each block and at most in a second, both in radians, and its fastest walk. */
const WALK = { steps: [2.66, 13.3], fast: 5 };
/** Legs that stand across from each other go together. @param front how far those in front swing, in radians, @param hind the others */
const walk = (front, hind = front) => (step, moving) => {
	const swing = Math.cos(step) * moving;
	return {
		right_front_leg: [-front * swing, 0, 0], left_front_leg: [front * swing, 0, 0],
		right_hind_leg: [hind * swing, 0, 0], left_hind_leg: [-hind * swing, 0, 0],
	};
};
const ROW = { steps: [Infinity, 7.85], fast: 2 };
/** Both paddles go around together, and rest where they are when the boat does. */
const row = step => {
	const up = -1.0472 + .7854 * (Math.sin(-step) + 1) / 2, back = -Math.PI / 4 + Math.PI / 2 * (Math.sin(1 - step) + 1) / 2;
	return { left_paddle: [up, back, .1963], right_paddle: [up, Math.PI - back, .1963] };
};
const still = () => ({});
/** Boats, and rafts, which lie higher: the seat of one alone, those of the first and the second of two, and that before a chest. */
const boat = high => ({
	seats: [[0, high, 0], [0, high, .2], [0, high, -.6], [0, high, .15]], high: 1.875, ...ROW, leads: true, shadow: 0, afloat: .45, turns: row,
});
/** @param up how high the seat is, @param wide how wide its shadow */
const horse = (up, wide) => ({ seats: [[0, up, 0]], high: up + 1.2, ...WALK, leads: true, shadow: wide, hasNeck: true, turns: walk(.8, .5) });
const camel = (up, turns) => ({ seats: [[0, up, .5], [0, up, .5], [0, up, -.7]], high: up + 1.2, ...WALK, leads: true, shadow: .9, hasNeck: true, turns });

/**
 * By the kinds that the server names. A kind that is missing here is not drawn, and its riders look as they always did.
 *
 * seats: where they are from the feet of the mount, to its left, up and ahead, by their numbers.
 * high:  how high the highest rider is, which says how large all of it is drawn.
 * steps: how far it gets in a step for each block, and at most in a second, in radians.
 * fast:  at this speed in blocks a second they swing as far as they go.
 * leads: whether riders look where it goes, and only turn their heads.
 * shadow: how wide its shadow is to each side, or 0 for what flies, swims or lies flat.
 * afloat: so many blocks of it may be below the water and show all the same, as nobody sees water inside a boat.
 * hasNeck: whether its head can stand before that of a rider, who is not hidden by that.
 * turns: how its parts are turned, from the place in a step and how much it moves, between 0 and 1.
 */
export const KINDS = {
	'happy-ghast': {
		seats: [[0, 4, 1.7], [-1.7, 4, 0], [0, 4, -1.7], [1.7, 4, 0]],
		high: 5.3, steps: [Infinity, 6], fast: 2, leads: true, shadow: 0,
		turns: (step, moving) => Object.fromEntries(TENTACLES.map(i => [`tentacle${i}`, [.4 + .2 * Math.sin(step + i) * moving, 0, 0]])),
	},
	boat: boat(.1875),
	raft: boat(.5),
	minecart: { seats: [[0, .1875, 0]], high: 1.875, ...WALK, leads: false, shadow: .9, turns: still },
	cushion: { seats: [[0, .25, 0]], high: 1.875, ...WALK, leads: false, shadow: 0, turns: still },
	pig: { seats: [[0, .869, 0]], high: 2.1, ...WALK, leads: true, shadow: .9, turns: walk(1.4) },
	strider: {
		seats: [[0, 1.7, 0]], high: 2.9, steps: [3, 15], fast: 1.25, leads: true, shadow: .65,
		turns: (step, moving) => ({ left_leg: [.5 * Math.sin(step) * moving, 0, 0], right_leg: [-.5 * Math.sin(step) * moving, 0, 0] }),
	},
	llama: { seats: [[0, 1.37, -.3]], high: 2.6, ...WALK, leads: true, shadow: .9, hasNeck: true, turns: walk(1.4) },
	horse: horse(1.444, 1),
	donkey: horse(1.113, .9),
	mule: horse(1.213, .9),
	'skeleton-horse': horse(1.319, .9),
	'zombie-horse': horse(1.319, .9),
	camel: camel(2, (step, moving) => {
		const swing = .39 * Math.cos(step * .63) * moving;
		return { right_front_leg: [swing, 0, 0], right_hind_leg: [swing, 0, 0], left_front_leg: [-swing, 0, 0], left_hind_leg: [-swing, 0, 0] };
	}),
	'sitting-camel': camel(.77, still),
};

/** Turns something from its own directions into those of the world. */
const turned = ([x, y, z], turn) => [x * Math.cos(turn) + z * Math.sin(turn), y, z * Math.cos(turn) - x * Math.sin(turn)];

/**
 * What swims is drawn a little closer to the eye than it is, and as much smaller, so that it looks the same and the water is behind it.
 *
 * @param blocks how deep it may lie, @param feet where it is from the eye. Returns how many times closer
 */
export const closerBy = (blocks, feet) => 1 - blocks / Math.max(1, blocks, Math.hypot(...feet));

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
	/** How far it points up, towards where its x points, in radians. */
	tilt;
	#step = 0;
	#moving = 0;
	#steppedAt = null;

	constructor(mount) {
		this.mount = mount;
		this.kind = KINDS[mount.kind];
		this.turn = this.#wanted;
		this.tilt = this.#slope;
	}

	get #slope() {
		return this.mount.tilt * Math.PI / 180;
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
			this.tilt = this.#slope;
			this.#moving = 0;
		} else if (passed > 0) {
			const share = 1 - Math.exp(-passed / SOFT), speed = Math.hypot(...this.at.map((value, i) => value - last[i])) / passed * 1000;
			const { steps: [each, most], fast } = this.kind, isMoving = speed > STANDING;
			this.#moving += ((isMoving ? Math.min(1, speed / fast) : 0) - this.#moving) * share;
			if (this.#moving < .01 && !isMoving) this.#moving = 0;
			this.#step = (this.#step + Math.min(isMoving ? speed * each : 0, most) * passed / 1000) % (CIRCLE * 100);
			const rest = between(this.turn, this.#wanted);
			this.turn += Math.abs(rest) < .01 ? rest : rest * share;
			const slope = this.#slope - this.tilt;
			this.tilt += Math.abs(slope) < .01 ? slope : slope * share;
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

	/** How many times closer it is drawn. @param camera with the picture to be drawn */
	closer(camera) {
		return this.kind.afloat ? closerBy(this.kind.afloat * this.scale, camera.from(...this.at)) : 1;
	}

	/** How its parts are turned, see mount-models.js. */
	get turns() {
		return this.kind.turns(this.#step, this.#moving);
	}

	/** Whether it will look different in the next picture. */
	get isMoving() {
		return this.mount.isGliding(this.#steppedAt) || this.#moving > 0 || this.tilt !== this.#slope
			|| Math.abs(between(this.turn, this.#wanted)) > .004;
	}

	/** Another picture is needed when this changed. */
	get look() {
		return [...this.at, this.turn, this.tilt, this.#step, this.#moving, this.mount.look].join();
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
