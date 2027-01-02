// The open sea around the map has to look like the sea on the map, or one sees where the map ends.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { mostOf } from '../../main/resources/web/sea.js';

test('the open sea has the colour that the pictures of the map can have', () => {
	// The ground has 6 bits of green, and pictures have 5 of each colour
	for (let part = 0; part < 32; part++) {
		const colour = part * 255 / 31, packed = part << 11 | Math.round(colour * 63 / 255) << 5 | part;
		assert.deepEqual(mostOf([new Map([[packed, 1]])]), [part / 31, part / 31, part / 31]);
	}
});

test('the colour that counts most wins, over all pieces', () => {
	assert.deepEqual(mostOf([new Map([[31, 2], [31 << 11, 3]]), new Map([[31, 2]])]), [0, 0, 1]);
	assert.equal(mostOf([new Map()]), undefined);
});
