// The city from some way off: cells of 2 or 4 blocks. On top they wear a picture with one colour for each block (or for
// 2 x 2 blocks), and everywhere else each has one colour. Faces side by side become one, also different ones where that pays.
import { free } from './free.js';
import { fillGaps, HIDDEN, readCells, readSkin, SIZE, WIDE } from './piece.js';
import { FaceList, join, LONGEST, ShadeBox, SIDE_X, SIDE_Y, SIDE_Z, Skyline, UP } from './mesh-parts.js';

const X = 0, Y = 1, Z = 2;
/** For each side: along which way the face runs, and which way is up on it. */
const LIES = [[Z, Y], [Z, Y], [X, Z], [X, Z], [X, Y], [X, Y]];
const IS_CELL = new Uint8Array(65536).fill(1, 1);
const FULL_LIGHT = 6;
/** Instead of the light of the sky: the face is lit like a top. shaders.js knows this number too. */
const LIKE_TOP = 7;
/** Instead of a colour: the face wears the picture. Colours have 15 bits. */
const WEARS_SKIN = 1 << 15;
/** Instead of the colour of the highest cell of a column, when nobody sees more of it than its top. Rough cells can show a side of
it after all, and that wears the picture too. CoarseCells knows this number too. */
const NO_COLOUR = 1;
/**
 * The look of a cell on one side is one number. From the lowest bit: colour 15, whether it wears the picture 1, light of the sky 3.
 * While faces are joined, one of these says as well that there is a face, and of which kind.
 */
const LIGHT = 16, HAS_COLOUR = 1 << 30, HAS_SKIN = 1 << 29, LOOK = (1 << LIGHT + 3) - 1;
/** In the second number of a face: its cells look different, and their looks are in the list. */
const IS_JOINED = 1 << 29;

/** Cells of water have this on top of their colour. */
const IS_WATER = 1 << 15;
/** How bright the darkest of red, green and blue is in deep and in shallow water: that is the sky in it, more than its colour. */
const DEEP = 5, SHALLOW = 9;
/** How many cells a wall below water goes down, and its colours from deep to shallow water: about those of the ground. */
const BANK = 10, BANK_COLOURS = [[13, 13, 12], [15, 15, 13], [19, 18, 15], [23, 21, 17], [26, 24, 19]].map(([r, g, b]) => r << 10 | g << 5 | b);

/** `isWorn` says that it wears a picture which is not in the piece itself. */
export function meshCells(bytes, isWorn) {
	const piece = readCells(bytes), { lowest, height } = piece;
	// Only the runs are needed here
	free(piece.cells);
	const skyline = new Skyline(piece, IS_CELL), shade = new ShadeBox(piece, IS_CELL);
	const visible = findVisible(piece), skin = readSkin(piece.rest, 0);
	const looks = new Looks(), lists = [];
	for (let side = 0; side < 6; side++) lists.push(joinFaces(side, findFaces(side, piece, visible, skyline, shade, !!skin || isWorn), piece, looks));
	addBanks(lists, visible, lowest);
	free(piece.filled, visible, shade.full);
	const { faces, parts: [first, ...parts] } = join([looks.finish(), ...lists]);
	return { solid: faces, clear: new Uint32Array(0), first, parts, lo: lowest, h: height, skin: fillGaps(skin) };
}

/** Numbers for each run in the list of `findVisible`. */
const RUN = 6;

/**
 * Returns the runs of cells that are not hidden, without the margin, which is only looked at. For each its x, z and colour, whether
 * it is water, the first cell and the one after the last. As objects they would take most of the memory that this needs.
 */
function findVisible({ height, filled }) {
	const runs = new Int32Array(filled.length / 3 * RUN);
	let used = 0;
	for (let i = 0; i < filled.length; i += 3) {
		const column = filled[i] / height | 0, x = column % WIDE, z = column / WIDE | 0;
		if (filled[i + 2] === HIDDEN || x < 1 || x > SIZE || z < 1 || z > SIZE) continue;
		const kind = filled[i + 2], isWater = kind > IS_WATER;
		runs[used++] = x;
		runs[used++] = z;
		runs[used++] = isWater ? kind - IS_WATER : kind;
		runs[used++] = isWater ? 1 : 0;
		runs[used++] = filled[i] - column * height;
		runs[used++] = filled[i + 1] - column * height;
	}
	return runs.subarray(0, used);
}

/** Returns the open faces of one side, slice by slice: where each lies in its slice, and how it looks. */
function findFaces(side, { height }, visible, skyline, shade, hasSkin) {
	const [u] = LIES[side], across = side >> 1, size = [SIZE, height, SIZE], wide = size[u];
	const slices = Array.from({ length: size[across] }, () => null);
	const front = shade.steps[across] * (side & 1 ? 1 : -1);
	// Where faces look out over the edge of the piece
	const isWest = across === X, edge = across === Y ? -1 : side & 1 ? SIZE : 1;

	for (let run = 0; run < visible.length; run += RUN) {
		const x = visible[run], z = visible[run + 1], colour = visible[run + 2], isWater = visible[run + 3], from = visible[run + 4], to = visible[run + 5];
		const onEdge = (isWest ? x : z) === edge, bottom = shade.at(x, 0, z) + front;
		// Only the highest cell of a column: what lies below a bridge is not in the picture
		const highest = hasSkin ? skyline.top(x, z) : -1;
		for (let y = from; y < to; y++) {
			const before = bottom + y;
			let look;
			if (shade.full[before] && y + SIDE_Y[side] < height) {
				// Where two versions meet, the edge goes down a little, so that no gap shows, also below bridges
				const above = before - front + 1;
				if (!onEdge || shade.full[above] && shade.full[above + 1]) continue;
				// Rough water stands a little higher than fine water, and the side of that step would be a dark line
				look = (y === highest ? WEARS_SKIN | HAS_SKIN : colour - 1 | HAS_COLOUR) | (isWater ? LIKE_TOP : FULL_LIGHT) << LIGHT;
			} else {
				// From near by deep water shows no shade of what floats above it, so from afar it has none either
				let light = isWater ? LIKE_TOP : skyline.light(x + SIDE_X[side], y + SIDE_Y[side], z + SIDE_Z[side], 1);
				// Real blocks have shade in the corner of a step
				if (side === UP && light === FULL_LIGHT && shade.isBeside(before)) light--;
				look = (y === highest && (side === UP || colour === NO_COLOUR) ? WEARS_SKIN | HAS_SKIN : colour - 1 | HAS_COLOUR) | light << LIGHT;
			}
			if (across === Y) (slices[y] ??= new FaceList(256)).add((z - 1) * wide + x - 1, look);
			else (slices[isWest ? x - 1 : z - 1] ??= new FaceList(256)).add(y * wide + (isWest ? z : x) - 1, look);
		}
	}
	return slices;
}

/**
 * Below the top of water everything is hidden. Finer pieces have clear water, and through that the sky would show at the
 * edge of this one. So a plain wall closes it there.
 */
function addBanks(lists, visible, lowest) {
	/** For each column of water its lowest cell with something to see, and which colour goes below that. Otherwise -1. */
	const bottoms = new Int16Array(WIDE * WIDE).fill(-1), kinds = BANK_COLOURS.length;
	for (let run = visible.length - RUN; run >= 0; run -= RUN) {
		const x = visible[run], z = visible[run + 1], colour = visible[run + 2], isWater = visible[run + 3], from = visible[run + 4];
		bottoms[z * WIDE + x] = isWater ? from * kinds + Math.round(shallowness(colour - 1) * (kinds - 1)) : -1;
	}
	for (const [side, edge] of [[0, 1], [1, SIZE], [4, 1], [5, SIZE]]) {
		const bottomAt = i => side < 2 ? bottoms[i * WIDE + edge] : bottoms[edge * WIDE + i];
		for (let i = 1; i <= SIZE;) {
			const bottom = bottomAt(i), start = i;
			while (++i <= SIZE && i - start < LONGEST && bottomAt(i) === bottom);
			const y = lowest + (bottom / kinds | 0), high = Math.min(BANK, y);
			if (bottom < 0 || high < 1) continue;
			const x = side < 2 ? edge - 1 : start - 1, z = side < 2 ? start - 1 : edge - 1;
			lists[side].add((x | z << 6 | y - high << 12 | side << 21) >>> 0,
				(BANK_COLOURS[bottom % kinds] | i - start - 1 << 16 | high - 1 << 21 | LIKE_TOP << 26) >>> 0);
		}
	}
	free(bottoms);
}

/** Tells deep water (0) from shallow water (1) by its colour of 15 bits. */
function shallowness(colour) {
	const darkest = Math.min(colour >> 10, colour >> 5 & 31, colour & 31);
	return Math.min(1, Math.max(0, (darkest - DEEP) / (SHALLOW - DEEP)));
}

/**
 * The looks of the cells of joined faces, row by row. They come before the faces in the list of a piece, and shaders.js finds
 * them there for each pixel. So a wall of many colours is one face.
 */
class Looks {
	#list = new FaceList(1 << 13);

	/**
	 * Adds the looks of `w` x `h` cells of a mask that is `wide`, beginning at `from`, and returns the place of the first. Or
	 * returns -1 when they would take more room than the faces that become one.
	 */
	add(mask, from, w, h, wide) {
		const list = this.#list, start = list.length;
		list.need(w * h);
		const { numbers } = list;
		let at = start, faces = 0;
		for (let row = 0; row < h; row++) {
			for (let first = from + row * wide, k = first; k < first + w; k++) {
				const look = mask[k];
				numbers[at++] = look & LOOK;
				// One that goes on neither from the west nor from below would begin a face of its own, so there would be this many or more
				if (!(k > first && mask[k - 1] === look) && !(row && mask[k - wide] === look)) faces++;
			}
		}
		// Each face takes two numbers
		if (2 + w * h > 2 * faces) return -1;
		list.length = at;
		return start;
	}

	/** Returns the list, filled up to whole faces. */
	finish() {
		this.#list.need(1);
		this.#list.length += this.#list.length & 1;
		return this.#list;
	}
}

/**
 * Covers each slice with as few rectangles as a simple search finds: first as wide as possible, then as high. Cells that look
 * different get one together where that takes no more room.
 */
function joinFaces(side, slices, { height, lowest }, looks) {
	const [u, v] = LIES[side], across = side >> 1, size = [SIZE, height, SIZE], wide = size[u], high = size[v];
	const mask = new Uint32Array(wide * high), list = new FaceList(), at = [0, 0, 0];
	// Between which places each row of the mask has faces: most of it is empty
	const firsts = new Uint8Array(high), lasts = new Int8Array(high);
	// Below which row of each column joining different cells was tried and did not pay
	const settled = new Uint16Array(wide);
	slices.forEach((slice, depth) => {
		if (!slice) return;
		const { numbers, length } = slice;
		at[across] = depth;
		firsts.fill(SIZE);
		lasts.fill(-1);
		settled.fill(0);
		for (let n = 0; n < length; n += 2) {
			const place = numbers[n], j = place / wide | 0, i = place - j * wide;
			mask[place] = numbers[n + 1];
			if (i < firsts[j]) firsts[j] = i;
			if (i > lasts[j]) lasts[j] = i;
		}
		for (let j = 0; j < high; j++) {
			for (let i = firsts[j]; i <= lasts[j]; i++) {
				const k = j * wide + i, look = mask[k];
				if (!look) continue;
				at[u] = i;
				at[v] = j;
				const place = at[X] | at[Z] << 6 | at[Y] + lowest << 12 | side << 21;
				let w = 1, h = 1;
				if (j >= settled[i]) {
					const kind = look & (HAS_COLOUR | HAS_SKIN);
					while (w < LONGEST && i + w < wide && mask[k + w] & kind) w++;
					while (h < LONGEST && j + h < high && isRowOf(mask, k + h * wide, w, kind)) h++;
					const first = w * h > 1 ? looks.add(mask, k, w, h, wide) : -1;
					if (first >= 0) {
						list.add((place | first >>> 15 << 24) >>> 0, (first & 32767 | look & WEARS_SKIN | w - 1 << 16 | h - 1 << 21 | IS_JOINED) >>> 0);
						wipe(mask, k, w, h, wide);
						continue;
					}
					settled.fill(j + h, i, i + w);
					w = h = 1;
				}
				while (w < LONGEST && i + w < wide && mask[k + w] === look) w++;
				while (h < LONGEST && j + h < high && isRow(mask, k + h * wide, w, look)) h++;
				list.add(place, look & 65535 | w - 1 << 16 | h - 1 << 21 | (look >>> LIGHT & 7) << 26);
				wipe(mask, k, w, h, wide);
			}
		}
		free(numbers);
	});
	free(mask);
	return list;
}

/** Takes a face out of the mask. */
function wipe(mask, from, w, h, wide) {
	for (let row = 0; row < h; row++) {
		for (let k = from + row * wide, end = k + w; k < end; k++) mask[k] = 0;
	}
}

function isRowOf(mask, from, length, kind) {
	for (let i = from; i < from + length; i++) if (!(mask[i] & kind)) return false;
	return true;
}

function isRow(mask, from, length, look) {
	for (let i = from; i < from + length; i++) if (mask[i] !== look) return false;
	return true;
}
