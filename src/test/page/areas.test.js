// How areas are cut into parts without bays, and what the chip gets of them. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { convexParts, inSquares } from '../../main/resources/web/convex.js';
import { BOTTOM } from '../../main/resources/web/heights.js';
import { AREA, EDGE, makeShape, standOn } from '../../main/resources/web/marker-shapes.js';
import { areaOf } from '../../main/resources/web/triangles.js';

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

const size = ring => Math.abs(areaOf(ring)), isConvex = ring => {
	const turns = ring.map(([x, z], i) => {
		const [nextX, nextZ] = ring[(i + 1) % 4], [lastX, lastZ] = ring[(i + 2) % 4];
		return (nextX - x) * (lastZ - nextZ) - (nextZ - z) * (lastX - nextX);
	});
	return turns.every(turn => turn >= -1e-6) || turns.every(turn => turn <= 1e-6);
};

/** The parts of an area as the page cuts it on a flat world, and on one that becomes a ball. */
const WAYS = {
	'in one go': ([outline, ...holes]) => convexParts(outline, holes),
	'in squares': ([outline, ...holes]) => inSquares(convexParts(outline, holes), 50, 3000),
};

for (const [name, rings] of Object.entries(SHAPES)) {
	for (const [way, cut] of Object.entries(WAYS)) {
		test(`${name}, ${way}: all of it is covered once`, () => {
			const all = cut(rings), [outline, ...holes] = rings;
			const wanted = size(outline) - holes.reduce((sum, hole) => sum + size(hole), 0), got = all.reduce((sum, part) => sum + size(part), 0);
			assert.ok(Math.abs(got - wanted) < wanted * 1e-6 + 1e-3, `${got} instead of ${wanted}`);
			for (const part of all) assert.ok(part.length === 4 && isConvex(part), part.join(' '));
			for (let i = 0; i < 400; i++) {
				const x = random(800) - 400, z = random(800) - 400, times = all.filter(part => isInside(part, x, z)).length;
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
		const [outline, ...holes] = ringsOf(squares, size), all = convexParts(outline, holes);
		for (let i = 0; i < 300; i++) {
			const x = random(16) - 8, z = random(16) - 8, times = all.filter(part => isInside(part, x * size, z * size)).length;
			assert.equal(times, squares.has(`${Math.floor(x)},${Math.floor(z)}`) ? 1 : 0, `round ${round}: ${x}, ${z}`);
		}
	}
});

const LAND = { middle: [1000, -500], radius: 3000, sea: 63, longest: Infinity, rangeIn: () => [100, 180] };
const pairs = rings => rings.map(ring => ring.flatMap(([x, z]) => [x + 1000, z - 500]));
const claim = (rings, more) => ({ area: pairs(rings), fill: 0xF08C00, opacity: .25, colour: 0xF08C00, width: 2, ...more });

test('a claim is a single part and four pieces of outline, however large it is', () => {
	const { areas, edges, reach } = makeShape(claim([[[-400, -300], [400, -300], [400, 300], [-400, 300]]]), LAND);
	assert.equal(areas.length, AREA);
	assert.equal(edges.length, EDGE * 4);
	assert.deepEqual([...areas.slice(0, 8)], [-400, -300, 400, -300, 400, 300, -400, 300]);
	assert.ok(reach[3] >= 500, 'it reaches to its corners');
});

test('chunks side by side need few parts', () => {
	const squares = new Set(Array.from({ length: 400 }, (_, i) => `${i % 20},${i / 20 | 0}`).filter((_, i) => i !== 210)), [outline, ...holes] = ringsOf(squares, 16);
	assert.equal(convexParts(outline, holes).length, 4);
});

test('the boxes hold all that stands there, and follow what is built', () => {
	let ranges = () => [100, 180];
	const land = { ...LAND, rangeIn: (...where) => ranges(...where) }, shape = makeShape(claim(SHAPES.stairs), land);
	const heights = () => [[shape.areas, AREA, 8], [shape.edges, EDGE, 4]].flatMap(([list, size, at]) => Array.from({ length: list.length / size }, (_, i) => [list[i * size + at], list[i * size + at + 1]]));
	assert.ok(heights().every(([low, high]) => low < 100 + BOTTOM && high > 180 + BOTTOM));
	assert.equal(standOn(shape, land), false);
	ranges = (west, north, east) => [100, east > 1100 ? 300 : 180];
	assert.equal(standOn(shape, land), true);
	assert.ok(heights().some(([, high]) => high > 300 + BOTTOM) && heights().some(([, high]) => high < 300 + BOTTOM));
	ranges = () => [0, 0];
	standOn(shape, land);
	assert.ok(heights().every(([low, high]) => low < BOTTOM && high > 63), 'where nothing is drawn there is the sea');
});

test('it asks for heights only where there is a map', () => {
	const asked = [], far = 29_000_000, square = [[-far, -far], [far, -far], [far, far], [-far, far]];
	makeShape(claim([square]), { ...LAND, rangeIn: (...where) => asked.push(where) && [0, 0] });
	assert.ok(asked.length && asked.every(([west, north, east, south]) => west >= -2000 && east <= 4000 && north >= -3500 && south <= 2500), asked.join(' '));
});

test('an endless area does not take endless work on a ball either', () => {
	const far = 29_000_000, square = [[-far, -far], [far, -far], [far, far], [-far, far]], { areas, edges } = makeShape(claim([square]), { ...LAND, longest: 100 });
	assert.ok(areas.length / AREA < 4500 && edges.length / EDGE < 300, `${areas.length / AREA} parts, ${edges.length / EDGE} pieces`);
	assert.ok(areas.includes(far), 'it still reaches as far');
});

test('on a ball no part is long, as it is flat', () => {
	const { areas, edges } = makeShape(claim([ragged(40, 900)]), { ...LAND, longest: 100 });
	for (const [list, step, places] of [[areas, AREA, 8], [edges, EDGE, 4]]) {
		for (let i = 0; i < list.length; i += step) {
			for (const k of [0, 1]) {
				const all = [...list.slice(i, i + places)].filter((_, at) => at % 2 === k);
				assert.ok(Math.max(...all) - Math.min(...all) <= 100.01);
			}
		}
	}
});

test('nothing is filled where nobody could see it', () => assert.equal(makeShape(claim(SHAPES.square, { opacity: 0 }), LAND).areas.length, 0));

test('an outline is high enough for what stands on both sides of it', () => {
	const asked = [];
	makeShape(claim([[[-64, -64], [0, -64], [0, 0], [-64, 0]]]), { ...LAND, rangeIn: (...where) => asked.push(where) && [0, 0] });
	for (const [west, north, east, south] of asked) assert.ok(east - west >= 2 && south - north >= 2, 'a block on each side');
	assert.ok(asked.some(([west, , east]) => west < 936 && east > 936 && east < 1000), 'the one on the left');
});
