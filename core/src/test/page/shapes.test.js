// Who reads the shapes of blocks, and that all workers get them, also when something goes wrong.
import assert from 'node:assert/strict';
import { test } from 'node:test';

/** A worker that only notes what it gets, as a browser hands it over. */
class Helper {
	sent = [];
	isGone = false;

	postMessage(message, transfer = []) {
		this.sent.push(structuredClone(message, { transfer }));
	}

	terminate() {
		this.isGone = true;
	}
}

const readers = [];
Object.assign(globalThis, { earlyPieces: {}, matchMedia: () => ({ matches: false }), requestAnimationFrame: () => 0, document: { hidden: false, addEventListener() {} },
	Worker: class extends Helper {
		constructor() {
			super();
			readers.push(this);
		}
	} });
const { Pieces } = await import('../../main/resources/web/pieces.js');

function open() {
	globalThis.workers = [new Helper(), new Helper(), new Helper()];
	readers.length = 0;
	const told = [], pieces = new Pieces({}, { about: {}, heights: {} }, data => told.push(data));
	return { pieces, told };
}

const SHAPES = [1, 2, 3], shapesNow = () => Uint8Array.from(SHAPES), tablesOf = number => ({ firstFace: Uint32Array.from([number]), solid: Uint8Array.from([number]) });
const got = (worker, name) => worker.sent.filter(message => message[name]).map(message => message[name]);

test('a worker that ends afterwards reads the shapes, and all others get its tables', () => {
	const { pieces, told } = open(), shapes = shapesNow();
	pieces.awaitShapes();
	pieces.showShapes(shapes);
	assert.equal(readers.length, 1);
	const [reader] = readers;
	assert.deepEqual([...reader.sent[0].shapes], SHAPES);
	for (const worker of workers) assert.deepEqual(got(worker, 'expectShapes'), [true]);
	reader.onmessage({ data: { tables: tablesOf(7), table: 'for the chip' } });
	for (const worker of workers) assert.deepEqual(got(worker, 'tables'), [tablesOf(7)]);
	assert.ok(reader.isGone);
	assert.equal(shapes.length, 0, 'given back');
	assert.equal(told[0].table, 'for the chip');
});

test('when that worker cannot start, or fails later, another one reads them', () => {
	for (const isEarly of [true, false]) {
		const { pieces } = open();
		pieces.awaitShapes();
		if (isEarly) readers[0].onerror();
		pieces.showShapes(shapesNow());
		if (!isEarly) readers[0].onerror();
		assert.deepEqual(got(workers[0], 'shapes').map(shapes => [...shapes]), [SHAPES], isEarly ? 'not started' : 'failed');
		workers[0].onmessage({ data: { tables: tablesOf(8) } });
		for (const worker of workers) assert.deepEqual(got(worker, 'tables'), [tablesOf(8)]);
	}
});

test('other shapes wait until the first ones are read, and go to a worker that knows those', async () => {
	const { pieces } = open();
	pieces.showShapes(shapesNow());
	pieces.showShapes(Uint8Array.from([9]));
	await null;
	assert.equal(got(workers[0], 'shapes').length, 0);
	readers[0].onmessage({ data: { tables: tablesOf(1) } });
	await new Promise(done => setTimeout(done));
	assert.deepEqual(got(workers[0], 'shapes').map(shapes => [...shapes]), [[9]]);
	assert.equal(readers.length, 1);
});
