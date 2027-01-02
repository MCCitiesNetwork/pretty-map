// How high land is, from the two heights the page knows of each spot. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { BOTTOM, GROUND } from '../../main/resources/web/heights.js';
import { placeAt } from '../../main/resources/web/land.js';
import { insideLandOf, smoothLandOf, steepLandOf } from '../../main/resources/web/marker-ground.js';

const NONE = -500;

/** Heights from what lies at each spot of 8 x 8 blocks: [ground, roofs]. */
function world(spotAt) {
	const at = (x, z, which) => spotAt(Math.floor(x / 8), Math.floor(z / 8))[which === GROUND ? 0 : 1];
	return { at, atLeast: at };
}

test('a house is no land', () => {
	const land = steepLandOf(world((x, z) => [64, x === 3 && z === 3 ? 100 : 64]));
	assert.equal(land(25, 25), 64);
	assert.equal(land(0, 0), 64);
});

test('on a slope land is higher than the lowest place around', () => {
	for (const rise of [4, 8]) assert.equal(steepLandOf(world(x => [60 + rise * x, 60 + rise * (x + 1)]))(0, 0), 60 + rise);
});

test('land is never below the ground or above the roofs', () => {
	let seed = 5;
	const random = most => (seed = seed * 48_271 % 2_147_483_647) % most, spots = new Map();
	const heights = world((x, z) => {
		const name = `${x},${z}`;
		if (!spots.has(name)) spots.set(name, [40 + random(30), 0].map((v, i, all) => i ? all[0] + random(40) : v));
		return spots.get(name);
	});
	const land = steepLandOf(heights);
	for (let i = 0; i < 300; i++) {
		const x = random(400) - 200, z = random(400) - 200;
		const [ground, roofs] = [heights.at(x, z, GROUND), heights.at(x, z, 1 - GROUND)];
		assert.ok(land(x, z) >= ground && land(x, z) <= roofs, `${x}, ${z}: ${land(x, z)} in ${ground} to ${roofs}`);
	}
});

test('the short way to tell what is inside land agrees with the land itself', () => {
	let seed = 9;
	const random = most => (seed = seed * 48_271 % 2_147_483_647) % most, spots = new Map();
	// Hills, houses, holes with nothing, and the edge of the map, where only roofs are known
	const heights = world((x, z) => {
		const name = `${x},${z}`;
		if (!spots.has(name)) {
			const ground = 40 + random(30), kind = random(12);
			spots.set(name, kind === 0 ? [BOTTOM, BOTTOM] : kind === 1 ? [BOTTOM, ground] : [ground, ground + random(40)]);
		}
		return spots.get(name);
	});
	const land = smoothLandOf(heights, NONE), isInside = insideLandOf(heights, NONE);
	let inside = 0;
	for (let i = 0; i < 4000; i++) {
		const x = random(4000) / 10 - 200, z = random(4000) / 10 - 200, height = random(180) - 60;
		assert.equal(isInside(x, height, z), height < land(x, z), `${x}, ${height}, ${z}: land at ${land(x, z)}`);
		inside += isInside(x, height, z);
	}
	assert.ok(inside > 400 && inside < 3600, `${inside} of 4000 inside`);
});

test('under a point of the window is the land that the eye meets first, and under a roof whatever really stands there', () => {
	const look = (eye, landAt, roofs, met) => {
		// At 10, 0 it meets the plane that the camera looks at
		globalThis.view = { about: { middle: [0, 0], kind: 'land', sea: 62 }, cam: { y: 66, nearest: x => x, blocks: { firstOn: () => met } },
			eye: () => eye.map((v, i) => i === 1 ? v - BOTTOM : v), ground: () => [10, 0], heightAt: (x, z, which) => which === GROUND ? landAt(x) : roofs };
		return placeAt(0, 0).map(Math.round);
	};
	assert.deepEqual(look([-20, 96, 0], () => 66, 66), [10, 0]);
	assert.deepEqual(look([-20, 96, 0], x => x > -5 ? 76 : 66, 76, [3, 66, 0]), [0, 0]);
	assert.deepEqual(look([5, 71, 0], () => 90, 95, [8, 66, 1]), [8, 1]);
	assert.deepEqual(look([-20, 96, 0], () => 66, 200, undefined), [10, 0], 'until that is known');
});
