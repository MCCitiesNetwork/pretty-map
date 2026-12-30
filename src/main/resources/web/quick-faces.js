// Finds the faces of real blocks with a program for WebAssembly, in half the time that mesh-blocks.js takes. src/main/faces has the source.
// Some browsers forbid such programs, so whatever goes wrong here is no loss: mesh-blocks.js then does it by itself.
import { FLUSH, SIDE } from './block-shapes.js';
import { PROGRAM } from './quick-program.js';
import { readBiomes } from './piece.js';
import { COLUMNS, readRuns } from './runs.js';

/** After so many failures in a row nobody tries again. */
const PATIENCE = 3;
/** Lists of faces: those that are drawn first, and then the clear ones. */
const SOLID = 21, LISTS = 24;

let program, failures = 0;
/**
 * The one that is running, and what it knows about blocks. It stays, as browsers give the memory of one that is thrown away back only
 * much later. So it has a limit for each piece.
 */
let running;

/** Whether the program is at work. Only tests ask, as the map looks the same without it. */
export const isRunning = () => !!running;

/** The faces of a piece, as `meshBlocks` returns them. Null when that is not possible here, or the piece is very large. */
export function meshQuickly(bytes, shapes) {
	if (failures >= PATIENCE) return null;
	try {
		if (running?.shapes !== shapes) running = new Finder(shapes);
		const mesh = running.mesh(bytes);
		failures = 0;
		return mesh;
	} catch (error) {
		// It may have stopped halfway, and what it has in memory is worth nothing any more
		running = null;
		if (++failures === PATIENCE) console.info('Finding faces the slow way:', error);
		return null;
	}
}

class Finder {
	#exports;

	constructor(shapes) {
		program ??= new WebAssembly.Module(Uint8Array.from(atob(PROGRAM), letter => letter.charCodeAt(0)));
		this.shapes = shapes;
		this.#exports = new WebAssembly.Instance(program, { page: {
			look: (start, block, side, next) => look(shapes, start, block, side, next),
			hidesItself: block => shapes.hidesItself(block) ? 1 : 0,
		} }).exports;
		const { firstFace, faceQuads, facePlaces, fluidHeight } = shapes, { flags, quads } = tablesOf(shapes);
		let at = this.#exports.placeForTables(firstFace.length - 1, facePlaces.length, quads.length);
		for (const list of [firstFace, quads, faceQuads, flags, fluidHeight, facePlaces]) at = this.#put(list, at);
		this.#exports.learn();
	}

	/** Copies a list to there, and returns where it ends. */
	#put(list, at) {
		new list.constructor(this.#exports.memory.buffer, at, list.length).set(list);
		return at + list.byteLength;
	}

	mesh(bytes) {
		const { counts, kinds, lengths, lowest, height, end } = readRuns(bytes);
		let at = this.#exports.placeForRuns(kinds.length);
		if (!at) return null;
		for (const list of [counts, kinds, lengths]) at = this.#put(list, at);
		const faces = this.#exports.mesh(kinds.length, height, lowest), { buffer } = this.#exports.memory;
		if (!faces) return null;
		const parts = [...new Uint32Array(buffer, this.#exports.partsAt(), LISTS)], count = lists => lists.reduce((sum, faces) => sum + faces, 0);
		const solid = count(parts.slice(0, SOLID)), clear = count(parts.slice(SOLID));
		return { solid: new Uint32Array(buffer, faces, 2 * solid).slice(), clear: new Uint32Array(buffer, faces + 8 * solid, 2 * clear).slice(),
			parts: parts.slice(0, SOLID), lo: lowest, h: height, biomes: readBiomes(bytes, end) };
	}
}

/** Which of 32 faces of a block, from `start` on, the next block hides on this side. One bit for each. */
function look(shapes, start, block, side, next) {
	const { firstFace, facePlaces, faceQuads } = shapes, end = Math.min(start + 32, firstFace[block + 1]);
	let hidden = 0;
	for (let i = start; i < end; i++) {
		if (facePlaces[i] & FLUSH && (facePlaces[i] & SIDE) === side && shapes.hides(faceQuads[i], side, next)) hidden |= 1 << i - start;
	}
	return hidden;
}

/** What each kind of block and each quad is like, in one number each, as faces.ts takes them apart. */
function tablesOf(shapes) {
	return {
		flags: Uint8Array.from(shapes.isOpaque, (isOpaque, kind) => (isOpaque ? 1 : 0) | (shapes.isFluid[kind] ? 2 : 0) | (shapes.joinsItself[kind] ? 4 : 0)
			| (shapes.throwsShade[kind] ? 8 : 0) | (shapes.isRoof[kind] ? 16 : 0) | shapes.fluidOf[kind] << 5),
		quads: Uint32Array.from(shapes.facing, (facing, quad) => shapes.alongAxis[quad] | shapes.alongWay[quad] + 1 << 2 | shapes.upAxis[quad] << 4
			| shapes.upWay[quad] + 1 << 6 | shapes.joins[quad] << 8 | (shapes.isSmall[quad] ? 1 : 0) << 10 | facing << 11 | (shapes.isSurface[quad] ? 1 : 0) << 14),
	};
}
