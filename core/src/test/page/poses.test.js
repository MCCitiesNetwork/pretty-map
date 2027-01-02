// How players of the module `players` hold themselves. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

const MODULE = new URL('../../../../platforms/paper/modules/players/src/main/', import.meta.url);
const { DOING, headOf, MIDDLE, poseOf, topOf, towards } = await import(new URL('resources/page/players/poses.js', MODULE));
const STILL = [0, 0, 0], HIP = 12;
const near = (is, wanted, off = .01) => is.forEach((value, i) => assert.ok(Math.abs(value - wanted[i]) < off, `${is} is not ${wanted}`));

/** Where the shader puts a point of the body, or of a leg that hangs from the hip. */
const placed = ({ lean, lower, ahead }, y, z = 0) => {
	const up = y - MIDDLE;
	return [up * Math.cos(lean) - z * Math.sin(lean) + MIDDLE - lower, up * Math.sin(lean) + z * Math.cos(lean) + ahead];
};
const footOf = pose => placed(pose, HIP - HIP * Math.cos(pose.legs), -HIP * -Math.sin(-pose.legs));

test('the numbers are those of the server', () => {
	const java = readFileSync(new URL('java/com/minecraftcitiesnetwork/prettymap/players/Doing.java', MODULE), 'utf8');
	const names = java.slice(java.indexOf('enum Doing {'), java.indexOf(';', java.indexOf('enum Doing {'))).replace(/\/\*\*.*?\*\//gs, '').match(/[A-Z_]+(?=[,\s]|$)/g);
	assert.deepEqual(names.map(name => name.replace('ON_FOOT', 'FOOT')), Object.keys(DOING));
	assert.deepEqual(Object.values(DOING), names.map((_, i) => i));
});

test('who sneaks stoops with both feet below the hips', () => {
	const pose = poseOf(DOING.SNEAKING, 0, STILL), [up, ahead] = footOf(pose), [, hip] = placed(pose, HIP);
	assert.ok(up > -3 && up < 0, `feet at ${up}`);
	near([ahead], [hip]);
	assert.ok(topOf(pose) < topOf(poseOf(DOING.FOOT, 0, STILL)) - 2);
	assert.ok(headOf(pose, 0)[2] > 5);
});

test('who swims lies flat, and points to where they go', () => {
	const at = way => headOf(poseOf(DOING.SWIMMING, 2, way), 0);
	near(at([0, 0, 1]), [0, 5, 14]);
	assert.ok(at([0, -1, 1])[1] < 5 && at([0, 1, 1])[1] > 5);
	near(headOf(poseOf(DOING.SWIMMING, 0, STILL), 0), [0, 5, 14]);
});

test('who sleeps has the head where the bed is, and the feet where they look', () => {
	const pose = poseOf(DOING.SLEEPING, 0, STILL);
	near(headOf(pose, 0), [0, 0, -2]);
	assert.ok(placed(pose, 0)[1] > 25);
});

test('one pose turns into any other, and is that at last', () => {
	const all = Object.values(DOING).map(doing => poseOf(doing, 5, [0, 0, 1]));
	for (const from of all) {
		for (const wanted of all) {
			let pose = from;
			for (let i = 0; i < 200 && pose !== wanted; i++) pose = towards(pose, wanted, 16);
			assert.equal(pose, wanted);
			assert.ok(Object.values(pose).every(Number.isFinite));
		}
	}
});

test('what a newer server says is somebody who stands', () => {
	assert.equal(poseOf(99, 0, STILL), poseOf(DOING.FOOT, 0, STILL));
});
