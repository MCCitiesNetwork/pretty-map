import assert from 'node:assert/strict';
import { registerHooks } from 'node:module';
import { test } from 'node:test';

let painted = 0, looked = 0;
/** Each icon has another colour. */
const getImageData = () => {
	looked++;
	return { data: Uint8ClampedArray.from({ length: 16 * 16 * 4 }, (_, i) => i % 4 === 3 ? 255 : looked * [37, 101, 173][i % 4] % 256) };
};
const brush = { getImageData, measureText: text => ({ width: text.length * 7 }), strokeText() {}, fillText() {}, drawImage() {}, beginPath() {}, arc() {}, fill() {}, canvas: {} };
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
const { findOnScreen, Signs } = await import('../../main/resources/web/marker-signs.js');
const { redraw } = await import('../../main/resources/web/redraw.js');
const gl = new Proxy({}, { get: (_, name) => name === 'texSubImage2D' ? () => painted++ : () => ({}) });
/** Where a point is on the map, it is in the window as well. */
const camera = { d: 1, reach: 1, eye: [0, 0, 0], nearest: x => x, edgesBeyond: () => null, sees: () => true, toScreen: (x, _, y, wide, high, at = {}) => Object.assign(at, { left: x, top: y, depth: 1, seen: 1, far: 1 }) };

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

test('icons without room are dots, and thousands of icons share few of them', () => {
	// A crowd leaves room between its icons
	const signs = new Signs(gl, () => ({})), points = [...pointsIn([1300, 900], 200, { icon: 'crowd', importance: 1 }), ...pointsIn([1300, 890], 5000)];
	signs.take(points);
	draw(signs, [1300, 900], 100);
	const dots = points.filter(({ sign }) => sign.dot);
	assert.ok(dots.length > 50, `${dots.length} dots`);
	assert.ok(new Set(dots.map(({ sign }) => sign.dot)).size < dots.length);
	assert.deepEqual(draw(signs, [1300, 900], 100), { asked: 0, painted: 0 });
});

test('points without an icon all show where there is room, however many they are', () => {
	for (const icon of [undefined, 'dot']) {
		const window = [1300, 900], signs = new Signs(gl, () => ({})), points = pointsIn(window, 400, { icon }).map((point, i) => ({ ...point, colour: i * 7919 }));
		signs.take(points);
		draw(signs, window, 100);
		assert.equal(points.filter(({ sign }) => sign.picture === 1).length, 400);
	}
});

test('whatever is under the mouse shows in full', () => {
	const signs = new Signs(gl, () => ({})), points = pointsIn([1300, 900], 5000, { label: 'Name' });
	signs.take(points);
	draw(signs, [1300, 900], 20);
	const [dot] = points.filter(({ sign }) => sign.dot);
	signs.hovered = dot;
	draw(signs, [1300, 900], 20);
	assert.deepEqual([dot.sign.dot, dot.sign.picture, dot.sign.label], [null, 1, 1]);
	signs.hovered = null;
	draw(signs, [1300, 900], 20);
	assert.deepEqual([!!dot.sign.dot, dot.sign.picture, dot.sign.label], [true, 0, 0]);
});

/** Numbers by chance, but the same each time. */
function chance(seed) {
	return () => {
		seed = seed * 48271 % 2147483647;
		return seed / 2147483647;
	};
}

/** The rule without any squares: all that is before the eye, no more than 40 pixels outside of the window, and near and far enough. */
function isOnScreen(camera, { point: [x, y, z], nearest = 0, farthest = Infinity }, width, height) {
	const { left, top, depth, seen, far } = camera.toScreen(x, y + 64, z, width, height), distance = far * camera.d / camera.reach;
	return depth > .4 && seen > 0 && left > -40 && top > -40 && left < width + 40 && top < height + 40 && distance >= nearest && distance <= farthest;
}

for (const [name, about, reach] of [['a flat map', {}, 6000], ['a planet', { globe: 'whole', radius: 1500 }, 2000], ['a large planet', { globe: 'whole', radius: 6000 }, 7000], ['a map that bends from afar', { globe: 'bent', radius: 3000 }, 3000]]) {
	test(`points are found by squares as if each was looked up: ${name}`, async () => {
		const [width, height] = [1000, 700], all = { kind: 'land', sea: 62, middle: [0, 0], radius: 6000, start: [0, 0, 100, 0, 0], ...about };
		const element = { querySelectorAll: () => [], addEventListener() { }, children: [], dataset: {}, classList: { toggle() { } } };
		Object.assign(globalThis, { say: (name, english) => english, addEventListener() { }, visualViewport: element, innerWidth: width, innerHeight: height, matchMedia: () => ({ matches: false }),
			localStorage: { getItem: () => null, setItem() { } }, distanceFor: blocks => blocks, homeOf: () => [0, 0, 100, 0, 0] });
		Object.assign(document, { querySelector: () => element, addEventListener() { } });
		const { Camera } = await import('../../main/resources/web/camera.js'), { settings } = await import('../../main/resources/web/settings.js');
		settings.about = all;
		const real = new Camera({ about: all, heights: { at: () => 64, atLeast: () => 64, keepAround() { } } }), random = chance(7), within = most => (random() * 2 - 1) * most;
		let looked = 0, found = 0, possible = 0, bent = 0;
		real.toScreen = (...place) => {
			looked++;
			return Camera.prototype.toScreen.apply(real, place);
		};
		for (let round = 0; round < 40; round++) {
			// Every other time all of them are close together, where heights count
			const spread = round % 2 ? reach : 250, signs = new Signs(gl, () => ({})), points = Array.from({ length: 600 }, (_, i) => ({ id: `${i}`, icon: 'one', importance: i % 3,
				point: [within(spread), within(192) + 128, within(spread)], ...i % 5 ? {} : { nearest: 200, farthest: 3000 } }));
			signs.take(points);
			for (let turn = 0; turn < 12; turn++) {
				Object.assign(real, { x: within(spread), z: within(spread), d: 20 * 400 ** random(), p: random() * 88, r: within(180), shownPitch: undefined });
				real.aim(width, height);
				bent += real.ball ? 1 : 0;
				for (const { sign } of points) if (random() < .1) sign.picture = sign.label = 1;
				const wanted = points.filter(point => isOnScreen(real, point, width, height));
				looked -= points.length;
				const here = findOnScreen(points, signs.squares, real, width, height);
				assert.deepEqual(here.map(({ id }) => id), wanted.map(({ id }) => id));
				found += here.length;
				possible += points.length;
			}
		}
		assert.ok(found > 1000, `${found}`);
		assert.ok(looked < .85 * possible, `${looked} of ${possible}`);
		assert.ok(about.globe ? bent > 100 : bent === 0, `${bent} times a ball`);
	});
}

test('an icon that left the window with all others around it does not count as shown', () => {
	const signs = new Signs(gl, () => ({})), points = pointsIn([1300, 900], 20);
	signs.take(points);
	draw(signs, [1300, 900], 20);
	assert.ok(signs.shown.length > 10);
	camera.sees = () => false;
	draw(signs, [1300, 900], 2);
	camera.sees = () => true;
	assert.equal(signs.shown.length, 0);
	draw(signs, [1300, 900], 1);
	assert.ok(signs.shown.every(({ sign }) => sign.picture < 1), 'they come back slowly');
	// Something changes on the map while the last ones leave
	signs.take(points);
	camera.sees = () => false;
	draw(signs, [1300, 900], 1);
	camera.sees = () => true;
	assert.equal(signs.shown.length, 0);
});
