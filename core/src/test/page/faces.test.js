// The two ways to find the faces of real blocks: in WebAssembly, and without it. Both have to find the very same ones.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { BELOW_MORE, BlockShapes, CLEAR, COVERS, FLUID, FLUSH, ShapeTables } from '../../main/resources/web/block-shapes.js';
import { meshBlocks, meshSlowly } from '../../main/resources/web/mesh-blocks.js';
import { AIR, COLUMNS, HIDDEN, ROOM, WIDE } from '../../main/resources/web/piece.js';
import { isRunning, meshQuickly } from '../../main/resources/web/quick-faces.js';

const [DOWN, UP] = [2, 3], NO_GAPS = 4, GLASS = 2, LOWEST = 70;

/** Always the same numbers for the same seed. */
function dice(seed) {
	return below => {
		seed = Math.imul(seed ^ seed >>> 15, 0x2c1b3c6d) + 0x9e3779b9 | 0;
		return ((seed ^ seed >>> 13) >>> 0) % below;
	};
}

/** Writes down kinds of block as shapes.json does. */
class Shapes {
	#quads = Array.from({ length: 19 }, () => []);
	#about = { faces: [], faceQuads: [], facePlaces: [], solid: [], joins: [], fluid: [] };
	#last = 0;

	/** Faces are { side, place, box: [from, to], bits, picture, isWhole, isBack, isSlanted }, with the box in 16ths of a block. */
	add(faces, { solid = 0, joins = 0, fluid = 0 } = {}) {
		for (const face of faces) {
			const quad = this.#quads[0].length;
			this.#quad(face).forEach((number, i) => this.#quads[i].push(number));
			this.#about.faceQuads.push(quad - this.#last);
			this.#about.facePlaces.push(face.side | face.place);
			this.#last = quad;
		}
		for (const [name, value] of Object.entries({ faces: faces.length, solid, joins, fluid })) this.#about[name].push(value);
		return this;
	}

	#quad({ side, box: [from, to], bits = NO_GAPS, picture = 1, isWhole = true, isBack = false, isSlanted = false }) {
		const axis = side >> 1, corner = from.map(n => n / 16), along = [0, 0, 0], up = [0, 0, 0];
		corner[axis] = (side & 1 ? to : from)[axis] / 16;
		// The edges run so that the face looks out, or for `isBack` from the far end
		const [a, b] = side & 1 ? [(axis + 1) % 3, (axis + 2) % 3] : [(axis + 2) % 3, (axis + 1) % 3];
		along[a] = (to[a] - from[a]) / 16;
		up[b] = (to[b] - from[b]) / 16;
		if (isBack) {
			for (const [edge, i] of [[along, a], [up, b]]) {
				corner[i] += edge[i];
				edge[i] *= -1;
			}
		}
		if (isSlanted) along[axis] = .5;
		const end = isWhole ? 1 : .5;
		return [...corner, ...along, ...up, 0, 0, end, 0, 0, end, picture, 0, side, bits];
	}

	get tables() {
		return new ShapeTables({ quads: this.#quads, ...this.#about });
	}
}

const FULL = [[0, 0, 0], [16, 16, 16]], sides = [0, 1, 2, 3, 4, 5];
const cube = (more = {}, place = FLUSH | COVERS) => sides.map(side => ({ side, place, box: FULL, ...more }));

function fluid(height, place) {
	const walls = sides.filter(side => side !== DOWN && side !== UP), bits = 0;
	return [{ side: UP, place: place | FLUID, box: [[0, 0, 0], [16, height, 16]], bits }, { side: DOWN, place: place | FLUID | FLUSH, box: FULL, bits },
		...walls.map(side => ({ side, place: place | FLUID | FLUSH, box: [[0, 0, 0], [16, height, 16]], bits })),
		...walls.map(side => ({ side, place: place | FLUID | FLUSH | BELOW_MORE, box: FULL, bits }))];
}

/** Kinds of block of every sort, and then some that chance has made. */
function manyShapes(roll, chance) {
	const shapes = new Shapes().add([]).add(cube(), { solid: 1 }).add(cube({ isBack: true, picture: 2 }), { solid: 1 }).add(cube({ isWhole: false }), { solid: 1 })
		.add(cube({ bits: GLASS, picture: 3 }), { joins: 1 }).add(cube({ bits: GLASS, picture: 4 }, FLUSH | COVERS | CLEAR), { joins: 1 })
		.add(cube({ bits: 0, picture: 5 })).add(fluid(14, CLEAR), { fluid: 1 }).add(fluid(7, CLEAR), { fluid: 1 }).add(fluid(14, 0), { fluid: 1 })
		.add([...fluid(14, CLEAR), ...cube({ isSlanted: true, bits: 0 }, 0).slice(0, 2)], { fluid: 1 })
		.add(sides.map(side => ({ side, place: side === UP ? 0 : FLUSH | COVERS, box: [[0, 0, 0], [16, 8, 16]] })))
		.add([0, 5].map(side => ({ side, place: 0, box: FULL, bits: 0, isSlanted: true })));
	for (let i = 0; i < chance; i++) {
		// Some have more faces than fit into one number
		shapes.add(Array.from({ length: 1 + roll(i % 8 ? 12 : 60) }, () => {
			const from = [roll(8), roll(8), roll(8)], to = from.map(n => n + 1 + roll(16 - n)), side = roll(6), isFlush = roll(2);
			if (isFlush) (side & 1 ? to : from)[side >> 1] = side & 1 ? 16 : 0;
			const isAll = isFlush && !roll(3);
			return { side, place: (isFlush ? FLUSH : 0) | (isAll ? COVERS : 0) | (roll(6) ? 0 : CLEAR), box: isAll ? FULL : [from, to], bits: roll(8), picture: roll(4),
				isWhole: !!roll(3), isBack: !roll(3), isSlanted: !isFlush && !roll(4) };
		}), { joins: roll(5) ? 0 : 1 });
	}
	return shapes;
}

/** A piece as the server writes it. `runsAt` gives the kind and the length of each run of a column, from the bottom up. */
function write(height, runsAt) {
	const counts = [], lengths = [], places = [], table = new Map();
	for (let column = 0; column < COLUMNS; column++) {
		const runs = runsAt(column % WIDE, column / WIDE | 0);
		counts.push(runs.length);
		runs.forEach(([kind, length], i) => {
			if (!table.has(kind)) table.set(kind, table.size);
			places.push(table.get(kind));
			if (i < runs.length - 1) lengths.push(length);
		});
	}
	const split = numbers => [...numbers.map(n => n & 255), ...numbers.map(n => n >> 8)];
	return Uint8Array.from([LOWEST, 0, height & 255, height >> 8, table.size & 255, table.size >> 8,
		...[[...table.keys()], counts, lengths, places].flatMap(split)]);
}

/** Hills with a sea and rooms, and all sorts of things on them. The lower `calm` is, the wilder. */
function land(roll, height, kinds, calm) {
	const columns = [], sea = height >> 1;
	return write(height, (x, z) => {
		const west = x && columns.at(-1), north = z && columns.at(-WIDE);
		let runs = roll(calm) ? west || north : null;
		if (!runs) {
			runs = [];
			let left = height;
			const add = (kind, length) => {
				const now = Math.min(left, length);
				if (now > 0 && runs.at(-1)?.[0] !== kind) {
					runs.push([kind, now]);
					left -= now;
				}
			};
			if (roll(20)) {
				add(HIDDEN, roll(sea));
				for (let i = roll(9); i > 0; i--) add(roll(3) ? 1 + roll(kinds) : [AIR, ROOM, 7, 7][roll(4)], 1 + roll(5));
				if (height - left < sea) add(7, sea - height + left);
				if (!roll(3)) add(1 + roll(kinds), 1);
			}
			// What is left is air
			if (left && runs.at(-1)?.[0] === AIR) runs.at(-1)[1] += left;
			else if (left) runs.push([AIR, left]);
		}
		columns.push(runs);
		return runs;
	});
}

/** Water that stands higher here and lower there, in a few kinds, with ice or stone on some of it. */
function ponds(roll, height) {
	return write(height, () => {
		const deep = height - 8 + roll(3), runs = [[1, 2], [7, deep]];
		if (!roll(3)) runs.push([8, 1]);
		if (!roll(3)) runs.push([[1, 5][roll(2)], 1]);
		return [...runs, [AIR, height - runs.reduce((sum, [, length]) => sum + length, 0)]];
	});
}

function assertSame(one, other, what) {
	assert.ok(other, `${what}: the program has done it`);
	assert.deepEqual([other.parts, other.lo, other.h, other.biomes], [one.parts, one.lo, one.h, one.biomes], what);
	for (const list of ['solid', 'clear']) {
		assert.equal(other[list].length, one[list].length, `${what}: how many are ${list}`);
		const at = one[list].findIndex((number, i) => number !== other[list][i]);
		assert.equal(at, -1, `${what}: number ${at} of ${list}`);
	}
}

test('both ways find the same faces', () => {
	for (let seed = 1; seed <= 12; seed++) {
		const roll = dice(seed), chance = 40, tables = manyShapes(roll, chance).tables, known = tables.firstFace.length - 1;
		const quick = new BlockShapes(tables), slow = new BlockShapes(tables);
		for (const [height, calm] of [[1, 3], [24, 1], [60, 6], [120, 40]]) {
			// The last two came after the shapes: nobody knows how they look
			const piece = land(roll, height, known + 1, calm), what = `seed ${seed}, ${height} high`;
			const one = meshSlowly(piece, slow);
			assert.ok(height < 2 || one.solid.length > 1000 && one.clear.length > 100, `${what}: there is something to compare`);
			assertSame(one, meshQuickly(piece, quick), what);
		}
		const pond = ponds(roll, 40);
		assertSame(meshSlowly(pond, slow), meshQuickly(pond, quick), `seed ${seed}, ponds`);
	}
});

test('a piece that needs very much memory is made without the program, and the next one with it', () => {
	const roll = dice(3), shapes = new BlockShapes(manyShapes(roll, 30).tables), small = land(roll, 40, 30, 3);
	// So many different columns that they do not fit, and then so many faces
	const columns = land(roll, 380, 30, 1), faces = write(150, (x, z) => Array.from({ length: 150 }, (_, y) => [x + y + z & 1 ? 6 : AIR, 1]));
	for (const large of [columns, faces]) {
		assert.equal(meshQuickly(large, shapes), null);
		assertSame(meshSlowly(large, shapes), meshBlocks(large, shapes), 'a large piece');
		assertSame(meshSlowly(small, shapes), meshQuickly(small, shapes), 'the one after it');
	}
});

test('newer shapes count at once', () => {
	const roll = dice(5), piece = land(roll, 40, 60, 3), few = new BlockShapes(manyShapes(dice(1), 5).tables), many = new BlockShapes(manyShapes(dice(1), 50).tables);
	for (const shapes of [few, many, few]) assertSame(meshSlowly(piece, shapes), meshQuickly(piece, shapes), 'after new shapes');
	assert.notEqual(meshSlowly(piece, few).solid.length, meshSlowly(piece, many).solid.length);
});

test('a program that fails or is forbidden costs nothing but time', () => {
	const roll = dice(9), piece = land(roll, 40, 30, 3), shapes = new BlockShapes(manyShapes(roll, 20).tables), expected = meshSlowly(piece, shapes);
	const { isBehind } = shapes;
	// It stops halfway through a piece
	let left = 50;
	const stops = new BlockShapes(manyShapes(dice(9), 0).tables);
	stops.isBehind = function (...pair) {
		if (left-- === 0) throw new Error('stopped');
		return isBehind.apply(this, pair);
	};
	assert.equal(meshQuickly(piece, stops), null);
	assert.equal(isRunning(), false);
	assertSame(meshSlowly(piece, stops), meshQuickly(piece, stops), 'the next one is right');
	// And there is none at all, as where a browser or a website forbids it
	const { Instance } = WebAssembly;
	try {
		WebAssembly.Instance = class {
			constructor() {
				throw new Error('forbidden');
			}
		};
		const others = new BlockShapes(shapes);
		for (let i = 0; i < 5; i++) assertSame(expected, meshBlocks(piece, others), 'without the program');
	} finally {
		WebAssembly.Instance = Instance;
	}
	assert.equal(meshQuickly(piece, shapes), null, 'nobody tries again and again');
});
