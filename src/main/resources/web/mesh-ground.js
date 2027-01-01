// The land from far away: a flat top for every column, and walls down to lower neighbours. What floats has a bottom as well.
import { free } from './free.js';
import { SIZE, WIDE, readGround } from './piece.js';
import { DOWN, EAST, FaceList, isOnEdge, NORTH, SOUTH, UP, WEST } from './mesh-parts.js';

const AROUND = [[-1, WEST], [1, EAST], [-WIDE, NORTH], [WIDE, SOUTH]];

/** Where two versions of the land meet, walls go down this far, so that no gap shows. */
const SKIRT = 12;

/** A top is darker for every neighbour that is higher than this, as slopes are from closer by. */
const HIGHER = 3;
/** As many squares along each side as in fade.js. */
const SQUARES = 8, CELLS = SIZE / SQUARES;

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

/** Whether a face looks out over the edge of its square. */
const isAtSquare = (side, x, z) => side === WEST && x % CELLS === 1 || side === EAST && x % CELLS === 0
	|| side === NORTH && z % CELLS === 1 || side === SOUTH && z % CELLS === 0;

const squareOf = face => (face >>> 6 & 63) * SQUARES / SIZE << 3 | (face & 63) * SQUARES / SIZE;

/** Puts the faces of each square together. Returns where each square begins, and last where all end. */
function sortBySquare(faces) {
	const starts = new Int32Array(SQUARES * SQUARES + 1), unsorted = faces.slice();
	for (let i = 0; i < faces.length; i += 2) starts[squareOf(faces[i]) + 1]++;
	for (let i = 1; i < starts.length; i++) starts[i] += starts[i - 1];
	const next = starts.slice();
	for (let i = 0; i < unsorted.length; i += 2) {
		const at = 2 * next[squareOf(unsorted[i])]++;
		faces[at] = unsorted[i];
		faces[at + 1] = unsorted[i + 1];
	}
	free(unsorted);
	return starts;
}

/** From where to where the land of each square reaches, two heights for each. Without any land the first is the higher one. */
function spansOf(faces) {
	const spans = new Int16Array(2 * SQUARES * SQUARES).map((_, i) => i & 1 ? -1 : 1 << 10);
	for (let i = 0; i < faces.length; i += 2) {
		const square = squareOf(faces[i]), top = faces[i] >>> 12 & 511;
		spans[2 * square] = Math.min(spans[2 * square], top - (faces[i + 1] >>> 16 & 511));
		spans[2 * square + 1] = Math.max(spans[2 * square + 1], top);
	}
	return spans;
}

/**
 * The land, and behind it in the same list walls around each of 8 x 8 squares, all the way down. Only a square that is drawn alone needs those, or one could
 * look in below its neighbours: see hidden.js. `starts` says where the faces of each square begin in both parts, and `spans` how low and high the land reaches.
 */
export function meshGround(bytes) {
	const { heights, red, green, blue, floating } = readGround(bytes);
	const list = new FaceList(), walls = new FaceList();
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
				const hasWall = low && low < y;
				if (hasWall) list.add((place | side << 21) >>> 0, colour | y - low << 16);
				const from = hasWall ? low : y;
				if (isAtSquare(side, x, z)) walls.add((x - 1 | z - 1 << 6 | from << 12 | side << 21) >>> 0, colour | from << 16);
			}
		}
	}
	if (floating.cells.length) addFloating(list, floating);
	const count = list.length, solid = new Uint32Array(count + walls.length);
	solid.set(list.used());
	solid.set(walls.used(), count);
	free(list.numbers, walls.numbers);
	const land = solid.subarray(0, count), starts = [sortBySquare(land), sortBySquare(solid.subarray(count)).map(start => start + count / 2)];
	return { solid, count: count / 2, starts, spans: spansOf(land), clear: new Uint32Array(0) };
}
