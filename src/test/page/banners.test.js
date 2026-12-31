// The shape of the cloth of a banner. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { cornersOfCloth } from '../../main/resources/web/banners.js';

test('all sides of a cloth look outwards and show their part of the picture', () => {
	const all = cornersOfCloth(), near = (a, b, by, what) => assert.ok(Math.abs(a - b) < by, `${what}: ${a} is not ${b}`);
	assert.equal(all.length, 6 * 6 * 8);
	for (let i = 0; i < all.length; i += 24) {
		const [a, b, c] = [0, 8, 16].map(at => [...all.subarray(i + at, i + at + 3)]), normal = all.subarray(i + 3, i + 6);
		const [u, v] = [b, c].map(corner => corner.map((part, k) => part - a[k]));
		const cross = [0, 1, 2].map(k => u[(k + 1) % 3] * v[(k + 2) % 3] - u[(k + 2) % 3] * v[(k + 1) % 3]);
		assert.ok(cross.reduce((sum, part, k) => sum + part * normal[k], 0) > 0);
	}
	// As the model has them that the server draws below: x, y, z in blocks, and the dot of the picture there
	const wanted = {
		'-1,0,0': [[-.4167, -.8333, .0208, 1, 41], [-.4167, .8333, -.0208, 0, 1]],
		'1,0,0': [[.4167, -.8333, -.0208, 22, 41], [.4167, .8333, .0208, 21, 1]],
		'0,1,0': [[-.4167, .8333, -.0208, 1, 0], [.4167, .8333, .0208, 21, 1]],
		'0,-1,0': [[-.4167, -.8333, .0208, 21, 1], [.4167, -.8333, -.0208, 41, 0]],
		'0,0,1': [[.4167, -.8333, .0208, 21, 41], [-.4167, .8333, .0208, 1, 1]],
		'0,0,-1': [[-.4167, -.8333, -.0208, 42, 41], [.4167, .8333, -.0208, 22, 1]],
	};
	for (const [side, corners] of Object.entries(wanted)) {
		for (const [x, y, z, u, v] of corners) {
			const own = [];
			for (let i = 0; i < all.length; i += 8) if ([...all.subarray(i + 3, i + 6)].map(n => n + 0).join() === side) own.push(all.subarray(i, i + 8));
			const found = own.find(corner => Math.hypot(corner[0] - x, corner[1] - y, corner[2] - z) < .003);
			assert.ok(found, `${side} has a corner at ${x} ${y} ${z}`);
			near(found[6], u, .03, `${side} across`);
			near(found[7], v, .03, `${side} down`);
		}
	}
});
