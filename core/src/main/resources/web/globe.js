// Curves the world into a ball when it is seen from far away. The ball rolls below the camera, so that the place in the
// middle of the picture is always on top. `globe` in map.json says how the land lies on it: `part` puts it around one point,
// with sea on all other sides, and `whole` wraps a map of a whole planet around it, west to east and pole to pole.
// The same is done for corners in shaders.js.

import { isShown } from './layers.js';

/** With `part` the ball has so many times the radius of the land: the smaller, the rounder. */
const SIZE = 1.25;
/** It begins to curve at this share of the farthest distance, and is a ball at the other. */
const FLAT_UNTIL = .2, ROUND_FROM = .72;
/** The same for a whole planet, as shares of its radius. While it curves it is torn open at the poles, so that happens close by. */
const PLANET_FLAT_UNTIL = .15, PLANET_ROUND_FROM = .7;
/**
 * Until it is a ball, its east and west do not meet, and there is a hole at each pole. Close to a pole one sees that, so there it
 * is a ball from this share on. Between these two parts of the way from the equator to a pole that begins to count, and does in full.
 */
const POLE_ROUND_FROM = .35, POLE_COUNTS_FROM = .35, POLE_COUNTS = .75;
/** Flatter than this nobody sees it. */
const LEAST = 2e-6;
/** Mountains of so many blocks stand out by this share of the radius at most, or the edge of a small ball looks torn. */
const MOUNTAIN = 100, STANDS_OUT = .006;
/** What lies on the ball fades away towards its edge between these two: how much it faces the eye. */
const HIDDEN = .03, SEEN = .2;

/** Whether any world may become a ball, so that others need not load anything for it. Right after a start of the server the page knows none yet, and hears of them later. */
export const mayCurve = typeof known === 'undefined' || !known?.about.worlds.length || known.about.worlds.some(({ globe }) => globe);

/** The radius of the ball that a world becomes. */
export function radiusOf({ globe, radius, half }) {
	if (globe !== 'whole') return radius * SIZE;
	const [wide, long] = half ?? [radius, radius];
	return Math.max(wide / Math.PI, long * 2 / Math.PI);
}

/** After so many blocks to the west or east one is back at the same place. 0 where the world has an end. */
export const wayAround = about => about.globe === 'whole' ? 2 * Math.PI * radiusOf(about) : 0;

/** The rounder the ball, the less the camera leans, down to this share: the place it looks at has to stay in the window. */
const LEAST_LEAN = .3;

/** How much of its lean the camera keeps at its distance. */
export const leanAt = (camera, about) => (1 - (1 - LEAST_LEAN) * roundness(camera, about)) * freedomAt(camera, about);

/** From this share of the farthest distance on, all of the ball is in the window and only spins. At the other it moves freely. */
const SPINS_FROM = .9, FREE_UNTIL = .55;

/** How far the ball may be moved in other ways than around its poles, from 0 to 1. A flat world always may. */
export const freedomAt = ({ d, farthest }, about) => isBall(about) ? 1 - smooth(FREE_UNTIL, SPINS_FROM, d / farthest) : 1;

/** How round the world is from the distance of the camera, from 0 to 1. */
export function roundness(camera, about) {
	if (!mayCurve || !isBall(about)) return 0;
	const isWhole = about.globe === 'whole', share = camera.d / (isWhole ? radiusOf(about) : camera.farthest);
	const [flat, round] = isWhole ? [PLANET_FLAT_UNTIL, planetRoundFrom(camera, about)] : [FLAT_UNTIL, ROUND_FROM];
	return smooth(0, 1, Math.log(share / flat) / Math.log(round / flat));
}

function planetRoundFrom({ z }, { middle, half, radius }) {
	const away = Math.abs(z - middle[1]) / (half?.[1] ?? radius);
	return PLANET_ROUND_FROM + (POLE_ROUND_FROM - PLANET_ROUND_FROM) * smooth(POLE_COUNTS_FROM, POLE_COUNTS, away);
}

/** Up to this distance it is as flat as any other world. */
export const flatUntil = (camera, about) => !isBall(about) ? Infinity
	: about.globe === 'whole' ? PLANET_FLAT_UNTIL * radiusOf(about) : FLAT_UNTIL * camera.farthest;

const smooth = (from, to, value) => {
	const share = Math.min(1, Math.max(0, (value - from) / (to - from)));
	return share * share * (3 - 2 * share);
};

/** People who want no ball switch it off with the button beside 2D and 3D. It is remembered as layers are, but not in their list. */
export const GLOBE = { id: 'page:globe', setting: ':globe', part: 'globe', shown: true };
/** Whether a world becomes a ball from afar. */
export const isBall = about => Boolean(about.globe) && isShown(GLOBE);

export class Ball {
	/**
	 * @param base  the height of the sea. All heights count from the bottom of the world
	 * @param focus where the camera looks: x and z
	 * @param eye   where the camera is
	 */
	constructor(amount, about, base, focus, eye) {
		/** How round it is, from 0 to 1. */
		this.amount = amount;
		this.isWhole = about.globe === 'whole';
		this.curve = amount / radiusOf(about);
		this.radius = 1 / this.curve;
		/** How much of their height mountains and houses keep. */
		this.relief = 1 - amount * (1 - Math.min(1, radiusOf(about) * STANDS_OUT / MOUNTAIN));
		this.centre = [focus[0] - eye[0], base - eye[1] - this.radius, focus[1] - eye[2]];
		const [middleX, middleZ] = about.middle;
		/** From where places are counted, relative to the eye on the flat map. */
		this.pole = [(this.isWhole ? focus[0] : middleX) - eye[0], base - eye[1], middleZ - eye[2]];
		this.roll = this.isWhole ? tipped((focus[1] - middleZ) * this.curve)
			: rolled(focus[0] - middleX, focus[1] - middleZ, this.curve);
		/** How much narrower the land is at the place in the middle than on the flat map. Not less, or the ball would whirl at the poles. */
		this.narrow = this.isWhole ? Math.max(.35, Math.cos((focus[1] - middleZ) * this.curve)) : 1;
	}

	static of(camera, about, base, eye) {
		const amount = roundness(camera, about);
		return amount / radiusOf(about) > LEAST ? new Ball(amount, about, base, [camera.x, camera.z], eye) : null;
	}

	/** Where a place of the flat map is. Both are relative to the eye. @param to gets the answer, as whoever asks for thousands needs no list for each */
	bend(x, y, z, to = [0, 0, 0]) {
		// Hundreds of times in each picture, so without lists in between
		const { pole, roll, centre, curve } = this, east = (x - pole[0]) * curve, south = (z - pole[2]) * curve;
		const high = this.radius + (y - pole[1]) * this.relief;
		let a, b, c;
		if (this.isWhole) {
			const along = Math.cos(south);
			a = Math.sin(east) * along;
			b = Math.cos(east) * along;
			c = Math.sin(south);
		} else {
			const far = Math.sqrt(east * east + south * south), share = far ? Math.sin(far) / far : 1;
			a = east * share;
			b = Math.cos(far);
			c = south * share;
		}
		to[0] = centre[0] + (roll[0] * a + roll[3] * b + roll[6] * c) * high;
		to[1] = centre[1] + (roll[1] * a + roll[4] * b + roll[7] * c) * high;
		to[2] = centre[2] + (roll[2] * a + roll[5] * b + roll[8] * c) * high;
		return to;
	}

	/** Which x and z a ray from the eye meets, relative to the eye on the flat map. Null when it passes by. */
	meet(ray, lift) {
		const { centre, roll, pole, radius } = this, long = Math.hypot(...ray), along = ray.map(v => v / long), size = radius + lift * this.relief;
		const middle = along[0] * centre[0] + along[1] * centre[1] + along[2] * centre[2];
		const inside = size * size - (centre[0] ** 2 + centre[1] ** 2 + centre[2] ** 2 - middle * middle);
		if (inside < 0) return null;
		const to = middle - Math.sqrt(inside), hit = along.map((v, i) => (v * to - centre[i]) / size);
		// Rolled back
		const [x, y, z] = [0, 1, 2].map(i => roll[i * 3] * hit[0] + roll[i * 3 + 1] * hit[1] + roll[i * 3 + 2] * hit[2]);
		if (this.isWhole) return [pole[0] + Math.atan2(x, y) * radius, pole[2] + Math.asin(Math.min(1, Math.max(-1, z))) * radius];
		const flat = Math.hypot(x, z), far = Math.atan2(flat, y) * radius;
		return [pole[0] + (flat ? x / flat * far : 0), pole[2] + (flat ? z / flat * far : 0)];
	}

	/** How well a place on the ball can be seen: 1 in the middle, and 0 where it is on the other side. */
	visibility([x, y, z]) {
		return smooth(HIDDEN, SEEN, this.#facing(x, y, z));
	}

	/** Whether nothing within `around` of a place can be seen, as the ball is before it. */
	hides(x, y, z, around) {
		const [a, b, c] = this.centre, eye = Math.hypot(a, b, c), far = Math.hypot(x - a, y - b, z - c);
		// How far around the ball the eye sees, how far away the place is on it, and how far it reaches itself
		const sight = Math.acos(Math.min(1, this.radius / eye)) + Math.acos(Math.min(1, this.radius / Math.max(this.radius, far + around)));
		const away = Math.acos(Math.max(-1, Math.min(1, -((x - a) * a + (y - b) * b + (z - c) * c) / eye / (far || 1))));
		return away > sight + Math.asin(Math.min(1, around / (far || 1)));
	}

	/**
	 * Which sides of the blocks in a box may be seen from the eye: west, east, below, above, north and south, as in painter.js.
	 * On the ball that is another one at each place, so a side is left out only when it faces away from the eye all over the box.
	 */
	sidesOf(x, y, z, size, height) {
		const half = size / 2, low = y + height / 2, at = this.bend(x + half, low, z + half), [a, b, c] = at;
		// How far directions in the box and those towards it are from the ones in its middle, at most
		const least = -(size * this.curve * .75 + Math.hypot(size, size, height) / 2 / Math.hypot(a, b, c) + .01);
		const up = at.map((v, i) => v - this.centre[i]);
		const east = minus(this.bend(x + size, low, z + half), at), south = minus(this.bend(x + half, low, z + size), at);
		const toEast = along(cross(up, south), at), toUp = along(up, at), toSouth = along(cross(east, up), at);
		return [toEast > least, -toEast > least, toUp > least, -toUp > least, toSouth > least, -toSouth > least];
	}

	#facing(x, y, z) {
		const [a, b, c] = [x - this.centre[0], y - this.centre[1], z - this.centre[2]];
		return -(a * x + b * y + c * z) / Math.hypot(a, b, c) / Math.hypot(x, y, z);
	}
}

const minus = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
/** How much two directions are the same: from 1 to -1. */
const along = (a, b) => dot(a, b) / Math.sqrt(dot(a, a) * dot(b, b) || 1);

/** Turns the ball so that a place is on top, column by column. The land lies around the point that was on top before. */
function rolled(x, z, curve) {
	const far = Math.hypot(x, z), share = far ? Math.sin(far * curve) / far : 0, a = x * share, b = z * share;
	const c = Math.cos(far * curve), k = 1 / (1 + c);
	return [1 - a * a * k, a, -a * b * k, -a, c, -b, -a * b * k, b, 1 - b * b * k];
}

/** The same for a whole planet, on which north stays up. */
function tipped(angle) {
	const c = Math.cos(angle), s = Math.sin(angle);
	return [1, 0, 0, 0, c, -s, 0, s, c];
}

/** What the shaders have to know, by name. Everything is there when the world is flat as well. */
export const settingsOf = ball => ball ? { curve: ball.curve, relief: ball.relief, isWhole: ball.isWhole ? 1 : 0, pole: ball.pole, centre: ball.centre, roll: ball.roll }
	: { curve: 0 };

export function setBall(gl, at, ball) {
	for (const [name, value] of Object.entries(settingsOf(ball))) {
		if (!at[name]) continue;
		if (name === 'roll') gl.uniformMatrix3fv(at.roll, false, value);
		else if (value.length) gl.uniform3fv(at[name], value);
		else gl.uniform1f(at[name], value);
	}
}
