// What the mesh has to know about every kind of block, worked out once from shapes.json.gz.
import { UP } from './mesh-parts.js';
import { HIDDEN } from './piece.js';

/*
 * Everything comes in columns; docs/map-format.md names them. A quad has 19 numbers: [0-2] its first corner, [3-5] the
 * edge along, [6-8] the edge up, [9-10] where the picture starts, [11-12] and [13-14] how the picture runs along both
 * edges, [15] the picture, [16] the tint, [17] the side its shade is taken from, [18] bits: 1 an overlay, 2 glass,
 * 4 without any gap.
 */
const PICTURE = 15, BITS = 18, GLASS = 2, NO_GAPS = 4;
const CLOSE = .002;
/** Faces that point in no direction of the compass. */
export const SLANTED = 6;

/** How a face lies in its block: its side in the lowest three bits, and then these. */
export const SIDE = 7;
/** It lies against the next block. */
export const FLUSH = 8;
/** It covers that whole side, so its corners can lie in shade. */
export const COVERS = 16;
/** Water and coloured glass, drawn after everything else. */
export const CLEAR = 32;
/** It is a face of water or lava. */
export const FLUID = 64;
/** The side of water or lava for where there is more of the same above. The other sides are for where there is not. */
export const BELOW_MORE = 128;
/** The kinds of fluid. */
const WATER = 1, LAVA = 2;

/** Whether newer tables only add to older ones, so that whatever was made with those stays right. */
export function goesOn(old, now) {
	const kinds = old.firstFace.length - 1;
	return Object.entries(old).every(([name, list]) => {
		const isPerKind = list.length === 65536, end = isPerKind ? kinds : list.length;
		for (let i = 0; i < end; i++) if (!Object.is(list[i], now[name][i])) return false;
		return true;
	});
}

/**
 * Works out the tables from shapes.json.gz. They hold only lists of numbers, so that one worker can do this for all.
 */
export class ShapeTables {
	constructor({ quads, faces, faceQuads, facePlaces, solid, joins, fluid }) {
		/** The faces of a kind of block are those from firstFace[kind] up to firstFace[kind + 1]. */
		this.firstFace = new Uint32Array(faces.length + 1);
		faces.forEach((count, kind) => {
			this.firstFace[kind + 1] = this.firstFace[kind] + count;
		});
		this.facePlaces = Uint8Array.from(facePlaces);
		let quad = 0;
		this.faceQuads = Uint16Array.from(faceQuads, step => quad += step);

		this.isOpaque = new Uint8Array(65536);
		this.isFluid = new Uint8Array(65536);
		/** 0 for what is dry, or else which fluid is there, and how high it stands without more above, in 16ths. */
		this.fluidOf = new Uint8Array(65536);
		this.fluidHeight = new Uint8Array(65536);
		this.joinsItself = new Uint8Array(65536);
		this.throwsShade = new Uint8Array(65536);
		/** Nothing below it is seen from afar. Leaves have gaps, but windows are closed there. */
		this.isRoof = new Uint8Array(65536);
		this.isOpaque[HIDDEN] = 1;
		faces.forEach((count, kind) => {
			this.isOpaque[kind] = solid[kind];
			if (fluid[kind]) {
				for (let i = this.firstFace[kind]; i < this.firstFace[kind + 1]; i++) {
					const place = this.facePlaces[i];
					if (!(place & FLUID) || (place & SIDE) !== UP) continue;
					this.fluidOf[kind] = place & CLEAR ? WATER : LAVA;
					this.isFluid[kind] = place & CLEAR ? 1 : 0;
					this.fluidHeight[kind] = Math.round(quads[1][this.faceQuads[i]] * 16);
				}
			}
			this.joinsItself[kind] = joins[kind];
			this.throwsShade[kind] = solid[kind] || joins[kind] ? 1 : 0;
		});

		const count = quads[0].length;
		this.bits = Uint8Array.from(quads[BITS]);
		this.pictures = Uint16Array.from(quads[PICTURE]);
		faces.forEach((_, kind) => {
			const own = this.faceQuads.subarray(this.firstFace[kind], this.firstFace[kind + 1]);
			this.isRoof[kind] = solid[kind] || own.some(quad => this.bits[quad] & GLASS) ? 1 : 0;
		});
		/** Along which axis both edges run, and which way. */
		this.alongAxis = new Uint8Array(count);
		this.alongWay = new Int8Array(count);
		this.upAxis = new Uint8Array(count);
		this.upWay = new Int8Array(count);
		/** Bit 1: may be joined with the next one along; bit 2: with the next one up. */
		this.joins = new Uint8Array(count);
		this.isSmall = new Uint8Array(count);
		this.facing = new Uint8Array(count);
		/** The rectangle it covers on its side, four numbers each; not a number when it is slanted. */
		this.rectangles = new Float32Array(count * 4).fill(NaN);
		const one = new Float64Array(quads.length);
		for (let i = 0; i < count; i++) {
			for (let k = 0; k < quads.length; k++) one[k] = quads[k][i];
			this.#lookAt(one, i);
		}
		/** The level tops of water. */
		this.isSurface = new Uint8Array(count);
		faces.forEach((_, kind) => {
			if (!this.isFluid[kind]) return;
			for (let i = this.firstFace[kind]; i < this.firstFace[kind + 1]; i++) {
				if (this.facePlaces[i] & FLUID && this.facing[this.faceQuads[i]] === UP) this.isSurface[this.faceQuads[i]] = 1;
			}
		});
	}

	#lookAt(quad, i) {
		const along = edge(quad, 3, 11), up = edge(quad, 6, 13);
		this.alongAxis[i] = along.axis;
		this.alongWay[i] = along.way;
		this.upAxis[i] = up.axis;
		this.upWay[i] = up.way;
		this.joins[i] = (along.isWhole ? 1 : 0) | (up.isWhole ? 2 : 0);
		// Stalks of bamboo are thin too, but they stand on top of each other, and their leaves would float without them
		const isStalk = [along, up].some(edge => edge.axis === 1 && edge.isWhole) && Math.min(along.length, up.length) > .1;
		this.isSmall[i] = !isStalk && (Math.min(along.length, up.length) <= .19 || along.length * up.length < .06) ? 1 : 0;
		this.facing[i] = facing(quad);
		if (this.facing[i] !== SLANTED && along.way && up.way) {
			let to = i * 4;
			for (let axis = 0; axis < 3; axis++) {
				if (axis === this.facing[i] >> 1) continue;
				const start = quad[axis], end = start + quad[3 + axis] + quad[6 + axis];
				this.rectangles[to++] = Math.min(start, end);
				this.rectangles[to++] = Math.max(start, end);
			}
		}
	}

}

/** What a worker knows about blocks: the tables, and what it finds out with them. */
export class BlockShapes {
	/** Only the slow way to find faces asks again and again for the same. */
	#known;
	#hiding = new Map();

	constructor(tables) {
		Object.assign(this, tables);
		/** For counting faces by quad. Zero before and after. */
		this.counts = new Uint32Array(this.facing.length);
	}

	/** Whether nothing is seen of a block that has only its own kind around it, as deep in the sea or in a wall of glass. */
	hidesItself(block) {
		if (!this.#hiding.has(block)) this.#hiding.set(block, this.#hidesItself(block));
		return this.#hiding.get(block);
	}

	#hidesItself(block) {
		for (let i = this.firstFace[block]; i < this.firstFace[block + 1]; i++) {
			const place = this.facePlaces[i];
			if (place & FLUID) continue;
			if (!(place & FLUSH) || !this.isOpaque[block] && !this.joinsItself[block] && !this.isBehind(this.faceQuads[i], place & SIDE, block)) return false;
		}
		return true;
	}

	/** The same as `isBehind`, for whoever asks for every face. */
	hides(quad, side, next) {
		this.#known ??= new PairCache();
		const known = this.#known.find(quad, next);
		return known < 0 ? this.#known.note(this.isBehind(quad, side, next)) : known === 1;
	}

	/** Whether a face that lies on the edge of its block is wholly behind a face of the next block. */
	isBehind(quad, side, next) {
		const all = this.rectangles, mine = quad * 4;
		for (let i = this.firstFace[next]; i < this.firstFace[next + 1]; i++) {
			const other = this.faceQuads[i], its = other * 4;
			if (!(this.facePlaces[i] & FLUSH) || (this.facePlaces[i] & SIDE) !== (side ^ 1)) continue;
			const bits = this.bits[other];
			if (!(bits & NO_GAPS) && !(bits & GLASS && this.pictures[quad] === this.pictures[other])) continue;
			// Never so when one of them is slanted
			if (all[its] <= all[mine] + CLOSE && all[its + 1] >= all[mine + 1] - CLOSE
				&& all[its + 2] <= all[mine + 2] + CLOSE && all[its + 3] >= all[mine + 3] - CLOSE) return true;
		}
		return false;
	}
}

function edge(quad, from, picture) {
	const x = quad[from], y = quad[from + 1], z = quad[from + 2], length = Math.sqrt(x * x + y * y + z * z);
	const axis = Math.abs(x) > .01 ? 0 : Math.abs(y) > .01 ? 1 : 2, own = quad[from + axis];
	if (Math.abs(own) <= .01 || Math.abs(Math.abs(own) - length) > .001) return { axis: 0, way: 0, isWhole: false, length };
	const du = Math.abs(quad[picture] - quad[9]), dv = Math.abs(quad[picture + 1] - quad[10]);
	const isOne = d => Math.abs(d - 1) < CLOSE;
	const showsWholePicture = isOne(du) && dv < CLOSE || isOne(dv) && du < CLOSE;
	return { axis, way: Math.sign(own), isWhole: isOne(length) && showsWholePicture, length };
}

function facing(quad) {
	const ax = quad[3], ay = quad[4], az = quad[5], bx = quad[6], by = quad[7], bz = quad[8];
	const x = ay * bz - az * by, y = az * bx - ax * bz, z = ax * by - ay * bx;
	const least = .999 * Math.sqrt(x * x + y * y + z * z);
	if (Math.abs(x) > least) return x > 0 ? 1 : 0;
	if (Math.abs(y) > least) return y > 0 ? 3 : 2;
	return Math.abs(z) > least ? z > 0 ? 5 : 4 : SLANTED;
}

/** Remembers yes or no for pairs of numbers, without making an object for each: this is asked for every face. */
class PairCache {
	static #SIZE = 1 << 18;
	#first = new Int32Array(PairCache.#SIZE).fill(-1);
	#second = new Int32Array(PairCache.#SIZE);
	#answers = new Uint8Array(PairCache.#SIZE);
	#count = 0;
	#pair = [0, 0, 0];

	/** Returns 0 or 1, or -1 when the pair is new. Then `note` takes its answer. */
	find(first, second) {
		let at = (Math.imul(first, 40503) ^ Math.imul(second, 30011)) & PairCache.#SIZE - 1;
		while (this.#first[at] !== -1) {
			if (this.#first[at] === first && this.#second[at] === second) return this.#answers[at];
			at = at + 1 & PairCache.#SIZE - 1;
		}
		this.#pair[0] = first;
		this.#pair[1] = second;
		this.#pair[2] = at;
		return -1;
	}

	/** Remembers the answer for the pair that was looked for last, and returns it. */
	note(answer) {
		if (this.#count > PairCache.#SIZE * .7) {
			this.#first.fill(-1);
			this.#count = 0;
			return answer;
		}
		const [first, second, at] = this.#pair;
		this.#first[at] = first;
		this.#second[at] = second;
		this.#answers[at] = answer ? 1 : 0;
		this.#count++;
		return answer;
	}
}
