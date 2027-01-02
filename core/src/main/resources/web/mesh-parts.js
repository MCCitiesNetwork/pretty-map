// What all three kinds of mesh have in common. A face is two numbers, which the shaders in view.js take apart again.
import { free } from './free.js';
import { SIZE, WIDE } from './piece.js';

// The six sides: west, east, down, up, north, south
export const WEST = 0, EAST = 1, DOWN = 2, UP = 3, NORTH = 4, SOUTH = 5;
export const SIDE_X = [-1, 1, 0, 0, 0, 0];
export const SIDE_Y = [0, 0, -1, 1, 0, 0];
export const SIDE_Z = [0, 0, 0, 0, -1, 1];

/** A face can stretch over this many cells: its size has five bits. */
export const LONGEST = 32;

/** Faces, two numbers each, in an array that grows. */
export class FaceList {
	constructor(room = 1 << 12) {
		this.numbers = new Uint32Array(room);
		this.length = 0;
	}

	/** Makes room for so many more numbers. */
	need(count) {
		if (this.length + count <= this.numbers.length) return;
		const bigger = new Uint32Array(Math.max(this.numbers.length * 2, this.length + count));
		bigger.set(this.numbers);
		free(this.numbers);
		this.numbers = bigger;
	}

	add(first, second) {
		if (this.length + 2 > this.numbers.length) this.need(2);
		this.numbers[this.length++] = first;
		this.numbers[this.length++] = second;
	}

	used() {
		return this.numbers.subarray(0, this.length);
	}

	/** Returns the faces in an array of their own, and gives the rest back. */
	finish() {
		const faces = this.used().slice();
		free(this.numbers);
		return faces;
	}
}

/** Puts lists behind each other. `parts` says how many faces each has. */
export function join(lists) {
	const all = new Uint32Array(lists.reduce((sum, list) => sum + list.length, 0));
	let from = 0;
	for (const list of lists) {
		all.set(list.used(), from);
		from += list.length;
		free(list.numbers);
	}
	return { faces: all, parts: lists.map(list => list.length / 2) };
}

/**
 * Cells that throw shade, with an empty layer around them and a full one below, so that looking at neighbours needs no
 * checks. In here, a step up is 1, a step east `PADDED_STEP(height)`, and a step south 68 of those.
 */
const PADDED = WIDE + 2;
export class ShadeBox {
	constructor({ height, filled }, throwsShade) {
		this.high = height + 2;
		this.steps = [this.high, 1, PADDED * this.high];
		this.full = new Uint8Array(PADDED * PADDED * this.high);
		for (let z = 0; z < WIDE; z++) for (let x = 0; x < WIDE; x++) this.full[this.at(x, -1, z)] = 1;
		for (let i = 0; i < filled.length; i += 3) {
			if (!throwsShade[filled[i + 2]]) continue;
			const from = filled[i], column = from / height | 0, bottom = this.at(column % WIDE, 0, column / WIDE | 0);
			const start = bottom + from - column * height, end = start + filled[i + 1] - from;
			for (let k = start; k < end; k++) this.full[k] = 1;
		}
	}

	at(x, y, z) {
		return ((z + 1) * PADDED + x + 1) * this.high + y + 1;
	}

	/**
	 * How open the four corners of a face are, two bits each from 0 (deep in a corner) to 3.
	 * `along` and `up` are the steps from one corner of the face to the next.
	 */
	corners(at, along, up) {
		const full = this.full;
		const left = full[at - along], right = full[at + along], below = full[at - up], above = full[at + up];
		return 3 - (left + below + (left & below ? 1 : full[at - along - up]))
			| 3 - (right + below + (right & below ? 1 : full[at + along - up])) << 2
			| 3 - (left + above + (left & above ? 1 : full[at - along + up])) << 4
			| 3 - (right + above + (right & above ? 1 : full[at + along + up])) << 6;
	}

	/** Whether something stands beside a place, also across a corner. */
	isBeside(at) {
		const full = this.full, [east, , south] = this.steps;
		for (let row = at - south; row <= at + south; row += south) if (full[row - east] | full[row] | full[row + east]) return true;
		return false;
	}
}

/** Whether the shade stays the same along a face, or up. Only that way may it be joined, or the shade would stretch. */
export const isEvenAlong = corners => ((corners ^ corners >> 2) & 0b110011) === 0;
export const isEvenUp = corners => ((corners ^ corners >> 4) & 0b1111) === 0;

/** Looks may go this many columns past the edge of a piece, where the last column goes on. */
const REACH = 3;
const SKY = WIDE + 2 * REACH;

/** Knows the highest cell of each column, and so how much sky a place sees. */
export class Skyline {
	#tops = new Int16Array(SKY * SKY).fill(-1);

	constructor({ height, filled }, throwsShade) {
		for (let i = 0; i < filled.length; i += 3) {
			if (!throwsShade[filled[i + 2]]) continue;
			// Runs come from the bottom up, so the last one counts
			const column = filled[i] / height | 0;
			this.#tops[this.#at(column % WIDE, column / WIDE | 0)] = filled[i + 1] - 1 - column * height;
		}
		for (let z = -REACH; z < WIDE + REACH; z++) {
			for (let x = -REACH; x < WIDE + REACH; x++) {
				const inX = Math.min(WIDE - 1, Math.max(0, x)), inZ = Math.min(WIDE - 1, Math.max(0, z));
				this.#tops[this.#at(x, z)] = this.#tops[this.#at(inX, inZ)];
			}
		}
	}

	#at(x, z) {
		return (z + REACH) * SKY + x + REACH;
	}

	/** The highest cell of a column, or -1. */
	top(x, z) {
		return this.#tops[this.#at(x, z)];
	}

	/** From 0 (dark) to 6 (open). Looks at the place itself and `reach` cells to each side of it. */
	light(x, y, z, reach) {
		const tops = this.#tops, at = this.#at(x, z), rows = reach * SKY;
		return (tops[at] < y ? 2 : 0) + (tops[at - reach] < y ? 1 : 0) + (tops[at + reach] < y ? 1 : 0)
			+ (tops[at - rows] < y ? 1 : 0) + (tops[at + rows] < y ? 1 : 0);
	}
}

/** Whether a face looks out over the edge of its piece. */
export const isOnEdge = (side, x, z) => side === WEST && x === 1 || side === EAST && x === SIZE
	|| side === NORTH && z === 1 || side === SOUTH && z === SIZE;
