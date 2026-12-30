// How areas are cut before they lie on the ground. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { cutForGround } from '../../main/resources/web/marker-ground.js';
import { areaOf } from '../../main/resources/web/triangles.js';

const SPOT = 8, RADIUS = 3000;
let seed = 3;
const random = most => (seed = seed * 48_271 % 2_147_483_647) / 2_147_483_647 * most;

/** An outline that goes in and out, turning either way. */
function ragged(count, size, x = 0, z = 0) {
	const ring = Array.from({ length: count }, (_, i) => {
		const turn = i / count * Math.PI * 2, reach = size * (.6 + random(.4));
		return [x + Math.cos(turn) * reach, z + Math.sin(turn) * reach];
	});
	return random(2) < 1 ? ring : ring.reverse();
}

const round = ring => ring.map(place => place.map(Math.round));
const trianglesOf = ({ corners, order }) => Array.from({ length: order.length / 3 }, (_, i) => [0, 1, 2].map(k => {
	const [x, , z] = corners[order[i * 3 + k]];
	return [x, z];
}));

function isInside(ring, x, z) {
	let is = false;
	ring.forEach(([aX, aZ], i) => {
		const [bX, bZ] = ring[(i + 1) % ring.length];
		if (aZ > z !== bZ > z && x < aX + (z - aZ) / (bZ - aZ) * (bX - aX)) is = !is;
	});
	return is;
}

const SHAPES = {
	square: [[[-20, -20], [21, -20], [21, 33], [-20, 33]]],
	'on the lines of the grid': [[[-36, -36], [44, -36], [44, 28], [-36, 28]]],
	'inside one spot': [[[1, 1], [3, 1], [2, 2.5]]],
	stairs: [round([[0, 0], [160, 0], [160, 16], [48, 16], [48, 32], [96, 32], [96, 112], [0, 112]])],
	ragged: [ragged(60, 200)],
	'many corners': [ragged(3000, 400)],
	'many corners in little room': [round(ragged(500, 90))],
	'a hole that touches the outline in a corner': [[[0, 0], [48, 0], [48, 32], [32, 32], [32, 48], [0, 48]], [[16, 16], [32, 16], [32, 32], [16, 32]]],
	'an outline that meets itself in a corner': [[[0, 0], [48, 0], [48, 32], [32, 32], [32, 16], [16, 16], [16, 32], [32, 32], [32, 48], [0, 48]]],
	'gaps that meet in their corners': [[[0, 0], [80, 0], [80, 80], [0, 80]], [[16, 16], [32, 16], [32, 32], [16, 32]], [[32, 32], [48, 32], [48, 48], [32, 48]], [[48, 16], [64, 16], [64, 32], [48, 32]]],
	'with holes': [ragged(80, 300), ragged(20, 60, 100, 0), ragged(9, 50, -90, 20), [[0, 60], [30, 60], [30, 90], [0, 90]]],
};

for (const [name, rings] of Object.entries(SHAPES)) {
	for (const middle of [[0, 0], [3000, -2997]]) {
		test(`${name}, counted from ${middle}: all of it is covered once`, () => {
			const all = trianglesOf(cutForGround({ rings, lines: [] }, RADIUS, middle));
			const [outline, ...holes] = rings, size = ring => Math.abs(areaOf(ring));
			const wanted = size(outline) - holes.reduce((sum, hole) => sum + size(hole), 0), got = all.reduce((sum, triangle) => sum + size(triangle), 0);
			assert.ok(Math.abs(got - wanted) < wanted * 1e-6 + 1e-3, `${got} instead of ${wanted}`);
			for (let i = 0; i < 400; i++) {
				const x = random(800) - 400, z = random(800) - 400, times = all.filter(triangle => isInside(triangle, x, z)).length;
				assert.equal(times, isInside(outline, x, z) && !holes.some(hole => isInside(hole, x, z)) ? 1 : 0, `${x}, ${z}`);
			}
		});
	}
}

/** The outline and the gaps of squares side by side. Where two meet in a corner only, a ring stays with its own square. */
function ringsOf(squares, size) {
	const has = (x, z) => squares.has(`${x},${z}`), sides = new Map(), rings = [];
	const note = (x, z, right, down) => sides.set(`${x},${z},${right},${down}`, [x, z, right, down]);
	for (const [x, z] of [...squares].map(square => square.split(',').map(Number))) {
		if (!has(x, z - 1)) note(x, z, 1, 0);
		if (!has(x + 1, z)) note(x + 1, z, 0, 1);
		if (!has(x, z + 1)) note(x + 1, z + 1, -1, 0);
		if (!has(x - 1, z)) note(x, z + 1, 0, -1);
	}
	while (sides.size) {
		const ring = [];
		let [[x, z, right, down]] = sides.values();
		while (sides.delete(`${x},${z},${right},${down}`)) {
			ring.push([x * size, z * size]);
			x += right;
			z += down;
			[right, down] = [[-down, right], [right, down], [down, -right]].find(([a, b]) => sides.has(`${x},${z},${a},${b}`)) ?? [0, 0];
		}
		rings.push(ring);
	}
	return rings.sort((a, b) => Math.abs(areaOf(b)) - Math.abs(areaOf(a)));
}

test('land of squares with any gaps is covered once, and its gaps are not', () => {
	for (let round = 0; round < 60; round++) {
		const squares = new Set(['0,0']), size = round % 2 ? 16 : 10, count = 10 + random(120);
		while (squares.size < count) {
			const [x, z] = [...squares][Math.floor(random(squares.size))].split(',').map(Number), [right, down] = [[1, 0], [0, 1], [-1, 0], [0, -1]][Math.floor(random(4))];
			squares.add(`${x + right},${z + down}`);
		}
		const all = trianglesOf(cutForGround({ rings: ringsOf(squares, size), lines: [] }, RADIUS, [5, -11]));
		for (let i = 0; i < 300; i++) {
			const x = random(16) - 8, z = random(16) - 8, times = all.filter(triangle => isInside(triangle, x * size, z * size)).length;
			assert.equal(times, squares.has(`${Math.floor(x)},${Math.floor(z)}`) ? 1 : 0, `round ${round}: ${x}, ${z}`);
		}
	}
});

test('no triangle reaches over a middle of a spot, where the page knows another height', () => {
	for (const middle of [[0, 0], [5, -11]]) {
		for (const triangle of trianglesOf(cutForGround({ rings: SHAPES['with holes'], lines: [] }, RADIUS, middle))) {
			for (const k of [0, 1]) {
				const places = triangle.map(place => (place[k] + middle[k] - SPOT / 2) / SPOT);
				assert.ok(Math.max(...places) - Math.floor(Math.min(...places) + 1e-6) < 1 + 1e-6, triangle.join(' '));
			}
		}
	}
});

test('what lies side by side shares its corners, so that no gap opens on a slope', () => {
	const { corners, order } = cutForGround({ rings: [ragged(200, 300)], lines: [] }, RADIUS, [0, 0]);
	const sides = new Map(), at = i => corners[i];
	for (let i = 0; i < order.length; i += 3) {
		for (const [a, b] of [[0, 1], [1, 2], [2, 0]].map(ends => ends.map(end => order[i + end]))) {
			const key = [Math.min(a, b), Math.max(a, b)].join();
			sides.set(key, (sides.get(key) ?? 0) + 1);
		}
	}
	// A line of the grid inside the area has land on both sides
	for (const [key, times] of sides) {
		const [a, b] = key.split(',').map(i => at(+i)), isOnGrid = [0, 2].some(k => a[k] === b[k] && (a[k] - SPOT / 2) % SPOT === 0);
		if (isOnGrid && Math.hypot(a[0] - b[0], a[2] - b[2]) > 1e-6) assert.equal(times, 2, `${a} to ${b}`);
	}
});

test('an endless area does not take endless work', () => {
	const far = 29_000_000, { corners, order } = cutForGround({ rings: [[[-far, -far], [far, -far], [far, far], [-far, far]]], lines: [] }, 100, [0, 0]);
	assert.ok(order.length / 3 < 3000);
	assert.ok(corners.some(([x]) => x === far), 'it still reaches as far');
});

test('there are no more triangles than the land needs', () => {
	const square = [[-1000, -1000], [1000, -1000], [1000, 1000], [-1000, 1000]], count = ring => cutForGround({ rings: [ring], lines: [] }, RADIUS, [0, 0]).order.length / 3;
	const spots = (2000 / SPOT) ** 2;
	assert.ok(count(square) < spots * 2 * 1.05);
	// 5000 corners along the same sides cost a few triangles each, and nothing in the middle
	const many = square.flatMap(([x, z], i) => Array.from({ length: 1250 }, (_, k) => {
		const [toX, toZ] = square[(i + 1) % 4], share = k / 1250, off = k % 2;
		return [x + (toX - x) * share + off * Math.sign(z - toZ), z + (toZ - z) * share + off * Math.sign(toX - x)];
	}));
	assert.ok(count(many) < spots * 2 * 1.05 + 5000 * 4, String(count(many)));
});
