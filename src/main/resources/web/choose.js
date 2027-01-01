// Decides which pieces make up the picture: fine ones nearby, coarser ones the farther away.
import { BOTTOM } from './heights.js';
import { BLOCKS, COARSEST, finerThan, LAST_CELLS, nameOf, ROUGH, TALLEST, widthOf } from './levels.js';

/** Real blocks reach a little farther than the next step would. */
const BLOCKS_REACH = 1.6;
/** The land from far away wears pictures that are as sharp as those of finer pieces, so its simple shapes may come nearer. */
const FAR_REACH = .7;
/** And so may cells of 4 blocks while they wear the colour of every block. */
const FINE_REACH = .85;
/** What was drawn finely a moment ago stays so until it is this much farther away, so that nothing flips back and forth. */
const STAY = 1.2;
/** Roofs lie about this high, and so much higher than the land on mountains: height above them counts as distance. */
const ROOFS = 150, ROOFS_ABOVE_LAND = 21;
/** Added to the distance of pieces of which only the underground is in the picture: they are sent for last. */
const LAST = 1e7;

export class Chooser {
	#pieces;
	#camera;
	#roots;
	/** By the name of a place: the last frame in which it was split, and in which finer pieces covered it. */
	#splitIn = new Map();
	#coveredIn = new Map();
	#detail;
	#isAhead;
	/** Whether real blocks were close to being drawn: time to send for their shapes. */
	isNearBlocks = false;

	constructor(pieces, camera, city) {
		this.#pieces = pieces;
		this.#camera = camera;
		this.findRoots(city);
	}

	/** Has to be called when the city grew. */
	findRoots(city) {
		this.#roots = city.places(COARSEST);
	}

	/**
	 * Returns what to draw as { piece, distance, isRest }. Finer pieces lie over coarser ones that stand in for the rest.
	 * @param detail how far real blocks reach, in pieces, and how many times its width everything coarser does, and
	 *     whether cells of 4 blocks wear the colour of every block
	 */
	choose(detail) {
		return this.#start(detail, false);
	}

	/** Sends for the pieces just outside the picture, and for the rough city on all sides. Returns those that are here. */
	lookAhead(detail) {
		return this.#start(detail, true);
	}

	#start(detail, isAhead) {
		this.#detail = detail;
		this.#isAhead = isAhead;
		const chosen = [];
		for (const [x, z] of this.#roots) this.#visit(COARSEST, x, z, chosen);
		return chosen;
	}

	/** Returns whether the whole place is covered. Sends only for what will be drawn, and for the rough city. */
	#visit(level, x, z, chosen) {
		const distance = this.#distanceTo(level, x, z);
		if (distance === null) return true;
		if (level === 1) this.isNearBlocks = true;
		const isSplit = level !== BLOCKS && this.#isClose(level, x, z, distance) && (level !== ROUGH || this.#pieces.knows(level, x, z, this.#isAhead)), before = chosen.length;
		// The rough city has to be here before it is needed: without it one missing piece would tear a large hole
		const isWanted = !isSplit || level === ROUGH || level === COARSEST;
		const turn = this.#isAhead || this.#showsSurface(level, x, z) ? distance : distance + LAST;
		const piece = isWanted ? this.#pieces.get(level, x, z, turn, this.#isAhead) : this.#pieces.find(level, x, z);
		if (isSplit && this.#visitFiner(level, x, z, (...place) => this.#visit(...place, chosen))) return true;
		if (piece?.state === 'here') {
			chosen.push({ piece, distance, isRest: isSplit });
			return true;
		}
		// After zooming out the finer pieces are still here, and better than rough ones
		if (!isSplit && this.#wasIn(this.#coveredIn, nameOf(level, x, z))
			&& this.#visitFiner(level, x, z, (...place) => this.#keep(...place, chosen))) return true;
		// What is coarser than the rough city cannot make room for single small pieces
		if (level >= ROUGH) chosen.length = before;
		return false;
	}

	/** Covers a place with finer pieces that are here already, without sending for any. */
	#keep(level, x, z, chosen) {
		const distance = this.#distanceTo(level, x, z);
		if (distance === null) return true;
		const piece = this.#pieces.find(level, x, z);
		if (piece?.state !== 'here') {
			return level !== BLOCKS && this.#visitFiner(level, x, z, (...place) => this.#keep(...place, chosen));
		}
		chosen.push({ piece, distance });
		return true;
	}

	#visitFiner(level, x, z, visit) {
		const finer = finerThan(level);
		let isCovered = true;
		for (let i = 0; i < 4; i++) {
			const a = x * 2 + (i & 1), b = z * 2 + (i >> 1);
			if (this.#pieces.has(finer, a, b) && !visit(finer, a, b)) isCovered = false;
		}
		if (isCovered && !this.#isAhead) this.#coveredIn.set(nameOf(level, x, z), this.#pieces.frame);
		return isCovered;
	}

	/** Whether this was so in the last frame, or is already in this one. */
	#wasIn(frames, name) {
		return this.#pieces.frame - (frames.get(name) ?? -9) < 2;
	}

	/** Null when the place is not in the picture. */
	#distanceTo(level, x, z) {
		const { eye, d, reach, edges, wideEdges } = this.#camera, width = widthOf(level);
		const fromX = this.#camera.westOf(x * width, width), fromZ = z * width - eye[2];
		// Without this a whole mountain would lose its real blocks at once, as soon as somebody leans a little
		const roofs = Math.max(ROOFS, this.#camera.land - BOTTOM + ROOFS_ABOVE_LAND);
		// Whoever turns around finds the rough city there already
		const isSeen = this.#isAhead ? level >= ROUGH || this.#camera.sees(fromX, -eye[1], fromZ, width, TALLEST, wideEdges)
			: this.#camera.sees(fromX, -eye[1], fromZ, width, this.#pieces.topOf(level, x, z), edges);
		if (!isSeen) return null;
		if (this.#camera.ball) {
			const at = this.#camera.ball.bend(fromX + width / 2, -eye[1] + roofs - ROOFS / 2, fromZ + width / 2);
			return Math.max(0, Math.hypot(...at) - width * .7) * d / reach;
		}
		return Math.hypot(Math.max(fromX, 0, -fromX - width), Math.max(0, eye[1] - roofs),
			Math.max(fromZ, 0, -fromZ - width)) * d / reach;
	}

	/** Whether the ground or anything on it may be in the picture, and not only what lies below. */
	#showsSurface(level, x, z) {
		// Without its rough city a place would fall back to a few big strokes
		if (level >= ROUGH) return true;
		const { eye } = this.#camera, width = widthOf(level), ground = this.#pieces.groundOf(level, x, z);
		return this.#camera.sees(this.#camera.westOf(x * width, width), ground - eye[1], z * width - eye[2], width,
			this.#pieces.topOf(level, x, z) - ground);
	}

	#isClose(level, x, z, distance) {
		const { blocks, cells, isFine } = this.#detail;
		const limit = level === 1 ? 64 * blocks * BLOCKS_REACH : widthOf(level) * cells * (level >= ROUGH ? FAR_REACH : isFine && level === LAST_CELLS ? FINE_REACH : 1);
		const name = nameOf(level, x, z);
		if (distance >= limit * (this.#wasIn(this.#splitIn, name) ? STAY : 1)) return false;
		if (!this.#isAhead) this.#splitIn.set(name, this.#pieces.frame);
		return true;
	}
}
