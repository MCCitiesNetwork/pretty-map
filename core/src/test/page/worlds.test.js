// What addresses say. LinkPreviewsTest reads the same list, as chats have to show the place that the page opens.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { addressOf, lookOf, LOOKS, readAddress, readShown } from '../../main/resources/web/worlds.js';

const ADDRESSES = JSON.parse(readFileSync(new URL('addresses.json', import.meta.url), 'utf8'));
const WORLDS = [{ id: 'overworld' }, { id: 'the_end' }];
const read = (search, hash = '') => {
	const { world, place } = readAddress(WORLDS, { hash, search });
	return [world.id, place?.slice(0, 3) ?? null];
};

test('addresses name a world and a place', () => {
	for (const { at, world, place } of ADDRESSES) {
		assert.deepEqual(read(`?at=${at}`), [world, place], at);
		assert.deepEqual(read('', `#${at}`), [world, place], `older links: ${at}`);
	}
});

test('what makes no sense opens the first world as usual', () => {
	for (const at of ['nowhere/1,2,300', 'the_en', '1,2', '1,x,300', '%F0%9F%8C%8D']) assert.deepEqual(read(`?at=${at}`), ['overworld', null], at);
});

test('the page reads what it writes, and keeps what others wrote', () => {
	globalThis.location = { search: '?ref=forum&at=1,2,3' };
	for (const { id } of WORLDS) {
		const address = addressOf(WORLDS, id, [12.4, -34.6, 500, 60, -20]);
		assert.ok(address.startsWith('?ref=forum&at='), address);
		assert.deepEqual(read(address), [id, [12, -35, 500]]);
	}
	// In free flight the camera has a height, and is somewhere in a room
	const address = addressOf(WORLDS, 'overworld', [12.44, -34.66, 9, 95.5, -20.04, 71.62]);
	assert.deepEqual(readAddress(WORLDS, { hash: '', search: address }).place, [12.4, -34.7, 9, 95.5, -20, 71.6]);
	delete globalThis.location;
});

test('a world looks as its kind does, but for what its owner has set', () => {
	assert.equal(lookOf({ kind: 'land' }), LOOKS.land);
	assert.deepEqual(lookOf({ kind: 'floating', sky: '#ff0033' }), { sky: [1, 0, .2], light: LOOKS.floating.light });
	assert.deepEqual(lookOf({ kind: 'land', brightness: 50 }), { sky: LOOKS.land.sky, light: [.5, .5, .5] });
});

test('a link names the place whose card it opens, and the address forgets that', () => {
	const shown = search => readShown({ search });
	assert.deepEqual(shown('?at=1,2,300&show=12,-30'), [12, -30]);
	for (const search of ['', '?at=1,2,300', '?show=', '?show=12', '?show=12,x', '?show=1,2,3']) assert.equal(shown(search), null, search);
	globalThis.location = { search: '?ref=forum&at=1,2,3&show=12,-30' };
	assert.equal(addressOf(WORLDS, 'overworld', [1, 2, 3]), '?ref=forum&at=1,2,3');
});
