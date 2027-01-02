// What the ruler tells about lines and areas. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { areaOf, blocksOf, cornersOf, isCrossed, isTooLong, lengthOf, placesOn, steepestOf } from '../../main/resources/web/measure-line.js';

const SQUARE = [[0, 0], [30, 0], [30, 40], [0, 40]];

test('length and area', () => {
	assert.equal(lengthOf(cornersOf(SQUARE, false)), 100);
	assert.equal(lengthOf(cornersOf(SQUARE, true)), 140);
	assert.equal(areaOf(SQUARE), 1200);
	assert.equal(areaOf([...SQUARE].reverse()), 1200, 'whichever way around');
	assert.equal(areaOf(SQUARE.map(([x, z]) => [x - 9000, z - 9000])), 1200, 'wherever it lies');
	assert.equal(lengthOf([[5, 5]]), 0);
});

test('an area whose sides cross is noticed', () => {
	assert.equal(isCrossed(SQUARE), false);
	assert.equal(isCrossed([[0, 0], [30, 40], [30, 0], [0, 40]]), true, 'like an hourglass');
	assert.equal(isCrossed([[0, 0], [30, 0], [30, 0], [30, 40], [0, 40]]), false, 'the same corner twice in a row');
	assert.equal(isCrossed([[0, 0], [30, 0], [30, 40], [15, 0]]), true, 'a corner on another side');
	assert.equal(isCrossed([[0, 0], [30, 0], [10, 5], [0, 40]]), false, 'with a dent');
});

test('places along a line are close together, and end where it ends', () => {
	const places = placesOn([[0, 0], [100, 0], [100, 50]]);
	assert.deepEqual(places[0], [0, 0, 0]);
	assert.deepEqual(places.at(-1), [100, 50, 150]);
	assert.ok(places.some(([x, z, along]) => x === 100 && z === 0 && along === 100), 'the corner is one of them');
	for (let i = 1; i < places.length; i++) {
		const step = places[i][2] - places[i - 1][2];
		assert.ok(step > 0 && step <= 8, `a step of ${step}`);
	}
	assert.ok(placesOn([[0, 0], [15_000, 0]]).length <= 602, 'long lines ask for no more');
	assert.equal(blocksOf(places).length, 4 * places.length);
});

test('the steepest slope, up or down', () => {
	const places = placesOn([[0, 0], [80, 0]]), slope = heights => steepestOf(places, heights);
	assert.equal(slope(places.map(() => 64)), 0);
	assert.equal(slope(places.map(([x]) => 64 + x / 2)), .5);
	assert.equal(slope(places.map(([x]) => 64 - x / 2)), .5);
	assert.equal(slope(places.map(([x]) => x < 40 ? 64 : 80)), 1, 'a cliff counts over 16 blocks');
	const short = placesOn([[0, 0], [4, 0]]);
	assert.equal(steepestOf(short, [10, 12]), .5, 'a line shorter than that counts as a whole');
	assert.equal(steepestOf(placesOn([[1, 1]]), [10]), 0);
});

test('lines too long for heights', () => {
	assert.equal(isTooLong([[0, 0], [16_000, 0]]), false);
	assert.equal(isTooLong([[0, 0], [16_001, 0]]), true);
});
