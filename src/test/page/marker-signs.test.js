import assert from 'node:assert/strict';
import { registerHooks } from 'node:module';
import { test } from 'node:test';

let painted = 0;
const brush = { measureText: text => ({ width: text.length * 7 }), strokeText() {}, fillText() {}, drawImage() {}, beginPath() {}, arc() {}, fill() {}, canvas: {} };
class Icon {
	width = 32;
	height = 32;

	set src(_) {
		this.onload();
	}
}
Object.assign(globalThis, { document: { createElement: () => ({ getContext: () => brush }) }, Image: Icon, requestAnimationFrame: () => 0 });
// That would bring all of the page along
registerHooks({ resolve: (name, context, next) => name === './marker-painter.js' ? { url: 'data:text/javascript,export const SIGN = 12', shortCircuit: true } : next(name, context) });
const { Signs } = await import('../../main/resources/web/marker-signs.js');
const { redraw } = await import('../../main/resources/web/redraw.js');
const gl = new Proxy({}, { get: (_, name) => name === 'texSubImage2D' ? () => painted++ : () => ({}) });
/** Where a point is on the map, it is in the window as well. */
const camera = { d: 1, reach: 1, toScreen: (x, _, y, wide, high, at = {}) => Object.assign(at, { left: x, top: y, depth: 1, seen: 1, far: 1 }) };

/** Draws `count` pictures of a window with these points. Returns how many of them asked for another one, and how much was painted for them. */
function draw(signs, [wide, high], count) {
	let asked = 0;
	painted = 0;
	for (let i = 0; i < count; i++) {
		redraw.isNeeded = false;
		signs.place(camera, [0, 0], { width: wide * 2, height: high * 2, clientWidth: wide, clientHeight: high }, 16);
		if (redraw.isNeeded) asked++;
	}
	return { asked, painted };
}

/** Points in rows, each with an icon of its own. */
const pointsIn = ([wide, high], count, more = {}) => Array.from({ length: count }, (_, i) => {
	const across = Math.ceil(Math.sqrt(count * wide / high));
	return { id: `${i}`, icon: `icon${i}`, point: [(i % across + .5) * wide / across, 64, (Math.floor(i / across) + 1) * high / Math.ceil(count / across)], ...more };
});

test('with more different icons in the window than the sheet holds, the page still falls asleep', () => {
	for (const [window, count] of [[[1300, 900], 2000], [[4000, 2400], 2000]]) {
		const signs = new Signs(gl, () => ({}));
		signs.take(pointsIn(window, count));
		draw(signs, window, 100);
		assert.ok(signs.count > 300);
		assert.deepEqual(draw(signs, window, 100), { asked: 0, painted: 0 }, `${count} icons in ${window}`);
	}
});

test('the same with more names than it holds', () => {
	const window = [4000, 2400], signs = new Signs(gl, () => ({}));
	signs.take(pointsIn(window, 5000, { icon: 'none' }).map((point, i) => ({ ...point, label: `Shop ${i}` })));
	draw(signs, window, 600);
	assert.ok(signs.count > 300);
	assert.deepEqual(draw(signs, window, 100), { asked: 0, painted: 0 });
});

test('icons without room are not painted', () => {
	const signs = new Signs(gl, () => ({})), points = Array.from({ length: 1000 }, (_, i) => ({ id: `${i}`, icon: `icon${i}`, point: [600 + i % 30, 64, 400 + i / 40] }));
	signs.take(points);
	assert.ok(draw(signs, [1300, 900], 20).painted < 10);
});
