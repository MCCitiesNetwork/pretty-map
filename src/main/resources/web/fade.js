// Lets one version of a place fade into the other.
import { namesAbove, TALLEST, widthOf } from './levels.js';
import { touch } from './redraw.js';

const FADE_MS = 220;
/** A coarse piece can leave out parts of itself: squares, this many along each side. shaders.js knows them too. */
export const SQUARES = 8;

/**
 * Every piece has an `amount` between 0 and 1. Coarser pieces leave out just as much as the finer ones at the same place
 * show, so every point of the picture belongs to exactly one piece.
 */
export class Fader {
	#shown = new Map();
	#camera;

	constructor(camera) {
		this.#camera = camera;
	}

	/** Another world does not fade in from the last one. */
	clear() {
		this.#shown.clear();
	}

	/** All pieces that are drawn at the moment, as a Set. */
	get pieces() {
		return new Set([...this.#shown.values()].map(({ piece }) => piece));
	}

	/**
	 * Takes what should be in the picture, and returns what to draw for now as { piece, distance, amount, gone }.
	 * `gone` says how much of each square is left out. It is null when nothing is.
	 */
	blend(chosen, dt, frame) {
		for (const entry of this.#shown.values()) entry.isWanted = entry.isAwaited = false;
		for (const { piece, distance } of chosen) this.#want(piece, distance);
		for (const entry of this.#shown.values()) {
			if (!entry.isWanted || entry.amount === 1) continue;
			for (const other of this.#coarser(entry)) {
				other.isAwaited = true;
				// It covers all that is coarser still
				if (other.amount === 1) break;
			}
		}
		for (const entry of this.#shown.values()) this.#fade(entry, dt / FADE_MS);
		for (const entry of this.#shown.values()) {
			entry.piece.used = frame;
			for (const other of this.#coarser(entry)) leaveOut(other, entry);
		}
		return [...this.#shown.values()].filter(({ gone }) => !gone?.every(amount => amount === 1));
	}

	#want(piece, distance) {
		let entry = this.#shown.get(piece.id);
		if (!entry) {
			entry = { piece, above: namesAbove(piece.level, piece.x, piece.z) };
			// It fades in over a rough piece. At a new place, or below finer pieces, it is there at once
			entry.amount = this.#coarser(entry).length ? 0 : 1;
			this.#shown.set(piece.id, entry);
		}
		entry.distance = distance;
		entry.isWanted = true;
	}

	/** What is shown at the same place, but coarser. */
	#coarser({ above }) {
		const all = [];
		for (const name of above) {
			const entry = this.#shown.get(name);
			if (entry) all.push(entry);
		}
		return all;
	}

	#fade(entry, step) {
		entry.gone = null;
		const { piece, amount, isWanted, isAwaited } = entry;
		if (isWanted) {
			if (amount === 1) return;
			entry.amount = Math.min(1, amount + step);
			touch();
			return;
		}
		const follower = this.#coarser(entry).find(other => other.isWanted);
		if (follower && amount > step && this.#isInPicture(piece)) {
			// It goes only when its follower is wholly there
			if (follower.amount === 1) entry.amount -= step;
			touch();
		} else if (!isAwaited) {
			this.#shown.delete(piece.id);
		}
	}

	#isInPicture({ level, x, z }) {
		const { eye } = this.#camera, width = widthOf(level);
		return this.#camera.sees(this.#camera.westOf(x * width, width), -eye[1], z * width - eye[2], width, TALLEST);
	}
}

/** Notes in the coarse entry how much a finer one covers. */
function leaveOut(coarse, { piece, amount }) {
	const square = widthOf(coarse.piece.level) / SQUARES, width = widthOf(piece.level) / square;
	if (width < 1) return;
	const west = piece.x * width & SQUARES - 1, north = piece.z * width & SQUARES - 1;
	coarse.gone ??= new Float32Array(SQUARES * SQUARES);
	for (let z = north; z < north + width; z++) {
		for (let x = west; x < west + width; x++) {
			const i = z * SQUARES + x;
			coarse.gone[i] = Math.max(coarse.gone[i], amount);
		}
	}
}
