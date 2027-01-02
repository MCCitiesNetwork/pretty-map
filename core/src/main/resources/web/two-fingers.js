// Tells what two fingers on the map mean. They either tilt it, or move, zoom and turn it. What begins as a tilt becomes a turn
// when the fingers twist after all, as a hand that twists often goes up or down a little first.

/** So far a finger has to move before it means something, in pixels. */
const STARTS = 8;
/** Fingers never move quite alike: this much of the way of one is enough for the other. */
const ALIKE = .4;
/** Turning starts after this many degrees, so that zooming alone keeps the map straight. */
const TURNS = 8;
/** Fingers that tilt do not go quite evenly either. After this many degrees it was meant as a turn. */
const TWISTS = 14;

const minus = (a, b) => [a[0] - b[0], a[1] - b[1]];
const middle = (a, b) => [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2];
/** How many degrees the second line between two fingers is turned from the first. */
const degreesBetween = (was, is) => ((Math.atan2(is[1], is[0]) - Math.atan2(was[1], was[0])) * 180 / Math.PI + 540) % 360 - 180;
const isUpright = ([x, y]) => Math.abs(y) > Math.abs(x) * 1.5;

export class TwoFingers {
	#start;
	#last;
	#isTilt;
	#turned = 0;
	#isTurning = false;

	/** @param hands where both fingers are */
	constructor(hands) {
		this.#start = this.#last = hands;
	}

	/** What the fingers did since the last time: { tilt } in pixels, or { from, to, zoom, turn }. Null: not clear yet. */
	move(hands) {
		if (this.#isTilt === undefined) {
			this.#decide(hands);
			if (this.#isTilt === undefined) return null;
			// Without a jump by the way it took to find out
			this.#last = hands;
			return null;
		}
		const [a, b] = this.#last, [c, d] = hands;
		this.#last = hands;
		const from = middle(a, b), to = middle(c, d);
		if (this.#isTilt && this.#isTwisted(hands)) {
			this.#isTilt = false;
			this.#isTurning = true;
		}
		if (this.#isTilt) return { tilt: to[1] - from[1] };
		const was = minus(b, a), is = minus(d, c);
		return { from, to, zoom: Math.hypot(...was) / Math.max(1, Math.hypot(...is)), turn: this.#turn(was, is) };
	}

	#decide(hands) {
		const ways = hands.map((hand, i) => minus(hand, this.#start[i]));
		const [less, more] = ways.map(way => Math.hypot(...way)).sort((a, b) => a - b);
		if (more < STARTS) return;
		const areAlike = less > more * ALIKE && ways[0][1] * ways[1][1] > 0;
		// The browser tells of one finger after the other, so the second may be on its way
		if (less < STARTS * ALIKE && more < STARTS * 2) return;
		this.#isTilt = areAlike && ways.every(isUpright);
	}

	#isTwisted([a, b]) {
		const [first, second] = this.#start;
		return Math.abs(degreesBetween(minus(second, first), minus(b, a))) > TWISTS;
	}

	#turn(was, is) {
		const turn = degreesBetween(was, is);
		this.#turned += turn;
		if (!this.#isTurning && Math.abs(this.#turned) < TURNS) return 0;
		this.#isTurning = true;
		return turn;
	}
}
