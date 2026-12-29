// Where the lines of the grids lie. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { CHUNK, firstLine, MAP, SCALES } from '../../main/resources/web/grids.js';

/** Where a map begins that somebody opens at a place, worked out as MapItemSavedData.createFresh in the game does. */
function beginOf(place, scale) {
	const wide = 128 * 2 ** scale, middle = Math.floor((place + 64) / wide) * wide + wide / 2 - 64;
	return middle - wide / 2;
}

const isLine = (place, middle, steps) => (place - middle - firstLine(middle)) % steps === 0;

for (const middle of [0, 3000, -2997, 64, -64]) {
	test(`maps of every size begin and end on a line, counted from ${middle}`, () => {
		for (let place = -9000; place < 9000; place += 37) {
			for (let scale = 0; scale <= SCALES; scale++) {
				const begin = beginOf(place, scale), wide = MAP * 2 ** scale;
				assert.ok(isLine(begin, middle, wide), `${begin}, scale ${scale}`);
				assert.ok(isLine(begin + wide, middle, wide), `${begin + wide}, scale ${scale}`);
				assert.ok(!isLine(begin + wide / 2, middle, wide), `no line through the middle of a map of scale ${scale}`);
			}
		}
	});

	test(`chunks begin on a line, counted from ${middle}`, () => {
		for (let chunk = -300; chunk < 300; chunk++) assert.ok(isLine(chunk * 16, middle, CHUNK), `chunk ${chunk}`);
		assert.ok(!isLine(8, middle, CHUNK));
	});
}
