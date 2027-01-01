// How the page gets the list of files of a large world, which comes in parts. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { gzipSync } from 'node:zlib';

const WORLD = { id: 'world', folder: '', size: 1024, west: -4096, north: -4096, middle: [0, 0], start: [0, 0, 100, 0, 0] };
const files = {
	'list.gz': { version: 20, parts: 8192, files: { 3: [[0], [0], [15], [5]] } },
	'list/0_0.gz': { version: 20, files: { 0: [[3], [4], [1], [7]], 2: [[0], [0], [15], [8]] } },
	'list/-1_0.gz': { version: 20, files: {} },
};
const asked = [], nothing = { querySelectorAll: () => [], querySelector: () => null, addEventListener() { }, hidden: false };
Object.assign(globalThis, { known: { about: { worlds: [WORLD] }, rough: { '': [] }, brought: [] }, early: {}, location: { search: '', hash: '', toString: () => 'http://map/' }, document: nothing,
	requestAnimationFrame: () => 0, addEventListener() { }, matchMedia: () => ({ matches: false }), homeOf: ({ start }) => start, wear() { }, say: (name, english) => english,
	fetch: async url => {
		const name = `${url}`.replace('data/', '');
		asked.push(name);
		return files[name] ? new Response(gzipSync(JSON.stringify(files[name]))) : new Response(null, { status: 404 });
	} });
const { City } = await import('../../main/resources/web/city.js');
const ROUGH = 3, until = () => new Promise(done => setTimeout(done, 20));

test('files that only matter near by come with their part of the list, once', async () => {
	const city = await City.load();
	assert.ok(city.hasFile(ROUGH, 0, 0));
	assert.equal(city.hasFile(0, 3, 4), false);
	assert.equal(city.knows(ROUGH, 0, 0), false);
	assert.equal(city.knows(ROUGH, 15, 15), false, 'the same part');
	// Somebody builds there meanwhile, and the part that is on its way is older than that
	city.note([0, 3, 4, 3, 21]);
	await city.know(ROUGH, 0, 0);
	assert.ok(city.knows(ROUGH, 0, 0));
	assert.ok(city.hasFile(2, 0, 0));
	assert.match(city.address(0, 3, 4), /v=21$/);
	assert.equal(city.knows(ROUGH, -1, 0), false, 'beside it lies another');
	assert.equal(asked.filter(name => name === 'list/0_0.gz').length, 1);
	await until();
	assert.ok(city.knows(ROUGH, -1, 0), 'also where there is nothing');
});

test('after a while away the page hears of all that is new, in the parts that it has', async () => {
	const city = await City.load();
	await city.know(ROUGH, 0, 0);
	files['list/0_0.gz'] = { version: 30, files: { 0: [[3], [4], [1], [30]], 2: [[0], [0], [15], [8]] } };
	files['map.json'] = {};
	globalThis.fetch = (before => async url => `${url}` === 'map.json' ? new Response('{}') : before(url))(globalThis.fetch);
	assert.deepEqual((await city.missed()).files, [[0, 3, 4, 1, 30]]);
});
