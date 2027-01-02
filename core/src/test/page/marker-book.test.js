// That the page asks again for a script that did not come, as browsers never do that themselves.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { bringScript } from '../../main/resources/web/marker-book.js';

const settle = () => new Promise(resolve => setImmediate(resolve));

test('a script is asked for until it comes', async t => {
	t.mock.timers.enable({ apis: ['setTimeout'] });
	const answers = [async () => new Response('', { status: 503 }), async () => { throw new TypeError('no line'); }, async () => new Response('let a;')];
	const asked = [];
	t.mock.method(globalThis, 'fetch', url => {
		asked.push(String(url).split('/').at(-1));
		return answers.shift()();
	});
	let isHere = false;
	bringScript('marker-paint').then(() => isHere = true);
	for (const times of [1, 2]) {
		await settle();
		assert.equal(asked.length, times);
		assert.equal(isHere, false);
		t.mock.timers.tick(5000);
	}
	await settle();
	assert.deepEqual(asked, Array(3).fill('marker-paint.js'));
	assert.equal(isHere, true);
});
