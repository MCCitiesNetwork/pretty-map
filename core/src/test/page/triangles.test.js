// How flat areas are cut into triangles. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { areaOf, triangles } from '../../main/resources/web/triangles.js';

let seed = 11;
const random = most => (seed = seed * 48_271 % 2_147_483_647) / 2_147_483_647 * most;

const square = (x, z, size) => [[x, z], [x + size, z], [x + size, z + size], [x, z + size]];
const around = (count, reachAt, x = 0, z = 0) => Array.from({ length: count }, (_, i) => {
	const turn = i / count * Math.PI * 2, reach = reachAt(i);
	return [x + Math.cos(turn) * reach, z + Math.sin(turn) * reach];
});

function comb(teeth) {
	const ring = Array.from({ length: teeth }, (_, i) => [[i * 4, 0], [i * 4, 900], [i * 4 + 2, 900], [i * 4 + 2, 0]]).flat();
	return [...ring, [teeth * 4, -10], [0, -10]];
}

function spiral(count) {
	const side = off => Array.from({ length: count / 2 }, (_, i) => {
		const turn = i / count * 80, reach = 100 + off + 20 * turn;
		return [Math.cos(turn) * reach, Math.sin(turn) * reach];
	});
	return [...side(0), ...side(10).reverse()];
}

const turned = ring => ring.map(([x, z]) => [z, -x]);
/** A corner at each block of each side, as claims have. */
const blocks = square(0, 0, 200).flatMap(([x, z], i) => Array.from({ length: 200 }, (_, k) => [[x + k, z], [x, z + k], [x - k, z], [x, z - k]][i]));

const SHAPES = {
	triangle: [[[0, 0], [10, 0], [3, 8]]],
	'one that goes the other way': [square(0, 0, 30).reverse()],
	ragged: [around(3000, () => 300 + random(200))],
	comb: [comb(500)],
	'comb on its side': [turned(comb(500))],
	spiral: [spiral(2000)],
	'a corner at each block': [blocks],
	'a corner at each block, and a bay': [[...blocks.slice(0, 100), [100, 90], ...blocks.slice(100)]],
	'one hole': [square(0, 0, 100), square(40, 40, 20)],
	'holes that go either way': [square(0, 0, 100), square(10, 10, 20), square(50, 10, 20).reverse()],
	'many holes in rows': [square(0, 0, 2000), ...Array.from({ length: 900 }, (_, i) => square(10 + i % 30 * 60, 10 + Math.floor(i / 30) * 60, 25))],
	'a hole whose closest corner is behind a slit': [[[0, 0], [1000, 0], [1000, 1900], [1001, 1900], [1001, 0], [1090, 0], [1100, 1000], [1090, 2000], [0, 2000]], square(900, 970, 50)],
	'holes in a ragged one': [around(400, () => 700 + random(200)), ...Array.from({ length: 25 }, (_, i) => around(9, () => 20 + random(20), i % 5 * 120 - 240, Math.floor(i / 5) * 120 - 240))],
};

function isInside(ring, x, z) {
	let is = false;
	ring.forEach(([aX, aZ], i) => {
		const [bX, bZ] = ring[(i + 1) % ring.length];
		if (aZ > z !== bZ > z && x < aX + (z - aZ) / (bZ - aZ) * (bX - aX)) is = !is;
	});
	return is;
}

const size = ring => Math.abs(areaOf(ring));
const cut = rings => {
	const [outline, ...holes] = rings, places = triangles(outline, holes);
	return Array.from({ length: places.length / 3 }, (_, i) => places.slice(i * 3, i * 3 + 3));
};

for (const [name, rings] of Object.entries(SHAPES)) {
	test(`${name}: all of it is covered once`, () => {
		const [outline, ...holes] = rings, all = cut(rings);
		const wanted = size(outline) - holes.reduce((sum, hole) => sum + size(hole), 0), got = all.reduce((sum, triangle) => sum + size(triangle), 0);
		assert.ok(Math.abs(got - wanted) < wanted * 1e-6, `${got} instead of ${wanted}`);
		const [least, most] = [Math.min, Math.max].map(pick => [0, 1].map(k => outline.reduce((best, corner) => pick(best, corner[k]), outline[0][k])));
		for (let i = 0; i < 300; i++) {
			const [x, z] = [0, 1].map(k => least[k] + random(most[k] - least[k]));
			const times = all.filter(triangle => isInside(triangle, x, z)).length;
			assert.equal(times, isInside(outline, x, z) && !holes.some(hole => isInside(hole, x, z)) ? 1 : 0, `${x}, ${z}`);
		}
	});

	test(`${name}: no seam shows, as each side inside is shared as a whole`, () => {
		const times = new Map(), sides = rings.flatMap(ring => ring.map((a, i) => [a, ring[(i + 1) % ring.length]]));
		for (const triangle of cut(rings).filter(triangle => size(triangle) > 1e-9)) {
			triangle.forEach((a, i) => {
				const key = [a, triangle[(i + 1) % 3]].map(String).sort().join(' ');
				times.set(key, (times.get(key) ?? 0) + 1);
			});
		}
		const isOn = ([x, z], [[aX, aZ], [bX, bZ]]) => Math.abs((bX - aX) * (z - aZ) - (bZ - aZ) * (x - aX)) < 1e-6 * Math.hypot(bX - aX, bZ - aZ)
			&& (x - aX) * (x - bX) + (z - aZ) * (z - bZ) <= 1e-6;
		for (const [key, count] of times) {
			if (count === 2) continue;
			assert.equal(count, 1, key);
			const [a, b] = key.split(' ').map(place => place.split(',').map(Number)), middle = [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2];
			assert.ok(sides.some(side => isOn(middle, side)), `${key} lies inside and has land on one side only`);
		}
	});
}

test('an outline that crosses itself does not hold up the page', () => {
	// It takes a fifth of a second, on a busy computer 12 times as long, and without PATIENCE in triangles.js more than a minute
	const start = performance.now();
	triangles(Array.from({ length: 10_000 }, () => [random(1000), random(1000)]));
	assert.ok(performance.now() - start < 20_000);
});
