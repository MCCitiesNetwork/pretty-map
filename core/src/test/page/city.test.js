// How the page gets the list of files of a large world, which comes in parts. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { afterEach, test } from 'node:test';
import { gzipSync } from 'node:zlib';

const WORLD = { id: 'world', folder: '', size: 1024, west: -4096, north: -4096, middle: [0, 0], start: [0, 0, 100, 0, 0] };
const files = {
	'list.gz': { version: 20, parts: 8192, files: { 3: [[0], [0], [15], [5]] } },
	'list/0_0.gz': { version: 20, files: { 0: [[3], [4], [1], [7]], 2: [[0], [0], [15], [8]] } },
	'list/-1_0.gz': { version: 20, files: {} },
};
/** These break off in the middle, and these the server does not know. */
const broken = new Set(), unknown = new Set();
const asked = [], nothing = { querySelectorAll: () => [], querySelector: () => null, addEventListener() { }, hidden: false };
Object.assign(globalThis, { known: { about: { worlds: [WORLD] }, rough: { '': [] }, brought: [] }, early: {}, location: { search: '', hash: '', toString: () => 'http://map/' }, document: nothing,
	requestAnimationFrame: () => 0, addEventListener() { }, matchMedia: () => ({ matches: false }), homeOf: ({ start }) => start, wear() { }, say: (name, english) => english,
	fetch: async url => {
		const name = `${url}`.replace('data/', '');
		asked.push(name);
		if (name === 'map.json') return new Response('{}');
		if (!files[name] || unknown.has(name)) return new Response(null, { status: 404 });
		const packed = gzipSync(JSON.stringify(files[name]));
		return new Response(broken.has(name) ? packed.subarray(0, 25) : packed);
	} });
/** Whoever waits two seconds before asking again. The tests say when those are over, and never wait for a clock. */
const waiting = [];
globalThis.setTimeout = run => waiting.push(run);
const { City } = await import('../../main/resources/web/city.js');
const ROUGH = 3;
/** Lets all answers that are on their way arrive, until somebody waits to ask again. */
async function untilSomebodyWaits() {
	for (const from = performance.now(); !waiting.length;) {
		assert.ok(performance.now() - from < 20_000, 'nobody waits to ask again');
		await new Promise(setImmediate);
	}
}
const twoSecondsLater = () => waiting.splice(0).forEach(run => run());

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
	await city.know(ROUGH, -1, 0);
	assert.ok(city.knows(ROUGH, -1, 0), 'also where there is nothing');
});

test('after a while away the page hears of all that is new, in the parts that it has', async () => {
	const city = await City.load();
	await city.know(ROUGH, 0, 0);
	files['list/0_0.gz'] = { version: 30, files: { 0: [[3], [4], [1], [30]], 2: [[0], [0], [15], [8]] } };
	assert.deepEqual((await city.missed()).files, [[0, 3, 4, 1, 30]]);
});

afterEach(() => {
	broken.clear();
	unknown.clear();
	waiting.length = 0;
});

/** All files that a city would ask for, with their versions. */
const addresses = city => [0, 1, 2, 3, 7].flatMap(level => city.places(level).map(([x, z]) => city.address(level, x >> 1, z >> 1))).sort();

/** The same land in both ways: some files of each level on all sides of the middle. */
const LAND = { 0: [[-60, 60, 3], [5, -2, 4], [15, 1, 3], [7, 2, 1]], 1: [[-30, 31], [2, 0], [15, 15], [6, 1]], 2: [[0], [0], [15], [8]], 7: [[-60, 63], [5, -1], [1, 2], [9, 1]] };
const FAR = { 3: [[-8, 15], [0, 0], [15, 15], [5, 1]] };
/** What lies in one of the parts, each 8,192 blocks wide: the files before the first one east of the middle, or the others. */
const half = isEast => Object.fromEntries(Object.entries(LAND).map(([level, [xs, zs, pieces, versions]]) => {
	const all = [];
	let x = 0, z = 0, version = 0;
	for (let i = 0; i < xs.length; i++) all.push([x += xs[i], z += zs[i], pieces[i], version += versions[i]]);
	const some = all.filter(([x]) => x >= 0 === isEast);
	return [level, [0, 1, 2, 3].map(k => some.map((file, i) => k === 2 ? file[k] : file[k] - (some[i - 1]?.[k] ?? 0)))];
}));

const giveWhole = version => Object.assign(files, { 'list.gz': { version, files: { ...LAND, ...FAR } } });
const giveParts = version => Object.assign(files, { 'list.gz': { version, parts: 8192, files: FAR }, 'list/0_0.gz': { version, files: half(true) }, 'list/-1_0.gz': { version, files: half(false) }, 'list/2_0.gz': { version, files: {} } });

/** A new page, as `City.load` is only for the first one. */
async function open() {
	const city = await City.load();
	city.show(await city.fetch(WORLD));
	return city;
}

test('a list in parts leads to the same files as the whole one', async () => {
	giveWhole(20);
	const whole = await open();
	assert.equal(whole.knows(ROUGH, 0, 0), true);
	giveParts(20);
	const parts = await open();
	assert.notDeepEqual(addresses(parts), addresses(whole), 'near files are not here yet');
	await Promise.all([[0, 0], [-1, 0]].map(([x, z]) => parts.know(ROUGH, x, z)));
	assert.ok(addresses(whole).length > 10);
	assert.deepEqual(addresses(parts), addresses(whole));
});

for (const [what, why] of [['breaks off', broken], ['the server does not know', unknown]]) {
	test(`a part that ${what} is no open sea, and is asked for until it comes`, async () => {
		giveParts(20);
		const city = await open(), name = 'list/0_0.gz', count = () => asked.filter(one => one === name).length, before = count();
		why.add(name);
		assert.equal(city.knows(ROUGH, 0, 0), false);
		for (let times = 1; times <= 3; times++) {
			await untilSomebodyWaits();
			assert.equal(count(), before + times);
			assert.equal(city.knows(ROUGH, 0, 0), false);
			if (times === 3) why.delete(name);
			twoSecondsLater();
		}
		await city.know(ROUGH, 0, 0);
		assert.ok(city.hasFile(2, 0, 0));
		assert.equal(waiting.length, 0, 'once it is here nobody asks again');
	});
}

test('nobody goes on asking for a part of a world that is no longer open', async () => {
	giveParts(20);
	const city = await open(), name = 'list/0_0.gz', count = () => asked.filter(one => one === name).length;
	unknown.add(name);
	city.knows(ROUGH, 0, 0);
	const before = count();
	await untilSomebodyWaits();
	city.show(await city.fetch(WORLD));
	twoSecondsLater();
	// Whoever goes on asks at once
	await new Promise(setImmediate);
	assert.equal(count(), before);
});

test('a world that grows so large that its list comes in parts has no old files', async () => {
	giveWhole(20);
	const city = await open();
	giveParts(40);
	files['list/0_0.gz'].files[0] = [[0, 1], [3, 0], [15, 1], [33, 1]];
	const { files: changed, version } = await city.missed();
	for (const file of changed) city.note(file);
	assert.equal(version, 40);
	assert.match(city.address(0, 0, 3), /v=33$/, 'what changed');
	assert.ok(city.hasFile(0, 1, 3), 'what is new');
	assert.ok(city.knows(ROUGH, 0, 0), 'nothing becomes rough again');
	assert.equal(city.knows(ROUGH, 40, 0), false, 'where the page has known nothing it asks');
	await city.know(ROUGH, -1, 0);
	// And back, such as after the owner made the map smaller
	giveWhole(50);
	await city.missed();
	assert.ok(city.knows(ROUGH, 80, 0), 'the whole list has all');
});
