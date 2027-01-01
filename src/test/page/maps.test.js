// What maps in item frames show, and the room for it. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { nameOfMap } from '../../main/resources/web/map-names.js';
import { lookOf, readMaps } from '../../main/resources/web/maps.js';
import { Slots } from '../../main/resources/web/slots.js';

globalThis.requestAnimationFrame ??= () => 0;

test('the name of a picture comes together again out of three numbers', () => {
	// As PropTest.java has it
	const numbers = new Float32Array(14);
	numbers.set([3, 0, 1, 0x2cdef, 0x10001], 3);
	assert.equal(nameOfMap(0x1fffffff, numbers, 0), ((0x1fffffffn << 35n) | (0x2cdefn << 17n) | 0x10001n).toString(16));
	assert.equal(nameOfMap(0, new Float32Array(14), 0), '0'.repeat(16));
	assert.deepEqual(lookOf(numbers, 0), [3, 1]);
	assert.deepEqual(lookOf([0, 0, 0, 5, 2, 0], 0), [17, 0], 'the shader takes both ways apart with 6');
});

test('each dot has the colour that the file says', () => {
	const file = new Uint8Array(1024 + 2 * 16384);
	file.set([1, 2, 3, 255], 7 * 4);
	file[1024 + 130] = 7;
	file[1024 + 16384] = 7;
	const maps = readMaps(file.subarray(0));
	assert.equal(maps.length, 2);
	assert.deepEqual([...maps[0].subarray(130 * 4, 131 * 4 + 4)], [1, 2, 3, 255, 0, 0, 0, 0]);
	assert.deepEqual([...maps[1].subarray(0, 8)], [1, 2, 3, 255, 0, 0, 0, 0]);
	assert.equal(maps[1].length, 65536);
});

test('there is more room once something in the picture has none', async () => {
	const slots = new Slots(2, async () => ({ show: () => 0 })), want = names => {
		names.forEach(name => slots.want(name, frame));
		slots.send(frame++);
		return new Promise(done => setTimeout(done));
	};
	let frame = 1;
	await want(['a', 'b']);
	assert.equal(slots.isShort, false);
	await want(['c', 'b']);
	assert.equal(slots.isShort, false, 'nobody sees a any more');
	assert.deepEqual([slots.at('a'), slots.at('b'), slots.at('c')], [undefined, 1, 0]);
	await want(['a', 'b', 'c']);
	assert.equal(slots.isShort, true);
	slots.grow(4);
	assert.equal(slots.isShort, false);
	await want(['a', 'b', 'c']);
	assert.deepEqual([slots.at('a'), slots.at('b'), slots.at('c')], [2, 1, 0], 'those that were there stay where they are');
});
