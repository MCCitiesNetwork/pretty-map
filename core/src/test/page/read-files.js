// Reads with the scripts of the page what the server wrote. PageReadsTest starts it, with the folder of the files.
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { BlockShapes, ShapeTables } from '../../main/resources/web/block-shapes.js';
import { follow, load } from '../../main/resources/web/file.js';
import { readGuesses } from '../../main/resources/web/guesses.js';
import { readCells } from '../../main/resources/web/piece.js';
import { readQuickly } from '../../main/resources/web/quick-faces.js';
import { piecesOf, readRuns, widen } from '../../main/resources/web/runs.js';

const folder = process.argv[2], read = name => new Uint8Array(readFileSync(join(folder, name)));
const names = end => readdirSync(folder).filter(name => name.endsWith(end)).map(name => name.slice(0, -end.length));
const same = (one, other, what) => assert.ok(Buffer.from(one.buffer, one.byteOffset, one.byteLength)
	.equals(Buffer.from(other.buffer, other.byteOffset, other.byteLength)), what);

const files = names('.dense');
for (const name of files) {
	const plain = read(`${name}.plain`), dense = read(`${name}.dense`);
	same(widen(dense), plain, `${name}: the same bytes as the server`);
	const others = piecesOf(plain);
	piecesOf(dense).forEach((piece, i) => {
		assert.equal(!piece, !others[i], `${name}: which pieces there are`);
		if (!piece) return;
		const one = readCells(piece), other = readCells(others[i]);
		assert.deepEqual([one.lowest, one.height], [other.lowest, other.height], `${name}: how high it is`);
		same(one.cells, other.cells, `${name}: the blocks`);
		same(one.rest, other.rest, `${name}: what comes after them`);
	});
}

// Both ways to read files that were guessed: slowly, and with the program
const guessed = names('.guessed'), shapes = new BlockShapes(new ShapeTables({ quads: Array.from({ length: 19 }, () => []), faces: [0], faceQuads: [], facePlaces: [],
	solid: [0], joins: [0], fluid: [0] }));
for (const name of guessed) {
	const plain = read(`${name}.whole`), file = read(`${name}.guessed`), quick = readQuickly(file, shapes);
	same(widen(file), plain, `${name}: the same bytes as the server`);
	assert.equal(!quick, name === '60001', `${name}: the program has read it, if there was room`);
	for (const pieces of [readGuesses(file), quick].filter(Boolean)) {
		piecesOf(plain).forEach((piece, i) => {
			const one = readRuns(piece), other = pieces[i];
			assert.deepEqual([one.lowest, one.height], [other.lowest, other.height], `${name}: how high it is`);
			for (const list of ['counts', 'kinds', 'lengths', 'rest']) same(one[list], other[list], `${name}: ${list}`);
		});
	}
	same((await load('here', file.slice().buffer)).bytes, file, `${name}: it came as it was sent`);
	file[file.length >> 1] ^= 1;
	await assert.rejects(load('here', file.slice().buffer), `${name}: damage is noticed`);
}

const changes = names('.steps');
for (const name of changes) {
	const old = read(`${name}.old`), steps = read(`${name}.steps`);
	same(follow(old, steps), read(`${name}.now`), `${name}: the new version`);
	const other = old.map(byte => byte ^ 1);
	assert.equal(follow(other, steps), null, `${name}: another old version is noticed`);
}
console.log(`${files.length} files, ${guessed.length} guessed, ${changes.length} changes`);
