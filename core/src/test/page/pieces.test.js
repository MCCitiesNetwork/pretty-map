// What the page keeps on the graphics chip, and what it lets go of.
import assert from 'node:assert/strict';
import { test } from 'node:test';

const FACES = 1_000_000, LEVEL = 1;

const worker = { postMessage() { } };
Object.assign(globalThis, { workers: [worker], earlyPieces: {}, matchMedia: () => ({ matches: false }), requestAnimationFrame: () => 0,
	document: { hidden: false, addEventListener() { } } });
const { Pieces } = await import('../../main/resources/web/pieces.js');

/** A graphics chip that takes everything. */
const gl = new Proxy({}, { get: (_, name) => name === 'getParameter' ? () => 4096 : () => ({}) });
const city = { about: {}, heights: { highestIn: () => 0, lowestIn: () => 0 }, has: () => true, knows: () => true, hasFile: () => false,
	address: (level, x, z) => `${level}/${x}_${z}?v=1`, firstAddress: () => undefined };

/** Puts so many pieces on the chip, of 8 MB each, the first of them seen first. */
function filled(count) {
	const pieces = new Pieces(gl, city, () => { });
	for (let i = 0; i < count; i++) {
		pieces.frame = i;
		const piece = pieces.get(LEVEL, i, 0, 0, false);
		worker.onmessage({ data: { id: `0 ${piece.id}`, solid: new Uint32Array(2 * FACES), clear: new Uint32Array(0), lo: 0, h: 1, ms: 1, parts: [] } });
		while (piece.state !== 'here') pieces.unpack();
	}
	return pieces;
}

/** What is kept after so many more frames in which nothing new was seen. */
function after(pieces, frames) {
	for (let i = 0; i < frames; i++) {
		pieces.frame++;
		pieces.tidy();
	}
	return pieces.measured.onChip;
}

test('little is kept for good', () => {
	const pieces = filled(20), before = pieces.measured.onChip;
	assert.ok(before >= 160e6 && before < 256e6, before);
	assert.equal(after(pieces, 300), before);
});

test('after a long way the limit is reached again soon, and what was seen last stays', () => {
	const pieces = filled(100);
	assert.ok(pieces.measured.onChip > 700e6);
	const left = after(pieces, 32);
	assert.ok(left <= 256e6, `${left / 1e6} MB`);
	assert.ok(left > 240e6, 'no more than it has to');
	assert.ok(pieces.find(LEVEL, 99, 0));
	assert.equal(pieces.find(LEVEL, 0, 0), undefined);
});

test('what is in the picture stays, however much it is', () => {
	const pieces = filled(100);
	for (let i = 0; i < 200; i++) {
		pieces.frame++;
		for (let x = 0; x < 100; x++) pieces.get(LEVEL, x, 0, 0, false);
		pieces.tidy();
	}
	assert.equal(pieces.count, 100);
});

test('pieces that wait for the picture they wear do not count as on their way for good after going to another world', () => {
	const CELLS = 2, worn = { ...city, hasFile: () => true, address: (level, x, z) => `https://map/${level}/${x}_${z}?v=1` };
	const pieces = new Pieces(gl, worn, () => { }), [first, second] = [0, 1].map(x => pieces.get(CELLS, x, 0, 0, false));
	pieces.ask();
	assert.equal(pieces.coming, 2);
	// The faces of both come before their picture does
	for (const { id } of [first, second]) {
		worker.onmessage({ data: { id: `0 ${id}`, isWorn: true, solid: new Uint32Array(2), clear: new Uint32Array(0), lo: 0, h: 1, ms: 1, parts: [] } });
	}
	pieces.unpack();
	pieces.clear();
	worker.onmessage({ data: { picture: '0 8/0/0', skin: null } });
	pieces.unpack();
	assert.equal(pieces.coming, 0);
});

test('while nobody looks only what is in the picture stays, and the rest can be asked for again', () => {
	const pieces = filled(10), shown = [3, 4].map(x => pieces.find(LEVEL, x, 0));
	pieces.keepOnly(new Set(shown));
	assert.equal(pieces.measured.onChip, 16e6);
	assert.deepEqual([3, 4].map(x => pieces.find(LEVEL, x, 0)), shown);
	assert.equal(pieces.get(LEVEL, 5, 0, 0, false).state, 'wanted');
});

test('a mast that is higher than the rough heights say counts for its place and all coarser ones', () => {
	const pieces = new Pieces(gl, city, () => { }), places = [[LEVEL, 0, 0], [LEVEL + 1, 0, 0]], HIGH = 150;
	for (const place of places) assert.ok(pieces.topOf(...place) < HIGH);
	const piece = pieces.get(LEVEL, 0, 0, 0, false);
	worker.onmessage({ data: { id: `0 ${piece.id}`, solid: new Uint32Array(2), clear: new Uint32Array(0), lo: 0, h: HIGH / 2, ms: 1, parts: [] } });
	pieces.unpack();
	for (const place of places) assert.equal(pieces.topOf(...place), HIGH);
});

test('shapes that nobody can read do not hold up the next ones', async context => {
	const readers = [], asked = [], { postMessage } = worker;
	context.after(() => {
		worker.postMessage = postMessage;
		delete globalThis.Worker;
	});
	worker.postMessage = message => asked.push(message);
	globalThis.Worker = class {
		constructor() { readers.push(this); }
		postMessage() { }
		terminate() { this.isGone = true; }
	};
	const pieces = new Pieces(gl, city, () => { }), [broken, next, last] = [1, 2, 3].map(i => Uint8Array.of(i));
	pieces.showShapes(broken);
	pieces.showShapes(next);
	readers[0].onmessage({ data: { areUnread: true } });
	assert.ok(readers[0].isGone);
	pieces.showShapes(last);
	await new Promise(setImmediate);
	assert.deepEqual(asked.map(({ shapes }) => shapes).filter(Boolean), [next, last]);
	assert.ok(!asked.some(({ tables }) => tables));
});

test('the same when one of the usual workers has to read them', async context => {
	const asked = [], { postMessage } = worker;
	context.after(() => {
		worker.postMessage = postMessage;
		delete globalThis.Worker;
	});
	worker.postMessage = message => asked.push(message);
	let reader;
	globalThis.Worker = class {
		constructor() { reader = this; }
		postMessage() { }
		terminate() { }
	};
	const pieces = new Pieces(gl, city, () => { }), [broken, next] = [1, 2].map(i => Uint8Array.of(i));
	pieces.showShapes(broken);
	reader.onerror();
	worker.onmessage({ data: { areUnread: true } });
	pieces.showShapes(next);
	await new Promise(setImmediate);
	assert.deepEqual(asked.map(({ shapes }) => shapes).filter(Boolean), [broken, next]);
	assert.equal(pieces.coming, 0);
});

test('whoever wants to know what stands somewhere waits until the page knows which files there are', async context => {
	const asked = [], { postMessage } = worker;
	context.after(() => {
		worker.postMessage = postMessage;
	});
	worker.postMessage = message => asked.push(message);
	let come, isKnown = false;
	const coming = new Promise(done => {
		come = () => done(isKnown = true);
	});
	// As in a very large world, whose list comes in parts
	const pieces = new Pieces(gl, { ...city, knows: () => isKnown, know: () => coming, hasFile: () => isKnown }, () => { }), RUNS = [1, 2, 3, 4];
	const read = pieces.read(3, 4);
	await new Promise(setImmediate);
	assert.equal(asked.length, 0);
	come();
	await new Promise(setImmediate);
	assert.equal(asked.length, 1, 'there is a file after all');
	worker.onmessage({ data: { runs: asked[0].runs, pieces: RUNS } });
	assert.equal(await read, RUNS);
});
