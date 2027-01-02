// How pieces of the map are found by their place.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { BLOCKS, ByPlace, COARSEST } from '../../main/resources/web/levels.js';

test('places on all sides of the middle of the world keep their own, on each level', () => {
	const places = new ByPlace(), all = [];
	for (const level of [BLOCKS, 0, COARSEST]) for (const x of [-9000, -2, -1, 0, 1, 2, 9000]) for (const z of [-9000, -1, 0, 1, 9000]) all.push([level, x, z]);
	for (const place of all) places.set(...place, place.join());
	assert.equal(places.size, all.length);
	for (const place of all) assert.equal(places.get(...place), place.join());
	places.delete(0, -1, 1);
	assert.equal(places.get(0, -1, 1), undefined);
	assert.equal(places.get(0, 1, 1), '0,1,1');
	assert.equal(places.all.length, all.length - 1);
});
