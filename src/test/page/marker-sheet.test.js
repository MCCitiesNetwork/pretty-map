import assert from 'node:assert/strict';
import { test } from 'node:test';

const brush = { measureText: text => ({ width: text.length * 7 }), strokeText() {}, fillText() {}, canvas: {} };
globalThis.document = { createElement: () => ({ getContext: () => brush }) };
const { Sheet } = await import('../../main/resources/web/marker-sheet.js');
const gl = new Proxy({}, { get: () => () => ({}) });

/** Draws a picture with these labels, and returns how many of them are on the sheet. */
function draw(sheet, labels) {
	sheet.next();
	const entries = labels.map(text => sheet.label(text));
	entries.filter(Boolean).forEach(entry => sheet.keep(entry));
	return entries.filter(Boolean).length;
}

const labels = (count, length, from = 0) => Array.from({ length: count }, (_, i) => String(from + i).padEnd(length, '.'));

test('labels that were in the picture long ago make room for others, also when those have another size', () => {
	let news = 0;
	const sheet = new Sheet(gl, () => news++);
	sheet.setSizes(2);
	// Somebody flies along names of all lengths, until the sheet is full
	for (let from = 0; from < 4000; from += 100) draw(sheet, labels(100, 5 + from / 100, from));
	for (let i = 0; i < 100; i++) draw(sheet, labels(5, 30, 9000));
	const now = labels(300, 30, 9000);
	const counts = Array.from({ length: 100 }, () => draw(sheet, now));
	assert.equal(counts.at(-1), now.length);
	news = 0;
	draw(sheet, now);
	assert.equal(news, 0);
});

test('a picture with more labels than there is room for does not paint all of them anew each time', () => {
	const sheet = new Sheet(gl, () => {});
	sheet.setSizes(2);
	const now = labels(3000, 30);
	draw(sheet, now);
	const before = sheet.version;
	for (let i = 0; i < 50; i++) draw(sheet, now);
	assert.ok(sheet.version - before <= 1);
});
