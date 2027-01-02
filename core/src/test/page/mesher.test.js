// What a worker of the page does with a file, and what it gives back. Runs mesher.js as it is, with messages that go the way they do in a browser.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { gzipSync } from 'node:zlib';
import { meshCells } from '../../main/resources/web/mesh-cells.js';
import { AIR, COLUMNS, readRuns, WIDE } from '../../main/resources/web/runs.js';

const answers = [];
Object.assign(globalThis, { onmessage: null, postMessage: (message, transfer = []) => answers.push(structuredClone(message, { transfer })) });
await import('../../main/resources/web/mesher.js');
const ask = message => globalThis.onmessage({ data: structuredClone(message) });
const byId = id => answers.find(answer => answer.id === id);

const HEIGHT = 12, STONE = 1234;
/** A piece as the server writes it: hills of one kind. */
function hills(step) {
	const split = numbers => [...numbers.map(n => n & 255), ...numbers.map(n => n >> 8)], columns = Array.from({ length: COLUMNS }, (_, i) => i);
	return Uint8Array.from([0, 0, HEIGHT, 0, 2, 0, ...split([STONE, AIR]), ...split(columns.map(() => 2)),
		...split(columns.map(i => 1 + (i % WIDE * step + (i / WIDE | 0)) % (HEIGHT - 1))), ...split(columns.flatMap(() => [0, 1]))]);
}

/** A file of the map with these four pieces, packed. */
function fileOf(...pieces) {
	const head = new DataView(new ArrayBuffer(16));
	pieces.forEach((piece, i) => head.setInt32(i * 4, piece?.length ?? 0, true));
	return Uint8Array.from(gzipSync(Buffer.concat([Buffer.from(head.buffer), ...pieces.filter(Boolean)]))).buffer;
}

test('a file becomes the faces of its pieces, and what it was read into is given back only afterwards', async context => {
	const given = [], { transfer } = ArrayBuffer.prototype;
	context.after(() => { ArrayBuffer.prototype.transfer = transfer; });
	ArrayBuffer.prototype.transfer = function (size) {
		if (size === 0) given.push(this.byteLength);
		return transfer.call(this, size);
	};
	const [one, two] = [hills(1), hills(3)];
	await ask({ ids: ['a', null, 'b', 'c'], kind: 'cells', url: 'x', packed: fileOf(one, two, two, null) });
	for (const [id, piece] of [['a', one], ['b', two]]) {
		const wanted = meshCells(readRuns(piece), false), { solid } = byId(id);
		assert.ok(solid.length > 100);
		assert.deepEqual(solid, wanted.solid);
	}
	assert.ok(byId('c').error, 'nothing is there');
	assert.equal(answers.at(-1).done, true);
	const { counts, kinds, lengths } = readRuns(one);
	for (const { byteLength } of [counts, kinds, lengths]) {
		const times = [counts, kinds, lengths].filter(other => other.byteLength === byteLength).length;
		assert.ok(given.filter(size => size === byteLength).length >= 2 * times, `${byteLength} bytes of both pieces`);
	}
});

test('real blocks wait for the tables of their shapes, which one worker reads for all', { timeout: 10_000 }, async () => {
	const about = { quads: Array.from({ length: 19 }, () => []), faces: [0], faceQuads: [], facePlaces: [], solid: [0], joins: [0], fluid: [0], tints: [] };
	const split = count => [...Array(count).fill(1), ...Array(count).fill(0)];
	// Nothing but air
	const air = Uint8Array.from([0, 0, 1, 0, 1, 0, 0, 0, ...split(COLUMNS), ...Array(2 * COLUMNS).fill(0)]);
	const meshed = ask({ ids: ['near', null, null, null], kind: 'near', url: 'y', packed: fileOf(air, null, null, null) });
	await ask({ shapes: new TextEncoder().encode(JSON.stringify(about)) });
	await new Promise(done => setTimeout(done, 20));
	assert.equal(byId('near'), undefined);
	const { tables, isOther } = answers.find(answer => answer.tables);
	assert.equal(isOther, false);
	await ask({ tables });
	await meshed;
	assert.ok(!byId('near').error);
});

test('whoever asks for a file that does not come hears about it', async context => {
	context.mock.method(console, 'warn', () => {});
	globalThis.fetch = async () => ({ ok: false });
	await ask({ file: 7, url: 'z' });
	assert.deepEqual(answers.at(-1), { file: 7 });
});

test('whoever cannot read the shapes says so', async () => {
	await ask({ shapes: new TextEncoder().encode('{"broken": ') });
	assert.deepEqual(answers.at(-1), { areUnread: true });
});
