// Which faces the city from some way off is made of, and how each cell of them looks. Reads them as shaders.js does.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { meshCells } from '../../main/resources/web/mesh-cells.js';
import { COLUMNS, HIDDEN, WIDE } from '../../main/resources/web/runs.js';

const SIZE = 64, LOWEST = 5, WHITE = 32767, WORN = 1 << 15, LIKE_TOP = 7, NO_COLOUR = 1;
const [WEST, EAST, DOWN, UP, NORTH, SOUTH] = [0, 1, 2, 3, 4, 5];
const STEPS = [[-1, 0, 0], [1, 0, 0], [0, -1, 0], [0, 1, 0], [0, 0, -1], [0, 0, 1]];

/** A piece as the server writes it. `kindAt` says what is in each cell: a colour and 1 more, 0 for air. */
function write(height, kindAt) {
	const counts = [], lengths = [], kinds = [], table = [];
	for (let column = 0; column < COLUMNS; column++) {
		const all = Array.from({ length: height }, (_, y) => kindAt(column % WIDE - 1, y, (column / WIDE | 0) - 1));
		const ends = all.map((kind, y) => y + 1).filter(y => all[y] !== all[y - 1]);
		counts.push(ends.length);
		ends.forEach((end, i) => {
			if (end < height) lengths.push(end - (ends[i - 1] ?? 0));
			if (!table.includes(all[end - 1])) table.push(all[end - 1]);
			kinds.push(table.indexOf(all[end - 1]));
		});
	}
	const split = numbers => [...numbers.map(n => n & 255), ...numbers.map(n => n >> 8)];
	return Uint8Array.from([LOWEST, 0, height & 255, height >> 8, table.length & 255, table.length >> 8, ...split(table), ...split(counts),
		...split(lengths), ...split(kinds)]);
}

/** Every cell of every face: 'side x y z' and its look, from the lowest bit: colour 15, whether it wears the picture 1, light 3. */
function cellsOf({ solid, first, parts }) {
	const looks = new Map();
	let face = first;
	parts.forEach((count, side) => {
		for (const end = face + count; face < end; face++) {
			const a = solid[2 * face], b = solid[2 * face + 1], w = (b >>> 16 & 31) + 1, h = (b >>> 21 & 31) + 1;
			assert.equal(a >>> 21 & 7, side);
			for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) {
				const [x, y, z] = side < 2 ? [0, j, i] : side < 4 ? [i, 0, j] : [i, j, 0];
				const place = [side, (a & 63) + x, (a >>> 12 & 511) - LOWEST + y, (a >>> 6 & 63) + z].join(' ');
				assert.ok(!looks.has(place), `${place} is there twice`);
				const own = b >>> 29 & 1 ? solid[(b & 32767 | a >>> 24 << 15) + j * w + i] : b & 65535 | (b >>> 26 & 7) << 16;
				assert.equal(own >>> 15 & 1, b >>> 15 & 1, 'the whole face wears the picture or none of it');
				looks.set(place, own);
			}
		}
	});
	return looks;
}

/** The same, looked up for each cell alone. Around the piece there has to be air. */
function expected(height, kindAt, isWorn) {
	const kind = (x, y, z) => y < 0 ? HIDDEN : y >= height || Math.min(x, z) < -1 || Math.max(x, z) > SIZE ? 0 : kindAt(x, y, z), looks = new Map();
	const topOf = (x, z) => {
		let y = height - 1;
		while (y >= 0 && !kind(x, y, z)) y--;
		return y;
	};
	for (let x = 0; x < SIZE; x++) for (let z = 0; z < SIZE; z++) for (let y = 0; y < height; y++) {
		const own = kind(x, y, z);
		if (!own || own === HIDDEN) continue;
		STEPS.forEach(([dx, dy, dz], side) => {
			const [ax, ay, az] = [x + dx, y + dy, z + dz];
			if (kind(ax, ay, az)) return;
			let light = [[0, 0], [0, 0], [-1, 0], [1, 0], [0, -1], [0, 1]].filter(([i, j]) => topOf(ax + i, az + j) < ay).length;
			const isBeside = [-1, 0, 1].some(i => [-1, 0, 1].some(j => kind(ax + i, ay, az + j)));
			if (side === UP && light === 6 && isBeside) light = 5;
			const colour = isWorn && y === topOf(x, z) && (side === UP || own === NO_COLOUR) ? WORN : own - 1;
			looks.set([side, x, y, z].join(' '), colour | light << 16);
		});
	}
	return looks;
}

/** Numbers that look random and are the same each time. */
function dice(seed) {
	let last = seed;
	return most => {
		last = Math.imul(last, 1103515245) + 12345 >>> 0;
		return (last >>> 8) % most;
	};
}

const isInside = (x, z) => Math.min(x, z) >= 0 && Math.max(x, z) < SIZE;

/** Houses of many colours, and things that stand or float anywhere. White is the colour that comes closest to other marks. */
function town(seed, height) {
	const roll = dice(seed), cells = new Uint16Array(SIZE * SIZE * height), colours = [WHITE + 1, 1, 2, 500, 12000];
	const put = (x, y, z) => { cells[(z * SIZE + x) * height + y] = colours[roll(roll(3) ? 2 : 5)]; };
	for (let z = 0; z < SIZE; z++) for (let x = 0; x < SIZE; x++) for (let y = (x >> 3) * 5 + (z >> 3) * 7 & 15; y >= 0; y--) put(x, y, z);
	for (let i = 0; i < 300; i++) put(roll(SIZE), roll(height), roll(SIZE));
	return (x, y, z) => isInside(x, z) ? cells[(z * SIZE + x) * height + y] : 0;
}

for (const isWorn of [false, true]) {
	test(`every side that can be seen is there once and has its own look${isWorn ? ', also with a picture on top' : ''}`, () => {
		for (const seed of [1, 2]) {
			const height = 20, kindAt = town(seed, height), piece = meshCells(write(height, kindAt), isWorn);
			const faces = piece.parts.reduce((sum, count) => sum + count, 0), looks = cellsOf(piece);
			assert.deepEqual([...looks].sort(), [...expected(height, kindAt, isWorn)].sort());
			assert.equal(piece.solid.length, 2 * (piece.first + faces));
			assert.ok(piece.first > 0, 'some are joined');
			assert.ok(piece.solid.length < 2 * looks.size, 'and that saves room');
		}
	});
}

test('a wall of many colours is one face on each side', () => {
	const kindAt = (x, y, z) => z === 9 && x >= 10 && x < 42 && y < 12 ? 1 + (x + 2 * y) % 5 : 0;
	const { parts, first } = meshCells(write(12, kindAt), false);
	assert.deepEqual(parts, [1, 1, 0, 1, 1, 1]);
	assert.equal(2 * first, 2 * 32 * 12 + 2 * 12 + 32, 'one look for each cell');
});

test('cells find their looks also when there are very many', () => {
	const colourAt = (x, y, z) => (x * 7 + y * 31 + z) % 1000, kindAt = (x, y, z) => isInside(x, z) && z % 4 === 0 ? 1 + colourAt(x, y, z) : 0;
	const piece = meshCells(write(40, kindAt), false);
	assert.ok(2 * piece.first > 1 << 16);
	for (const [place, look] of cellsOf(piece)) assert.equal(look & 32767, colourAt(...place.split(' ').slice(1).map(Number)), place);
});

test('one other cell in a plain wall is no reason to write down all of them', () => {
	const kindAt = (x, y, z) => z === 9 && x >= 10 && x < 42 && y < 12 ? x === 20 && y === 6 ? 7 : 1 : 0;
	const { solid } = meshCells(write(12, kindAt), false);
	assert.ok(solid.length / 2 < 60, `${solid.length / 2} faces and pairs of looks`);
});

test('faces that nothing can be joined to stay as they are', () => {
	const kindAt = (x, y, z) => isInside(x, z) && (x + y + z & 1) ? 3 : 0;
	const piece = meshCells(write(6, kindAt), false);
	assert.equal(piece.first, 0);
	// Those at the bottom have none below
	assert.deepEqual(piece.parts, [6, 6, 5, 6, 6, 6].map(layers => layers * SIZE * SIZE / 2));
});

test('water is lit like a top on all sides, and at the edge a wall goes down below it', () => {
	const water = 1 << 15 | 1 + (4 << 10 | 9 << 5 | 20), kindAt = (x, y, z) => isInside(x, z) ? y < 4 ? HIDDEN : y === 4 ? water : 0 : 0;
	const looks = cellsOf(meshCells(write(8, kindAt), true));
	for (const [place, look] of looks) assert.equal(look >>> 16, LIKE_TOP, place);
	assert.equal(looks.get(`${UP} 30 4 30`) & WORN, WORN);
	assert.ok(looks.has(`${WEST} 0 3 30`) && looks.has(`${EAST} 63 3 30`) && !looks.has(`${DOWN} 30 4 30`));
});

/** Flat land, with one place that is higher by a cell. */
const hill = kind => meshCells(write(4, (x, y, z) => y === 0 ? HIDDEN : x === 5 && z === 5 ? [, 33, kind, 0][y] : y === 1 ? NO_COLOUR : 0), true);
const looksOf = (mesh, x, y, z) => [WEST, EAST, UP, NORTH, SOUTH].map(side => cellsOf(mesh).get([side, x, y, z].join(' ')) & 65535);

test('the highest cell without a colour wears the picture on its sides, and others have theirs', () => {
	assert.deepEqual(looksOf(hill(NO_COLOUR), 5, 2, 5), [WORN, WORN, WORN, WORN, WORN]);
	assert.deepEqual(looksOf(hill(33), 5, 2, 5), [32, 32, WORN, 32, 32]);
});

test('what closes the gap to the next piece looks like the land on it', () => {
	const looks = cellsOf(hill(33));
	assert.equal(looks.get(`${WEST} 0 1 0`) & 65535, WORN);
	assert.equal(looks.get(`${EAST} ${SIZE - 1} 1 0`) & 65535, WORN);
});

test('the land beside a step is a little darker, and the step itself is not', () => {
	const looks = cellsOf(hill(33)), lightOn = (x, y, z) => looks.get([UP, x, y, z].join(' ')) >>> 16;
	assert.equal(lightOn(5, 2, 5), 6);
	assert.equal(lightOn(8, 1, 5), 6);
	assert.ok(lightOn(6, 1, 5) < 6);
	assert.equal(lightOn(6, 1, 6), 5, 'across the corner');
});
