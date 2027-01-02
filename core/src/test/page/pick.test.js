// What a click on lines finds. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { pick } from '../../main/resources/web/marker-pick.js';
import { makeShape } from '../../main/resources/web/marker-shapes.js';

const canvas = { clientWidth: 1000, clientHeight: 600 }, ZERO = 64;
let seed = 17;
const random = most => (seed = seed * 48_271 % 2_147_483_647) / 2_147_483_647 * most;

/** A camera above a place that looks down at a slant, without the page's own one, which needs a window. */
function cameraAt([x, y, z], pitch, turn) {
	const back = [Math.sin(pitch) * -Math.sin(turn), Math.cos(pitch), Math.sin(pitch) * Math.cos(turn)], right = [Math.cos(turn), 0, Math.sin(turn)];
	const up = [back[1] * right[2] - back[2] * right[1], back[2] * right[0] - back[0] * right[2], back[0] * right[1] - back[1] * right[0]];
	const zoom = 1.8, wide = zoom * canvas.clientHeight / canvas.clientWidth;
	const matrix = [0, 1, 2].flatMap(i => [right[i] * wide, up[i] * zoom, back[i] * -1, -back[i]]).concat([0, 0, -1, 0]);
	const westOf = at => at - x;
	return { matrix, right, up, back, zoom, d: 1, reach: 1, eye: [x, y, z], ball: null, westOf, nearest: a => a, blocksPerPixel: 1, from: (a, b, c) => [a - x, b - y, c - z] };
}

/** A marker of one or more lines that do not touch, as the outlines of an area with a hole. */
const markerOf = parts => {
	const pieces = parts.flatMap(points => points.slice(1).map((to, i) => [points[i], to])), points = parts.flat();
	const [least, most] = [Math.min, Math.max].map(best => [0, 1, 2].map(k => points.reduce((all, point) => best(all, point[k]), points[0][k])));
	const middle = least.map((v, k) => (v + most[k]) / 2), numbers = pieces.flatMap(([from, to]) => [...from, ...to, 0, 0, 0, 0, 0, 0, 0, 0]);
	return { line: true, width: 3, pieces, shape: { lines: Float32Array.from(numbers), reach: [...middle, Math.hypot(...middle.map((v, k) => v - least[k]))], corners: [], order: [] } };
};
const walk = (count, step) => {
	const at = [random(2000) - 1000, random(120), random(2000) - 1000];
	return Array.from({ length: count }, () => at.map((_, k) => at[k] = Math.round((at[k] + (random(step * 2) - step) * (k === 1 ? .1 : 1)) * 4) / 4));
};

/** Where a place is on the screen, or null behind the eye. */
function project([x, y, z], { matrix: m, eye }) {
	const at = [x - eye[0], y - eye[1] + ZERO, z - eye[2]], along = axis => m[axis] * at[0] + m[axis + 4] * at[1] + m[axis + 8] * at[2] + m[axis + 12];
	return along(3) < .3 ? null : [(along(0) / along(3) + 1) / 2 * 1000, (1 - along(1) / along(3)) / 2 * 600];
}

const between = ([from, to], share) => from.map((v, k) => v + (to[k] - v) * share);

/** The distance on the screen to the closest of many places along a line. */
function distanceTo({ pieces }, camera, x, y) {
	let least = Infinity;
	for (const piece of pieces) {
		for (let part = 0; part <= 100; part++) {
			const place = project(between(piece, part / 100), camera);
			if (place) least = Math.min(least, Math.hypot(place[0] - x, place[1] - y));
		}
	}
	return least;
}

test('a click finds the lines that are close to it and no others', () => {
	let hits = 0, passing = 0;
	for (let round = 0; round < 700; round++) {
		const isLow = round % 2, camera = cameraAt([random(400) - 200, isLow ? 130 + random(60) : 300 + random(900), random(400) - 200], isLow ? 1.2 + random(.3) : random(1.2), random(6));
		const shapes = Array.from({ length: 8 }, (_, i) => markerOf([walk(2 + i, 20 + random(900)), walk(3, 20 + random(400))]));
		for (const aim of shapes) {
			const goal = project(between(aim.pieces[Math.floor(random(aim.pieces.length))], random(1)), camera);
			if (!goal || goal[0] < 0 || goal[1] < 0 || goal[0] > 1000 || goal[1] > 600) continue;
			const found = new Set(pick(...goal, 6, { signs: [], shapes, camera, middle: [0, 0], canvas }));
			assert.ok(found.has(aim), `${goal} lies on a line`);
			hits++;
			for (const shape of shapes) {
				// Close to the eye the places along a line are too far apart to tell
				if (shape.pieces.some(piece => piece.some(end => !project(end, camera)))) passing += shape === aim;
				else if (distanceTo(shape, camera, ...goal) > 40) assert.ok(!found.has(shape), 'nothing is close');
			}
		}
	}
	assert.ok(hits > 1000 && passing > 100, `${hits} clicks, ${passing} on lines that go past the eye`);
});

const LAND = { middle: [0, 0], radius: 3000, sea: 63, longest: Infinity, rangeIn: () => [120, 140] };

test('a click into the gap of an area on the ground goes to what lies there, not to the area', () => {
	const square = (from, to) => [from, from, to, from, to, to, from, to], colours = { fill: 1, opacity: .25, colour: 1, width: 2 };
	const town = { area: [square(-100, 100), square(-20, 20)], ...colours }, shop = { area: [square(-5, 5)], ...colours };
	for (const marker of [town, shop]) marker.shape = makeShape(marker, LAND);
	const camera = cameraAt([0, 400, 0], .3, 1), at = (x, z) => pick(500, 300, 2, { signs: [], shapes: [town, shop], camera, middle: [0, 0], canvas, ground: [x, 70, z] });
	assert.deepEqual(at(50, 10), [town]);
	assert.deepEqual(at(12, 12), []);
	assert.deepEqual(at(0, 0), [shop]);
});

test('an area without a fill is found at its outline only, at the height of the land there', () => {
	const border = { area: [[-100, -100, 100, -100, 100, 100, -100, 100]], fill: 1, opacity: 0, colour: 1, width: 2 };
	border.shape = makeShape(border, LAND);
	const camera = cameraAt([0, 600, 0], .4, 1), at = (x, z, y = 170) => pick(...project([x, y, z], camera), 4, { signs: [], shapes: [border], camera, middle: [0, 0], canvas, ground: [x, y, z] });
	assert.deepEqual(at(0, 0), []);
	assert.deepEqual(at(101, 20), [border]);
	assert.deepEqual(at(101, 20, 90), [border]);
	assert.deepEqual(at(140, 20), []);
	assert.deepEqual(pick(1, 1, 4, { signs: [], shapes: [border], camera, middle: [0, 0], canvas, ground: null }), [], 'nothing is in the sky');
});
