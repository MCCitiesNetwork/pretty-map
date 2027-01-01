// Files that the workers fetch for the page: each answer goes to whoever asked for it.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { load, take } from '../../main/resources/web/aside.js';

test('everybody gets the file they asked for, in whatever order the files come, and hears when one does not', async () => {
	const sent = [];
	globalThis.workers = [0, 1].map(() => ({ files: 0, postMessage: message => sent.push(message) }));
	const heard = {}, numberOf = url => sent.find(message => message.url === url).file;
	for (const url of ['a', 'b', 'c']) load(url).then(({ bytes }) => { heard[url] = bytes; }, () => { heard[url] = 'nothing'; });
	take({ file: numberOf('c'), bytes: 'of c' });
	take({ file: numberOf('a'), bytes: 'of a' });
	take({ file: numberOf('b') });
	// Nobody here waits for an answer that may never come
	await new Promise(done => setTimeout(done));
	assert.deepEqual(heard, { a: 'of a', b: 'nothing', c: 'of c' });
	assert.deepEqual(workers.map(({ files }) => files), [2, 1], 'whoever has the least to do gets the next one');
});
