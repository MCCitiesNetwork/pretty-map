// The land from far away as faces: each square of it lies together, so that one alone can stand in for what nobody sees.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { meshGround } from '../../main/resources/web/mesh-ground.js';
import { COLUMNS, WIDE } from '../../main/resources/web/runs.js';

const SIZE = 64, SQUARES = 8, WALL = 90, LAND = 60;
/** One thing that floats, in the column 20, 30. */
const FLOATING = { cell: 31 * WIDE + 21, top: 200, bottom: 190 };

/** Flat land with one tower, and the sea in the last square. */
function land() {
	const bytes = new Uint8Array(5 * COLUMNS + 9);
	for (let z = 0; z < WIDE; z++) for (let x = 0; x < WIDE; x++) bytes[z * WIDE + x] = x > 56 && z > 56 ? 0 : x === 5 && z === 5 ? WALL : LAND;
	bytes.fill(99, 2 * COLUMNS, 5 * COLUMNS);
	const { cell, top, bottom } = FLOATING;
	bytes.set([cell & 255, cell >> 8, top, 0, bottom, 0, 9, 9, 9], 5 * COLUMNS);
	return bytes;
}

test('every face lies in the square where it stands, and all are there', () => {
	const { solid, count, starts: [starts] } = meshGround(land());
	assert.equal(starts.length, SQUARES * SQUARES + 1);
	assert.equal(starts.at(-1), count);
	const seen = new Set();
	for (let square = 0; square < SQUARES * SQUARES; square++) for (let i = starts[square]; i < starts[square + 1]; i++) {
		const face = solid[2 * i], x = face & 63, z = face >>> 6 & 63;
		assert.equal((z >> 3) * SQUARES + (x >> 3), square);
		seen.add(face);
	}
	assert.equal(seen.size, count, 'none is there twice');
	// A top for each column of land, four walls of the tower, six sides of what floats, and the edges of the piece and of the sea
	const tops = [...seen].filter(face => (face >>> 21 & 7) === 3).length;
	assert.equal(tops, SIZE * SIZE - SQUARES * SQUARES + 1);
});

test('a square that is drawn alone is closed on all sides, all the way down', () => {
	const { solid, starts } = meshGround(land()), SIDES = { 0: [-1, 0], 1: [1, 0], 4: [0, -1], 5: [0, 1] };
	for (const square of [0, 9, 20, 62]) {
		const walls = new Map();
		for (const part of starts) for (let i = part[square]; i < part[square + 1]; i++) {
			const face = solid[2 * i], x = face & 63, z = face >>> 6 & 63, step = SIDES[face >>> 21 & 7], top = face >>> 12 & 511;
			if (!step || (x + step[0] >> 3) === (x >> 3) && (z + step[1] >> 3) === (z >> 3) || top === FLOATING.top) continue;
			const key = [x, z, step].join(), long = solid[2 * i + 1] >>> 16 & 511;
			walls.set(key, [...walls.get(key) ?? [], [top, top - long]]);
		}
		assert.equal(walls.size, 4 * SIZE / SQUARES);
		for (const [key, parts] of walls) {
			assert.equal(parts[0][0], LAND, key);
			assert.equal(parts.at(-1)[1], 0, key);
			parts.slice(1).forEach(([top], i) => assert.equal(top, parts[i][1], 'one goes on where the other ends'));
		}
	}
});

test('the heights of each square hold all that stands or floats there', () => {
	const { spans } = meshGround(land()), at = square => [...spans.subarray(2 * square, 2 * square + 2)];
	assert.deepEqual([0, 9, 3 * SQUARES + 2].map(at), [[LAND - 12, WALL], [LAND, LAND], [LAND, FLOATING.top]]);
	const [low, high] = at(63);
	assert.ok(low > high, 'nothing in the sea');
});
