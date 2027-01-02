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

test('names of two sizes that come and go by turns do not clear everything away in each picture', () => {
	const sheet = new Sheet(gl, () => {}), groups = [labels(900, 30), labels(900, 60, 5000)];
	sheet.setSizes(2);
	// Long enough each time that what the others left behind is old
	const drawOne = i => draw(sheet, groups[Math.floor(i / 3) % 2]);
	for (let i = 0; i < 120; i++) drawOne(i);
	const before = sheet.version;
	for (let i = 0; i < 60; i++) drawOne(i);
	assert.ok(sheet.version - before <= 1, `${sheet.version - before} times in 60 pictures`);
});

/** A graphics chip that notes what it gets, and refuses some canvases as WebGL does. `isOn` are the switches that were left on. */
function strictChip(refuses) {
	const taken = [], isOn = new Set();
	const gl = new Proxy({}, { get: (_, name) => ({
		pixelStorei: (key, value) => value ? isOn.add(key) : isOn.delete(key),
		texSubImage2D: (...args) => {
			if (refuses(args.at(-1))) throw new TypeError('Type error');
			taken.push(args.at(-1));
		},
	})[name] ?? (/^[A-Z]/.test(name) ? name : () => ({})) });
	return { gl, taken, isOn };
}

/** Runs something in a browser with this class. */
function withCanvas(type, run) {
	globalThis.OffscreenCanvas = type;
	try {
		run();
	} finally {
		delete globalThis.OffscreenCanvas;
	}
}

const asideBrush = { ...brush, canvas: { isAside: true } };

test('names are painted aside from the page where WebGL takes them from there', () => withCanvas(class {
	getContext = () => asideBrush;
}, () => {
	const { gl, taken } = strictChip(() => false);
	assert.equal(draw(new Sheet(gl, () => {}), labels(3, 10)), 3);
	assert.deepEqual(taken, Array(3).fill(asideBrush.canvas));
}));

test('where WebGL takes no canvas from aside, as in Safari 16, names come from one of the page', () => withCanvas(class {
	getContext = () => asideBrush;
}, () => {
	const { gl, taken, isOn } = strictChip(canvas => canvas.isAside), sheet = new Sheet(gl, () => {}), now = labels(3, 10);
	for (let i = 0; i < 3; i++) assert.equal(draw(sheet, now), 3);
	assert.deepEqual(taken, Array(3).fill(brush.canvas));
	assert.equal(isOn.size, 0);
}));

test('a browser that has such canvases and cannot write on them shows names as well', () => {
	for (const type of [class {
		getContext = () => null;
	}, class {
		constructor() {
			throw new TypeError('Illegal constructor');
		}
	}]) {
		withCanvas(type, () => {
			const { gl, taken } = strictChip(() => false);
			assert.equal(draw(new Sheet(gl, () => {}), labels(3, 10)), 3);
			assert.equal(taken.length, 3);
		});
	}
});

test('a name that cannot be painted is left out, and only that one, without trying again in each picture', context => {
	const warn = context.mock.method(console, 'warn', () => {});
	context.mock.method(brush, 'fillText', text => {
		if (text.startsWith('bad')) throw new Error('No such font');
	});
	const { gl, taken, isOn } = strictChip(() => false), sheet = new Sheet(gl, () => {}), now = ['good 1', 'bad', 'good 2'];
	for (let i = 0; i < 200; i++) assert.equal(draw(sheet, now), 2);
	assert.equal(warn.mock.callCount(), 1);
	assert.equal(taken.length, 2);
	assert.equal(isOn.size, 0);
	// Its place goes to others, also once the sheet is full
	for (let from = 0; from < 9000; from += 300) assert.ok(draw(sheet, [...labels(300, 30, from), `bad ${from}`]) <= 300);
	for (let i = 0; i < 100; i++) draw(sheet, now);
	assert.equal(draw(sheet, now), 2);
});
