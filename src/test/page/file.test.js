// How a file of the map is unpacked. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { gzipSync } from 'node:zlib';
import { load } from '../../main/resources/web/file.js';

const bytes = Uint8Array.from({ length: 300_000 }, (_, i) => i * i >> 7);
/** A buffer of its own, as an answer of the server has. */
const packed = content => Uint8Array.from(gzipSync(content)).buffer;

test('a file comes out as it went in, however large it is', async () => {
	for (const length of [0, 1, 300_000]) {
		const file = packed(bytes.subarray(0, length)), { byteLength } = file, { bytes: out, size } = await load('a', file);
		assert.ok(Buffer.from(out).equals(Buffer.from(bytes.subarray(0, length))));
		assert.equal(size, byteLength);
	}
	const { bytes: nothings } = await load('a', packed(new Uint8Array(5_000_000)));
	assert.equal(nothings.length, 5_000_000, 'nothing packs better than one byte again and again');
});

test('what came only in part is no file, and neither is a page of a web server in front', async () => {
	const file = packed(bytes);
	await assert.rejects(load('a', file.slice(0, file.byteLength - 9)));
	await assert.rejects(load('a', file.slice(0, 1000)));
	await assert.rejects(load('a', file.slice(0, 2)));
	await assert.rejects(load('a', new TextEncoder().encode('<!DOCTYPE html><p>Please wait for a moment</p>').buffer));
});

test('a damaged file that seems to be far too long takes no memory', async () => {
	const file = packed(bytes), length = 900_000_000;
	new DataView(file).setUint32(file.byteLength - 4, length, true);
	await assert.rejects(load('a', file), /damaged/);
});
