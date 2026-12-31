// Where the camera goes when something is in its way. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';

const kept = new Map();
const element = { querySelectorAll: () => [], addEventListener() { }, children: [], dataset: {}, classList: { toggle() { } } };
Object.assign(globalThis, { say: (name, english) => english, addEventListener() { }, requestAnimationFrame: () => 0, visualViewport: element, innerWidth: 1000, innerHeight: 700,
	document: { querySelector: () => element, addEventListener() { } }, matchMedia: () => ({ matches: false }),
	localStorage: { getItem: key => kept.get(key) ?? null, setItem: (key, value) => kept.set(key, value) },
	distanceFor: blocks => blocks, homeOf: () => [0, 0, 100, 0, 0] });
const { AIR, Blocks, HIDDEN } = await import('../../main/resources/web/blocks.js');
const { Camera, UNDER_ROOFS } = await import('../../main/resources/web/camera.js');
const { GROUND } = await import('../../main/resources/web/heights.js');
const { isShown, toggle } = await import('../../main/resources/web/layers.js');
const { redraw } = await import('../../main/resources/web/redraw.js');
const { settings } = await import('../../main/resources/web/settings.js');

const LAND = 64, STONE = 5, WIDE = 66, SPOT = 8, TOP = 256;

/** The runs of a piece out of what stands where. Like the server, it counts from the bottom of the world. */
function runsOf(kindAt, isEmpty, west, north) {
	const counts = [], kinds = [], lengths = [];
	for (let i = 0; i < WIDE * WIDE; i++) {
		const x = west + i % WIDE - 1, z = north + (i / WIDE | 0) - 1, before = kinds.length;
		if (isEmpty(x, z)) {
			kinds.push(HIDDEN, STONE, AIR);
			lengths.push(LAND + 63, 1, TOP - LAND);
			counts.push(3);
			continue;
		}
		for (let y = -64; y < TOP; y++) {
			const kind = kindAt(x, y, z);
			if (kinds.length > before && kinds.at(-1) === kind) lengths[lengths.length - 1]++;
			else kinds.push(kind) && lengths.push(1);
		}
		counts.push(kinds.length - before);
	}
	return { lowest: 0, height: TOP + 64, counts, kinds, lengths };
}

/** A camera over flat land with boxes on it: from x, y, z to x, y, z. Hollow ones have a room, and others nothing that anybody sees. */
async function over(boxes, { isHere = true, about = {} } = {}) {
	const isIn = ([a, b, c, d, e, f], x, y, z, by = 0) => x >= a + by && x < d - by && y >= b + by && y < e - by && z >= c + by && z < f - by;
	const kindAt = (x, y, z) => {
		const box = boxes.find(box => isIn(box, x, y, z));
		if (box) return !isIn(box, x, y, z, 1) ? STONE : box[6] ? AIR : HIDDEN;
		return y >= LAND ? AIR : y === LAND - 1 ? STONE : HIDDEN;
	};
	const heightAt = (x, z, plane) => {
		const west = Math.floor(x / SPOT) * SPOT, north = Math.floor(z / SPOT) * SPOT;
		return plane === GROUND ? LAND : Math.max(LAND, ...boxes.filter(([a, , c, d, , f]) => a < west + SPOT && d > west && c < north + SPOT && f > north).map(box => box[4]));
	};
	const heights = { at: heightAt, atLeast: heightAt, keepAround() { } };
	settings.about = { kind: 'land', sea: 62, middle: [0, 0], radius: 5000, start: [0, 0, 100, 0, 0], ...about };
	const camera = new Camera({ about: settings.about, heights });
	const isEmpty = (x, z) => boxes.every(([a, , c, d, , f]) => x < a || x >= d || z < c || z >= f);
	const load = async (x, z) => {
		camera.asked++;
		return [0, 1, 2, 3].map(i => runsOf(kindAt, isEmpty, x * 128 + (i & 1) * 64, z * 128 + (i >> 1) * 64));
	};
	camera.asked = 0;
	camera.blocks = new Blocks(isHere ? load : () => new Promise(() => { }), () => { });
	/** Looks at a place until all is still, and returns how it leans then. */
	camera.rest = async (place, player = null) => {
		Object.assign(camera, place, { lookUp: player });
		for (let i = 0; i < 12; i++) {
			for (let k = 0; k < 100; k++) camera.stand(16);
			await new Promise(done => setImmediate(done));
		}
		redraw.isNeeded = false;
		camera.stand(16);
		assert.equal(redraw.isNeeded, false, 'it comes to rest, or the page never sleeps');
		camera.aim(1000, 700);
		return camera.shownPitch;
	};
	return camera;
}

/** From south of somebody at 0, 0, who stands on the land. */
const CLOSE = { x: .5, z: .5, d: 30, p: 72, r: 0 };
const SHIP = [-30, 140, -20, 30, 150, 60], TOWER = [-8, LAND, 20, 8, LAND + 40, 44], HOUSE = [-6, LAND, -6, 6, LAND + 7, 6, true];

test('without anybody to follow it goes above all that is there, as ever', async () => {
	assert.equal(await (await over([])).rest(CLOSE), 72);
	assert.equal(await (await over([SHIP])).rest(CLOSE), 20);
	assert.ok(await (await over([TOWER])).rest(CLOSE) <= 40);
});

test('below a ship in the air it goes on looking at whom it follows', async () => {
	const camera = await over([SHIP]);
	assert.equal(await camera.rest(CLOSE, LAND), 72);
	assert.equal(await camera.rest({ ...CLOSE, d: 100, p: 86 }, LAND), 86);
	// Also from below a roof into the open and back
	assert.equal(await camera.rest({ ...CLOSE, z: 200 }, LAND), 72);
	assert.equal(await camera.rest(CLOSE, LAND), 72);
});

test('over a tower it still goes when that brings into sight whom it follows', async () => {
	const camera = await over([TOWER]), lean = await camera.rest(CLOSE, LAND);
	assert.ok(lean < 72, `${lean}`);
	assert.equal(camera.blocks.leftBehind([camera.eye[0], camera.eye[1] - 64, camera.eye[2]], [.5, LAND + 1.5, .5]), 0);
});

test('a roof above whom it follows is no reason to go up', async () => {
	// A tree behind them makes it higher there than the camera
	assert.equal(await (await over([HOUSE, [-6, LAND + 20, 24, 6, LAND + 24, 40]])).rest(CLOSE, LAND), 72);
});

test('it never goes higher for whom it follows than without them, and sees them whenever it did from there', async () => {
	let seed = 7;
	const random = most => (seed = seed * 48_271 % 2_147_483_647) % most;
	for (let i = 0; i < 25; i++) {
		const boxes = Array.from({ length: 6 }, () => {
			const x = random(100) - 50, y = LAND + (random(3) ? 0 : 10 + random(50)), z = random(100) - 50;
			return [x, y, z, x + 3 + random(20), y + 3 + random(40), z + 3 + random(20), random(2) === 0];
		}).filter(([a, b, c, d, , f]) => a > 2 || d < -2 || c > 2 || f < -2 || b > LAND + 3);
		const place = { ...CLOSE, d: 12 + random(90), p: 40 + random(46), r: random(360) }, camera = await over(boxes);
		const sees = () => camera.blocks.leftBehind([camera.eye[0], camera.eye[1] - 64, camera.eye[2]], [.5, LAND + 1.5, .5]) === 0;
		const above = await camera.rest(place), sawThem = sees(), followed = await camera.rest(place, LAND);
		assert.ok(followed >= above - .1 && followed <= place.p + .1, `${followed} is between ${above} and ${place.p}`);
		assert.ok(!sawThem || sees(), `round ${i}`);
	}
});

test('from far away it does not send for the same files again and again', async () => {
	// They stand in a yard with high walls, below a ship over all of the land, so whichever way it looks something hides them
	const yard = [[-24, LAND, -24, 24, LAND + 150, -20], [-24, LAND, 20, 24, LAND + 150, 24], [-24, LAND, -20, -20, LAND + 150, 20], [20, LAND, -20, 24, LAND + 150, 20]];
	const boxes = [...yard, [-900, LAND + 240, -900, 900, LAND + 250, 900]];
	for (const about of [{}, { cameraUnderRoofs: true }]) {
		for (const [d, p, r] of [[60, 86, 0], [299, 86, 45], [299, 60, 235]]) {
			const camera = await over(boxes, { about }), place = { x: .5, z: .5, d, p, r };
			await camera.rest(place, LAND);
			const { asked } = camera;
			await camera.rest(place, LAND);
			assert.ok(asked > 0);
			assert.equal(camera.asked, asked, `${d}, ${p}, ${r}`);
		}
	}
});

test('until it is known what stands there, it goes by heights', async () => {
	assert.equal(await (await over([SHIP], { isHere: false })).rest(CLOSE, LAND), 20);
});

test('who wants it can look under roofs, but not into the land', async () => {
	const about = { cameraUnderRoofs: true }, hill = [-100, LAND - 5, 10, 100, LAND + 12, 200];
	assert.equal(await (await over([SHIP], { about })).rest(CLOSE), 72);
	assert.equal(await (await over([[...TOWER, true]], { about })).rest(CLOSE), 72);
	const camera = await over([hill], { about }), lean = await camera.rest(CLOSE);
	assert.ok(lean < 72 && lean > 20, `${lean}`);
	assert.notEqual(camera.blocks.at(camera.eye[0], camera.eye[1] - 64, camera.eye[2]), HIDDEN);
	// The rooms of houses are small
	assert.equal(camera.reachable(1), 4);
	assert.equal((await over([])).reachable(1), 12);
	assert.equal((await over([], { about: { ...about, nearest: 20 } })).reachable(1), 20);
});

test('what visitors choose counts more than what the owner has set, as long as they can switch it', async () => {
	const lean = async about => (await over([SHIP], { about })).rest(CLOSE);
	assert.equal(await lean({}), 20);
	toggle(UNDER_ROOFS);
	assert.equal(isShown(UNDER_ROOFS), true);
	assert.equal(await lean({}), 72);
	assert.equal(await lean({ hide: ['layers'] }), 20);
	assert.equal(await lean({ layers: { ':under-roofs': { show: 'never' } } }), 20);
	settings.about = { cameraUnderRoofs: true };
	toggle(UNDER_ROOFS);
	assert.equal(await lean({ cameraUnderRoofs: true }), 20);
	assert.equal(await lean({ cameraUnderRoofs: true, layers: { ':under-roofs': { show: 'never' } } }), 72);
	kept.clear();
});
