// Flying freely through the world. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';

const nothing = new Proxy(() => nothing, { get: (_, name) => name === Symbol.iterator ? [][Symbol.iterator].bind([]) : name === Symbol.toPrimitive ? () => '' : nothing });
Object.assign(globalThis, { document: nothing, visualViewport: nothing, addEventListener() { }, innerWidth: 1000, innerHeight: 700, devicePixelRatio: 1, location: { search: '' },
	matchMedia: () => ({ matches: false }), requestAnimationFrame: () => 0, distanceFor: blocks => blocks, homeOf: () => [0, 0, 100, 0, 0] });
const { Camera } = await import('../../main/resources/web/camera.js');
const { FreeFlight } = await import('../../main/resources/web/free-flight.js');
const { BOTTOM, GROUND } = await import('../../main/resources/web/heights.js');
const { redraw } = await import('../../main/resources/web/redraw.js');

const LAND = 64, ROOF = 80;

/** A flat world with a large hall over its middle: all that is known of heights there is its roof. */
function world(about = {}) {
	const heightAt = (x, z, plane) => Math.max(Math.abs(x), Math.abs(z)) < 12 ? ROOF : LAND;
	const all = { sea: 62, kind: 'land', middle: [0, 0], radius: 2000, start: [0, 0, 100], ...about };
	const camera = new Camera({ about: all, heights: { at: heightAt, atLeast: heightAt, keepAround() { } } });
	camera.blocks = { at: () => 0, firstOn: () => null, leftBehind: () => 0 };
	globalThis.view = { about: all, cam: camera, heightAt, rangeIn: () => [LAND - BOTTOM, ROOF - BOTTOM], eye: () => camera.eye, canvas: { clientWidth: 1000, clientHeight: 700 },
		ground: (x, y) => camera.groundAt(x, y, 1000, 700), ray: (x, y) => camera.rayAt(x, y, 1000, 700), whenHeights: () => false };
	return camera;
}

/** So many pictures of 16 ms, with these keys held: ahead, to the right, up. */
function pass(camera, frames, keys = [0, 0, 0]) {
	for (let i = 0; i < frames; i++) {
		camera.flight?.move(16, keys);
		camera.keepInside();
		camera.stand(16);
	}
	camera.aim(1000, 700);
}

function lookingAt(place, about) {
	const camera = world(about);
	Object.assign(camera, place);
	pass(camera, 400);
	return camera;
}

const takeOff = (camera, height) => {
	camera.flight = new FreeFlight(camera, height);
	pass(camera, 1);
	return camera;
};
/** Where a few places of the world are in the window. */
const picture = camera => [[0, 64, 0], [40, 70, -30], [-25, 100, 10]].map(([x, y, z]) => camera.toScreen(x + 300, y - BOTTOM, z + 300, 1000, 700)).flatMap(({ left, top }) => [left, top]);
const isSame = (a, b, by) => a.forEach((v, i) => assert.ok(Math.abs(v - b[i]) < by, `${a.map(Math.round)} and ${b.map(Math.round)}`));
const heightOf = camera => camera.eye[1] + BOTTOM;

test('taking off changes nothing in the picture, from any lean', () => {
	for (const p of [48, 72, 86, 25, 0]) {
		const camera = lookingAt({ x: 300, z: 300, d: 90, p, r: 40 }), before = picture(camera);
		camera.flight = new FreeFlight(camera);
		camera.aim(1000, 700);
		isSame(picture(camera), before, .5);
		// Out of the distance of a view from above it comes on its own. What it looked at stays where it was
		const from = camera.toScreen(300, camera.y - BOTTOM, 300, 1000, 700);
		pass(camera, 400);
		assert.ok(Math.abs(camera.reach - camera.d) < .01, 'like a camera of its own');
		assert.ok(Math.hypot(camera.toScreen(300, 66 - BOTTOM, 300, 1000, 700).left - from.left, camera.toScreen(300, 66 - BOTTOM, 300, 1000, 700).top - from.top) < 3);
	}
});

test('that also holds where a roof leaves the camera less room to lean', () => {
	const camera = lookingAt({ x: 0, z: -14, d: 20, p: 80, r: 0 }), at = () => [[0, 64, -14], [5, 66, -20]].flatMap(([x, y, z]) => {
		const { left, top } = camera.toScreen(x, y - BOTTOM, z, 1000, 700);
		return [left, top];
	}), before = at();
	assert.ok(camera.shownPitch < 70, `${camera.shownPitch}`);
	camera.flight = new FreeFlight(camera);
	camera.aim(1000, 700);
	isSame(at(), before, .5);
});

test('coming back to the usual view changes nothing either, as long as it looks at the land', () => {
	const camera = takeOff(lookingAt({ x: 300, z: 300, d: 90, p: 60, r: 40 }));
	pass(camera, 50);
	const before = picture(camera);
	camera.flight.end();
	pass(camera, 1);
	assert.equal(camera.flight, null);
	isSame(picture(camera), before, 4);
	assert.ok(Math.hypot(camera.x - 300, camera.z - 300) < 3 && Math.abs(camera.d - 90) < 4, `${camera.x}, ${camera.z} from ${camera.d}`);
});

test('whoever looks into the sky gets back above land not far ahead', () => {
	for (const p of [89, 100, 175]) {
		const camera = takeOff(Object.assign(world(), { x: 300, z: 300, d: 60, p, r: 0 }), 100);
		camera.flight.end();
		pass(camera, 200);
		assert.ok(camera.p <= camera.steepest && (p < 90 || camera.p === 72), `${camera.p}`);
		assert.ok(Math.hypot(camera.x - 300, camera.z - 300) < 400);
		assert.ok([camera.x, camera.z, camera.y, camera.d, ...camera.eye].every(Number.isFinite));
	}
});

test('keys move it where it looks, on one height, and nothing is in its way', () => {
	const camera = takeOff(Object.assign(world(), { x: 0, z: 40, d: 60, p: 90, r: 0 }), 68);
	pass(camera, 400, [1, 0, 0]);
	assert.ok(camera.z < -12, `through the hall: ${camera.z}`);
	assert.ok(Math.abs(camera.x) < .01 && Math.abs(heightOf(camera) - 68) < .01);
	pass(camera, 50, [0, 1, 0]);
	assert.ok(camera.x > 1);
	pass(camera, 50, [0, 0, 1]);
	assert.ok(heightOf(camera) > 70);
});

test('it is quicker high above the land than in a street', () => {
	const way = height => {
		const camera = takeOff(Object.assign(world(), { x: 300, z: 300, d: 60, p: 90, r: 0 }), height);
		pass(camera, 60);
		const from = camera.z;
		pass(camera, 60, [1, 0, 0]);
		return from - camera.z;
	};
	const [street, high] = [way(66), way(364)];
	assert.ok(street > 5 && street < 20, `${street} blocks in a second`);
	assert.ok(high > street * 10);
});

test('nobody gets lost below the land, far above it or beside the world', () => {
	const camera = takeOff(Object.assign(world(), { x: 300, z: 300, d: 60, p: 90, r: 0 }), 70);
	pass(camera, 3000, [0, 0, -1]);
	assert.ok(heightOf(camera) > LAND - 20 && heightOf(camera) < LAND, `${heightOf(camera)}`);
	pass(camera, 6000, [0, 0, 1]);
	assert.ok(heightOf(camera) < LAND + 1100, `${heightOf(camera)}`);
	pass(camera, 6000, [1, 1, 0]);
	const away = Math.hypot(camera.x, camera.z);
	assert.ok(away > 2000 && away < 3100, `${away}`);
});

test('a hand takes the picture along, up to straight up and down', () => {
	const camera = takeOff(Object.assign(world(), { x: 300, z: 300, d: 60, p: 90, r: 0 }), 90), at = () => camera.toScreen(300, 90 - BOTTOM, 100, 1000, 700);
	const before = at();
	camera.flight.look(60, 40, 700);
	camera.aim(1000, 700);
	assert.ok(Math.abs(at().left - before.left - 60) < 3 && Math.abs(at().top - before.top - 40) < 3);
	camera.flight.look(0, 1e5, 700);
	pass(camera, 1);
	assert.ok(camera.p < 180 && camera.p > 170);
	assert.ok([...camera.matrix].every(Number.isFinite));
	camera.flight.look(0, -1e5, 700);
	pass(camera, 1);
	assert.ok(camera.p >= 0);
});

test('the wheel goes towards what is under the mouse, and comes to rest there', () => {
	const camera = takeOff(Object.assign(world(), { x: 300, z: 300, d: 60, p: 90, r: 0 }), 90), from = [...camera.eye];
	camera.flight.goAhead(1, camera.rayAt(800, 350, 1000, 700));
	pass(camera, 200);
	const way = camera.eye.map((v, i) => v - from[i]);
	assert.ok(way[0] > 1 && way[2] < -1 && Math.abs(way[1]) < .01, `${way}`);
	redraw.isNeeded = false;
	pass(camera, 1);
	assert.equal(redraw.isNeeded, false, 'it comes to rest, or the page never sleeps');
});

test('two fingers move it: apart ahead, and along with the hand', () => {
	const camera = takeOff(Object.assign(world(), { x: 300, z: 300, d: 60, p: 90, r: 0 }), 90), from = [...camera.eye];
	camera.flight.carry([[400, 300], [600, 300]], [[350, 300], [650, 300]], 700);
	pass(camera, 1);
	assert.ok(camera.eye[2] < from[2] - 1 && Math.abs(camera.eye[0] - from[0]) < .01);
	camera.flight.carry([[400, 300], [600, 300]], [[450, 350], [650, 350]], 700);
	pass(camera, 1);
	assert.ok(camera.eye[0] < from[0] && camera.eye[1] > from[1]);
});

test('a world that is a ball from afar stays flat, and a planet has no end in the east', () => {
	const camera = takeOff(lookingAt({ x: 300, z: 300, d: 200, p: 60, r: 0 }, { globe: 'whole', half: [2000, 1000] }));
	assert.equal(camera.ball, null);
	camera.x = 1990;
	pass(camera, 600, [0, 1, 0]);
	assert.ok(Math.abs(camera.x) <= 2010 && Number.isFinite(camera.x), `${camera.x}`);
	assert.ok(camera.eye[1] + BOTTOM < 400);
});

test('it is only there where the owner has set no limit to how one may look', () => {
	assert.equal(world().mayFly, true);
	for (const about of [{ onlyFlat: true }, { nearest: 50 }, { steepest: 60 }, { hide: ['clock', 'free-flight'] }]) assert.equal(world(about).mayFly, false, JSON.stringify(about));
	assert.equal(world({ hide: ['clock'] }).mayFly, true);
});
