// Long work in short pieces. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { inTurns } from '../../main/resources/web/turns.js';

const work = milliseconds => {
	const start = performance.now();
	while (performance.now() - start < milliseconds);
};

test('what is short is done at once', () => {
	const done = [];
	inTurns([1, 2, 3], one => done.push(one));
	assert.deepEqual(done, [1, 2, 3]);
});

test('long work leaves room for other things, and all of it is done in order', async () => {
	const done = [], list = Array.from({ length: 30 }, (_, i) => i);
	let between = 0;
	const other = setInterval(() => done.length < list.length && between++, 0);
	await inTurns(list, one => {
		work(3);
		done.push(one);
	});
	clearInterval(other);
	assert.deepEqual(done, list);
	assert.ok(between >= 3, `${between} times`);
});

test('it ends when nobody needs it any more', async () => {
	let count = 0;
	await inTurns(Array.from({ length: 1000 }), () => {
		work(3);
		count++;
	}, () => true);
	assert.ok(count < 20, `${count} times`);
});
