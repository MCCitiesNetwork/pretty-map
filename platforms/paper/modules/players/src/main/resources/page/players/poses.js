// How players hold themselves when they walk, sneak, swim, crawl, sleep, fly, glide with wings or sit in something. Angles are in radians, lengths in dots
// of the skin.

/** Players lean around this height. */
export const MIDDLE = 14;
const HEAD = 28, TOP = 32;
/** Somebody who lies in the air has this much above their middle, wings and all. */
const LYING = 12;
/** And of anybody else who leans, as the head is so thick. */
const THICK = 4;
/** What players do, by the numbers of `Doing` on the server. Who is UNTOLD wants to be only a pin. */
export const DOING = { FOOT: 0, FLYING: 1, GLIDING: 2, RIDING: 3, UNTOLD: 4, SNEAKING: 5, SWIMMING: 6, SLEEPING: 7, CRAWLING: 8 };
/** One pose turns into another within about this long, in milliseconds. */
const SOFT = 160;
/** Less than this nobody sees. */
const LEAST = .004;
/** Who flies leans forward this far at most, and does so at this speed in blocks a second. */
const MOST_LEAN = .5, FAST = 20;
/** Nobody dives or climbs steeper than this. */
const STEEPEST = 1.2;

/**
 * How far all of it leans forward, how much lower it is, how far arms and legs go back, the legs apart and the head down, how open
 * the wings are and how far they stand off the back, and how much of it is in the air, where it has no shadow. `ahead` is how far
 * the middle is before the place of the player.
 */
const UPRIGHT = { lean: 0, lower: 0, arms: 0, legs: 0, apart: 0, head: 0, wings: 0, rise: 0, air: 0, ahead: 0 };
const FLYING = { ...UPRIGHT, arms: .25, legs: .2, air: 1 };
const GLIDING = { ...UPRIGHT, lower: 8, arms: .15, legs: .06, head: -.8, air: 1 };
const RIDING = { ...UPRIGHT, arms: -.63, legs: -1.41, apart: .31 };
/** The legs stay upright, and the feet are a little in the ground, as in the game. */
const SNEAKING = { ...UPRIGHT, lean: .6, lower: 2.2, arms: -.1, legs: -.6, head: -.6 };
/** Arms go up beside the head, and swing from there. */
const SWIMMING = { ...UPRIGHT, lower: 9, arms: -2.6, legs: .06, head: -.8, air: 1 };
/** Through a low gap, on the ground. */
const CRAWLING = { ...SWIMMING, lean: Math.PI / 2, air: 0 };
/** On the back, with the head where the player is: on the pillow. */
const SLEEPING = { ...UPRIGHT, lean: -Math.PI / 2, lower: MIDDLE, ahead: 12, air: 1 };
/** The wings while somebody climbs or stays level, and folded as in the steepest dive, as the game has them. */
const OPEN = { wings: Math.PI / 2, rise: .349 }, FOLDED = { wings: .262, rise: .262 };
const NAMES = Object.keys(UPRIGHT);

const climbOf = (dx, dy, dz) => Math.atan2(dy, Math.hypot(dx, dz));
const lyingAlong = climb => Math.PI / 2 - Math.max(-STEEPEST, Math.min(STEEPEST, climb));

/** @param speed over the ground, in blocks a second, @param way from where to where they go, in blocks */
export function poseOf(doing, speed, [dx, dy, dz]) {
	switch (doing) {
		case DOING.FLYING: return { ...FLYING, lean: Math.min(1, speed / FAST) * MOST_LEAN };
		case DOING.GLIDING: {
			const climb = climbOf(dx, dy, dz);
			const open = 1 - Math.max(0, -Math.sin(climb)) ** 1.5, wing = name => FOLDED[name] + (OPEN[name] - FOLDED[name]) * open;
			return { ...GLIDING, wings: wing('wings'), rise: wing('rise'), lean: lyingAlong(climb) };
		}
		case DOING.RIDING: return RIDING;
		case DOING.SNEAKING: return SNEAKING;
		case DOING.CRAWLING: return CRAWLING;
		case DOING.SWIMMING: return { ...SWIMMING, lean: speed > 0 ? lyingAlong(climbOf(dx, dy, dz)) : Math.PI / 2 };
		case DOING.SLEEPING: return SLEEPING;
		default: return UPRIGHT;
	}
}

/** The pose between two, `passed` milliseconds after `pose`. Gives back `wanted` itself once nobody sees a difference. */
export function towards(pose, wanted, passed) {
	const share = 1 - Math.exp(-passed / SOFT);
	const next = {};
	let isThere = true;
	for (const name of NAMES) {
		next[name] = pose[name] + (wanted[name] - pose[name]) * share;
		if (Math.abs(wanted[name] - next[name]) > LEAST) isThere = false;
	}
	return isThere ? wanted : next;
}

/** How high the highest part of a player is. */
export const topOf = ({ lean, lower, wings }) =>
	MIDDLE - lower + (TOP - MIDDLE) * Math.max(0, Math.cos(lean)) + (wings > 0 ? LYING : THICK) * Math.abs(Math.sin(lean));

/** Where the middle of the head is, from the feet. @param turn the way they look */
export function headOf({ lean, lower, ahead: before }, turn) {
	const ahead = Math.sin(lean) * (HEAD - MIDDLE) + before;
	return [Math.sin(turn) * ahead, MIDDLE - lower + Math.cos(lean) * (HEAD - MIDDLE), Math.cos(turn) * ahead];
}
