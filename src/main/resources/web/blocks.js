// Which block stands at a place near the camera. The page knows heights only as one number for each 8 x 8 blocks, and those tell no ship in the
// air from a tower. The files of real blocks do, so for what is close to the camera the workers read them once more.
import { BOTTOM } from './heights.js';

/** So many blocks wide is a file, and each of its four pieces. */
const FILE_BITS = 7, PIECE_BITS = 6, PIECE = 1 << PIECE_BITS;
/** A piece has one more column on each side. */
const WIDE = PIECE + 2;
/** The same numbers as in runs.js, which only the workers load. HIDDEN is what nobody sees from outside: land, and halls without any light. */
export const AIR = 0, HIDDEN = 65535;
/** So many files stay in memory. */
const KEPT = 8;
/** Walls are thinner than this. */
const BESIDE = [[0, 0], [-2, 0], [2, 0], [0, -2], [0, 2]];
/** Below something so thick, and no more than so many blocks below it, is a cave or a cellar. */
const THICK = 6, HIGH = 24;
/** A look along a line begins so far away, or a leaf right beside the camera would be all there is, and goes so far, in steps of so many blocks. */
const CLOSE = 2, FAR = 200, STEP = .25;
/** What did not come is asked for again after so many milliseconds. */
const TRY_AGAIN = 5000;
/** The air of rooms, which is seen only through glass. From here on nothing is a block. */
const ROOM = 65534;

const nameOf = ({ x, z }) => `${x}_${z}`;
const isBlock = kind => kind !== AIR && kind !== ROOM;

export class Blocks {
	#load;
	#onNews;
	/** By place, those used last at the end. `pieces` is undefined while they are on their way. */
	#files = new Map();
	#last = null;

	/**
	 * @param load gets the x and z of a file and promises the runs of its four pieces, as readRuns in runs.js returns them: null for those
	 * that are not there, and for all when there is no such file. It fails when the file did not come
	 * @param onNews is called when a file is here
	 */
	constructor(load, onNews) {
		this.#load = load;
		this.#onNews = onNews;
	}

	/** The kind of block, AIR, or HIDDEN for what nobody sees from outside. Undefined while it is on its way, and null where nobody knows. */
	at(x, y, z) {
		const [east, south] = [Math.floor(x), Math.floor(z)], pieces = this.#file(east >> FILE_BITS, south >> FILE_BITS);
		if (!pieces) return pieces;
		const piece = pieces[(east >> PIECE_BITS & 1) + 2 * (south >> PIECE_BITS & 1)];
		if (!piece) return null;
		const { lowest, height, starts, kinds, lengths } = piece, column = ((south & PIECE - 1) + 1) * WIDE + (east & PIECE - 1) + 1;
		let left = Math.floor(y) - BOTTOM - lowest;
		if (left < 0) return HIDDEN;
		if (left >= height) return AIR;
		let run = starts[column];
		while (left >= lengths[run]) left -= lengths[run++];
		return kinds[run];
	}

	/**
	 * How far before its end a line meets the first block on its way: 0 when it meets none. A block right at the end does not count.
	 * Undefined and null as above.
	 */
	leftBehind(from, to) {
		const way = to.map((v, i) => v - from[i]), length = Math.hypot(...way), steps = Math.floor(length);
		for (let i = 0; i < steps; i++) {
			const kind = this.at(...from.map((v, k) => v + way[k] * i / length));
			if (kind === undefined || kind === null) return kind;
			if (isBlock(kind)) return length - i;
		}
		return 0;
	}

	/** Where a line into this direction meets the first block after some air. Undefined and null as above, and null when there is none for a while. */
	firstOn(from, direction) {
		const length = Math.hypot(...direction);
		let wasOpen = false;
		for (let far = CLOSE; far < FAR; far += STEP) {
			const place = from.map((v, i) => v + direction[i] / length * far), kind = this.at(...place);
			if (kind === undefined || kind === null) return kind;
			if (isBlock(kind) && wasOpen) return place;
			wasOpen ||= !isBlock(kind);
		}
		return null;
	}

	/**
	 * How high the ground is, which in a house is its floor, from about how high it is there: `near`. It is the lowest of a few places, or
	 * everybody would hop over each wall and each table. Undefined and null as above.
	 */
	floorAt(x, z, near) {
		// All at once, as they may lie in several files
		const firsts = BESIDE.map(([right, down]) => this.at(x + right, near, z + down));
		if (firsts.includes(undefined)) return undefined;
		if (firsts.includes(null)) return null;
		let lowest = Infinity;
		for (const [right, down] of BESIDE) {
			const isOpen = y => !isBlock(this.at(x + right, y, z + down));
			let y = near;
			while (y > BOTTOM && isOpen(y - 1)) y--;
			for (let isBuried = true; isBuried;) {
				while (!isOpen(y)) y++;
				const roof = countUp(y, HIGH, isOpen), above = countUp(roof, THICK, y => !isOpen(y));
				isBuried = roof < y + HIGH && above === roof + THICK;
				if (isBuried) y = above;
			}
			lowest = Math.min(lowest, y);
		}
		return lowest;
	}

	#file(x, z) {
		if (this.#last?.x !== x || this.#last.z !== z) {
			const name = nameOf({ x, z }), file = this.#files.get(name) ?? this.#fetch({ x, z });
			this.#files.delete(name);
			this.#files.set(name, file);
			if (this.#files.size > KEPT) this.#files.delete(this.#files.keys().next().value);
			this.#last = file;
		}
		return this.#last.pieces;
	}

	#fetch(file) {
		const asked = file.asked = (file.asked ?? 0) + 1;
		this.#load(file.x, file.z).then(pieces => {
			// An older answer may come last
			if (asked !== file.asked) return;
			for (const piece of pieces ?? []) if (piece) piece.starts = startsOf(piece.counts);
			file.pieces = pieces;
			this.#onNews();
		}, () => setTimeout(() => {
			if (asked === file.asked && this.#files.get(nameOf(file)) === file) this.#fetch(file);
		}, TRY_AGAIN));
		return file;
	}

	/** Somebody has built something in these files. The old ones serve until the new ones are here. */
	renew(places) {
		for (const [x, z] of places) {
			const file = this.#files.get(nameOf({ x, z }));
			if (file) this.#fetch(file);
		}
	}

	/** For another world. */
	clear() {
		this.#files.clear();
		this.#last = null;
	}
}

/** The first height from y on, and at most so many blocks above it, for which this is no longer true. */
function countUp(y, most, isTrue) {
	let to = y;
	while (to < y + most && isTrue(to)) to++;
	return to;
}

/** Where the runs of each column begin. */
function startsOf(counts) {
	const starts = new Uint32Array(counts.length);
	for (let i = 1; i < counts.length; i++) starts[i] = starts[i - 1] + counts[i - 1];
	return starts;
}
