// Reads the pieces of the map. docs/map-format.md describes them.
import { free } from './free.js';
import { AIR, COLUMNS, readRuns } from './runs.js';
export { AIR, COLUMNS, HIDDEN, WIDE } from './runs.js';

/** Cells along each side of a piece. */
export const SIZE = 64;
/** Colours along each side of what a piece of cells wears on top. */
export const SKIN = 128;

/** Biomes along each side of a piece of blocks: one for each 4 x 4 of them, and one more on each side. */
export const BIOMES_WIDE = 18;

/** The air of rooms, which is seen only through glass. */
export const ROOM = 65534;

/**
 * Returns every cell of a piece of level 0 to 2, column by column, each from the bottom up. And the runs of equal cells:
 * three numbers each, the first cell, the one after the last, and the kind. Most cells are air, which has none.
 */
export function readCells(piece) {
	const { lowest, height, counts, kinds, lengths, rest } = readRuns(piece);
	const cells = new Uint16Array(COLUMNS * height); // starts as air
	const filled = new Uint32Array(kinds.length * 3);
	let used = 0;
	for (let column = 0, run = 0; column < COLUMNS; column++) {
		let from = column * height;
		for (let left = counts[column]; left > 0; left--, run++) {
			const to = from + lengths[run], kind = kinds[run];
			if (kind !== AIR) {
				for (let i = from; i < to; i++) cells[i] = kind;
				filled[used++] = from;
				filled[used++] = to;
				filled[used++] = kind;
			}
			from = to;
		}
	}
	return { lowest, height, cells, filled: filled.subarray(0, used), rest };
}

/**
 * Returns the colours of the tops of a piece of cells, west to east and then north to south, as the graphics chip
 * takes them: five bits each of red, green and blue, and a last one that is 0 where there is nothing. `from` is where the
 * cells end. Null when they are not in the piece itself.
 */
export function readSkin(bytes, from) {
	if (from >= bytes.length) return null;
	const count = bytes[from] | bytes[from + 1] << 8, colours = new Uint16Array(count), spots = SKIN * SKIN;
	for (let i = 0, at = from + 2; i < count; i++) {
		const colour = bytes[at + i] | bytes[at + count + i] << 8;
		colours[i] = colour && (colour - 1 << 1 | 1);
	}
	const skin = new Uint16Array(spots), at = from + 2 + 2 * count, isLong = count > 256;
	for (let i = 0; i < spots; i++) skin[i] = colours[bytes[at + i] | (isLong ? bytes[at + spots + i] << 8 : 0)];
	return skin;
}

/** So many places beyond the last colour are filled. */
const BEYOND = 8;

/**
 * Lets the colours run on a little to where there is nothing. The graphics chip makes smaller copies of a picture, and at
 * the edge of the map those would be mixed with nothing: a dotted line. Not farther, as land without a picture of its own
 * yet shows its plain colours there.
 */
export function fillGaps(colours) {
	if (!colours?.includes(0)) return colours;
	const wide = Math.sqrt(colours.length), last = colours.length - 1;
	for (let row = 0; row < wide; row++) {
		runOn(colours, row * wide, 1, wide);
		runOn(colours, last - row * wide, -1, wide);
	}
	for (let column = 0; column < wide; column++) {
		runOn(colours, column, wide, wide);
		runOn(colours, last - column, -wide, wide);
	}
	return colours;
}

function runOn(colours, from, step, count) {
	let colour = 0, left = 0;
	for (let i = from; count > 0; i += step, count--) {
		if (colours[i]) {
			colour = colours[i];
			left = BEYOND;
		} else if (left > 0) {
			colours[i] = colour;
			left--;
		}
	}
}

/** Returns the four pictures of a file as one. `startIn` says where in a piece its picture begins. */
export function readPicture(file, startIn) {
	const lengths = new DataView(file.buffer, file.byteOffset), wide = 2 * SKIN, all = new Uint16Array(wide * wide);
	for (let i = 0, from = 16; i < 4; i++) {
		const piece = file.subarray(from, from += lengths.getInt32(i * 4, true)), at = ((i >> 1) * wide + (i & 1)) * SKIN;
		const part = piece.length && readSkin(piece, startIn(piece));
		if (!part) continue;
		for (let z = 0; z < SKIN; z++) all.set(part.subarray(z * SKIN, (z + 1) * SKIN), at + z * wide);
		free(part);
	}
	return fillGaps(all);
}

/**
 * Returns how biomes paint a piece of level 0: the colours of grass, leaves and water for each of them, and when there are
 * several, a picture of each of the three for the graphics chip. They come after the blocks. Null when all is as usual.
 */
export function readBiomes(bytes) {
	if (!bytes.length) return null;
	let at = 0;
	const number = () => {
		let value = 0;
		for (let shift = 0; ; shift += 7) {
			const byte = bytes[at++];
			value |= (byte & 127) << shift;
			if (byte < 128) return value;
		}
	};
	const count = number(), colours = bytes.slice(at, at += 9 * count), spots = BIOMES_WIDE * BIOMES_WIDE;
	if (count === 1) return { colours };
	const places = new Uint16Array(spots), picture = new Uint8Array(3 * 4 * spots);
	for (let i = 0, next = at < bytes.length ? number() : spots; i < spots; i++) {
		// Borders run on, so most are like the one to the west or the north
		const west = places[i - 1], north = places[i - BIOMES_WIDE], isFirst = i % BIOMES_WIDE === 0;
		const guess = i < BIOMES_WIDE ? west ?? 0 : !isFirst && north === places[i - BIOMES_WIDE - 1] ? west : north;
		if (next-- > 0) {
			places[i] = guess;
		} else {
			places[i] = number();
			next = at < bytes.length ? number() : spots;
		}
		for (let paint = 0; paint < 3; paint++) {
			for (let c = 0; c < 3; c++) picture[(paint * spots + i) * 4 + c] = colours[(places[i] * 3 + paint) * 3 + c];
		}
	}
	return { colours, picture };
}

/**
 * Returns the heights and colours of a piece of level 3 to 6, west to east and then north to south. And what floats above
 * them: lists of where that is, how high it ends and begins, and its colour.
 */
export function readGround(bytes) {
	const list = i => bytes.subarray(i * COLUMNS, (i + 1) * COLUMNS);
	const heights = new Uint16Array(COLUMNS);
	for (let i = 0; i < COLUMNS; i++) heights[i] = bytes[i] | bytes[COLUMNS + i] << 8;
	const from = 5 * COLUMNS, count = (bytes.length - from) / 9 | 0, part = i => bytes.subarray(from + i * count, from + (i + 1) * count);
	const pairs = i => {
		const low = part(i), high = part(i + 1), all = new Uint16Array(count);
		for (let k = 0; k < count; k++) all[k] = low[k] | high[k] << 8;
		return all;
	};
	const floating = { cells: pairs(0), tops: pairs(2), bottoms: pairs(4), red: part(6), green: part(7), blue: part(8) };
	return { heights, red: list(2), green: list(3), blue: list(4), floating };
}
