// The land from far away: a flat top for every column, and walls down to lower neighbours. What floats has a bottom as well.
import { SIZE, WIDE, readGround } from './piece.js';
import { DOWN, EAST, FaceList, isOnEdge, NORTH, SOUTH, UP, WEST } from './mesh-parts.js';

const AROUND = [[-1, WEST], [1, EAST], [-WIDE, NORTH], [WIDE, SOUTH]];
/** Where two versions of the land meet, walls go down this far, so that no gap shows. */
const SKIRT = 12;

/** A top is darker for every neighbour that is higher than this, as slopes are from closer by. */
const HIGHER = 3;

/** Rounded, as cells and pictures round theirs. The colour of the open sea comes from here, and sea.js makes it one that pictures can have. */
const packed = (red, green, blue) => part(red, 31) << 11 | part(green, 63) << 5 | part(blue, 31);
const part = (colour, most) => (colour * most / 255 + .5) | 0;

function addFloating(list, { cells, tops, bottoms, red, green, blue }) {
	const at = new Map();
	for (let i = 0; i < cells.length; i++) at.set(cells[i], i);
	for (let i = 0; i < cells.length; i++) {
		const cell = cells[i], x = cell % WIDE, z = cell / WIDE | 0;
		if (x < 1 || x > SIZE || z < 1 || z > SIZE) continue;
		const colour = packed(red[i], green[i], blue[i]), top = tops[i], bottom = bottoms[i], place = x - 1 | z - 1 << 6;
		list.add((place | top << 12 | UP << 21) >>> 0, colour);
		list.add((place | bottom << 12 | DOWN << 21) >>> 0, colour);
		for (let way = 0; way < AROUND.length; way++) {
			const side = AROUND[way][1], next = isOnEdge(side, x, z) ? undefined : at.get(cell + AROUND[way][0]);
			// Where the next one hides only the lower part of the wall, that is left out
			const low = next !== undefined && bottoms[next] <= bottom ? Math.max(bottom, tops[next]) : bottom;
			if (low < top) list.add((place | top << 12 | side << 21) >>> 0, colour | top - low << 16);
		}
	}
}

export function meshGround(bytes) {
	const { heights, red, green, blue, floating } = readGround(bytes);
	const list = new FaceList();
	for (let z = 1; z <= SIZE; z++) {
		for (let x = 1; x <= SIZE; x++) {
			const i = z * WIDE + x;
			const y = heights[i];
			if (!y) continue;
			const colour = packed(red[i], green[i], blue[i]);
			const place = x - 1 | z - 1 << 6 | y << 12;
			let higher = 0;
			for (let way = 0; way < AROUND.length; way++) if (heights[i + AROUND[way][0]] > y + HIGHER) higher++;
			list.add((place | UP << 21) >>> 0, colour | higher << 25);
			for (let way = 0; way < AROUND.length; way++) {
				const side = AROUND[way][1];
				let low = heights[i + AROUND[way][0]];
				if (isOnEdge(side, x, z)) low = Math.max(1, Math.min(low, y - SKIRT));
				if (low && low < y) list.add((place | side << 21) >>> 0, colour | y - low << 16);
			}
		}
	}
	if (floating.cells.length) addFloating(list, floating);
	return { solid: list.finish(), clear: new Uint32Array(0) };
}
