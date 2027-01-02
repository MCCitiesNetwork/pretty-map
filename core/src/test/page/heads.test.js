// Which skins of heads the page has, and the shape of a head. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { Slots } from '../../main/resources/web/slots.js';
import { cornersOfHead } from '../../main/resources/web/heads.js';

const until = () => new Promise(resolve => setTimeout(resolve, 5));

/** A sheet with `most` places, and a server that fails for the skins in `missing` and has not got those in `absent`. */
function sheet(most, missing = new Set(), absent = new Set()) {
	const asked = [], drawn = new Map();
	const slots = new Slots(most, async names => {
		asked.push(names);
		if (names.some(name => missing.has(name))) throw new Error('made up by a test');
		const here = names.filter(name => !absent.has(name));
		return { absent: names.filter(name => absent.has(name)), show: () => here.forEach(name => drawn.set(slots.at(name), name)) };
	});
	return { slots, asked, drawn, missing, async show(frame, names, now) {
		for (const name of names) slots.want(name, frame);
		slots.send(frame, now);
		await until();
	} };
}

test('each skin is fetched once and has a place of its own', async () => {
	const { slots, asked, drawn, show } = sheet(10);
	await show(1, [7, 8, 7]);
	await show(2, [8, 7, 9]);
	assert.deepEqual(asked, [[7, 8], [9]]);
	assert.equal(new Set([7, 8, 9].map(name => slots.at(name))).size, 3);
	for (const name of [7, 8, 9]) assert.equal(drawn.get(slots.at(name)), name);
	assert.equal(slots.coming, 0);
});

test('many come in several files', async () => {
	const { asked, show } = sheet(100);
	await show(1, Array.from({ length: 70 }, (_, i) => i));
	assert.deepEqual(asked.map(names => names.length), [32, 32, 6]);
});

test('what no picture needs makes room, and the nearest come first', async () => {
	const { slots, drawn, show } = sheet(3);
	await show(1, [1, 2, 3, 4]);
	assert.equal(slots.at(4), undefined, 'there is no room');
	await show(2, [2, 3, 4]);
	assert.equal(slots.at(1), undefined);
	for (const name of [2, 3, 4]) assert.equal(drawn.get(slots.at(name)), name);
	const { version } = slots;
	await show(3, [2, 3, 4, 5, 6]);
	assert.equal(slots.version, version, 'nothing goes that the picture needs');
});

test('the one that no picture needed for the longest time goes first', async () => {
	const { slots, show } = sheet(3);
	await show(1, [1, 2, 3]);
	await show(2, [1, 3]);
	await show(3, [3]);
	await show(4, [3, 4]);
	assert.deepEqual([1, 2, 3, 4].map(name => slots.at(name) !== undefined), [true, false, true, true]);
	await show(5, [3, 5]);
	assert.deepEqual([1, 3, 4, 5].map(name => slots.at(name) !== undefined), [false, true, true, true]);
});

test('a skin that does not come holds up no other', async () => {
	const { slots, asked, missing, show } = sheet(10, new Set([2])), now = Date.now(), later = now + 1e6;
	const { warn } = console;
	console.warn = () => {};
	await show(1, [1, 2, 3], now);
	await show(2, [1, 2, 3], now);
	assert.equal(asked.length, 1, 'not at once again');
	await show(3, [1, 2, 3], later);
	assert.deepEqual(asked.slice(1), [[1], [2], [3]]);
	assert.deepEqual([1, 2, 3].map(name => slots.at(name) !== undefined), [true, false, true]);
	missing.clear();
	await show(4, [2], later * 2);
	assert.notEqual(slots.at(2), undefined);
	assert.equal(new Set([1, 2, 3].map(name => slots.at(name))).size, 3);
	console.warn = warn;
});

test('a skin that the server has not got is asked for again only once it has come', async () => {
	const absent = new Set([2, 3]), { slots, asked, drawn, show } = sheet(3, new Set(), absent), now = Date.now();
	await show(1, [1, 2, 3], now);
	assert.deepEqual([1, 2, 3].map(name => slots.at(name) !== undefined), [true, false, false]);
	await show(2, [1, 2, 3], now + 1e9);
	assert.equal(asked.length, 1);
	assert.equal(slots.hear([7, 8]), false, 'nobody wants those');
	absent.delete(2);
	assert.equal(slots.hear([2]), true);
	await show(3, [1, 2, 3], now);
	assert.deepEqual(asked[1], [2]);
	assert.equal(drawn.get(slots.at(2)), 2);
	absent.clear();
	assert.equal(slots.hear(null), true, 'after a break any may have come');
	await show(4, [1, 2, 3], now);
	assert.deepEqual(asked[2], [3]);
	assert.equal(new Set([1, 2, 3].map(name => slots.at(name))).size, 3);
});

test('a skin that comes while the page is told that it is not there is asked for again', async () => {
	const absent = new Set([5]), { slots, asked, show } = sheet(3, new Set(), absent);
	slots.want(5, 1);
	slots.send(1);
	slots.hear([5]);
	await until();
	assert.equal(slots.at(5), undefined);
	absent.clear();
	await show(2, [5]);
	assert.equal(asked.length, 2);
	assert.notEqual(slots.at(5), undefined);
});

test('all sides of a head look outwards, and the hat lies around it', () => {
	const all = cornersOfHead();
	assert.equal(all.length, 2 * 6 * 6 * 8);
	for (let i = 0; i < all.length; i += 24) {
		const [a, b, c] = [0, 8, 16].map(at => [...all.subarray(i + at, i + at + 3)]), normal = all.subarray(i + 3, i + 6);
		const [u, v] = [b, c].map(corner => corner.map((part, k) => part - a[k]));
		const cross = [0, 1, 2].map(k => u[(k + 1) % 3] * v[(k + 2) % 3] - u[(k + 2) % 3] * v[(k + 1) % 3]);
		assert.ok(cross.reduce((sum, part, k) => sum + part * normal[k], 0) > 0);
		for (const corner of [a, b, c]) assert.ok(Math.abs(Math.max(...corner.map(Math.abs)) - (i < all.length / 2 ? .25 : .266)) < .001);
	}
});
