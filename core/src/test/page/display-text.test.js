// Where texts of displays hang, and which have a picture. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { isFront, MOST, nearest, REACH, readTexts, sheetOf } from '../../main/resources/web/display-text.js';

const PLAIN = [1, 0, 0, 0, 1, 0, 0, 0, 1];
const near = (a, b, what) => a.forEach((part, i) => assert.ok(Math.abs(part - b[i]) < 1e-6, `${what}: ${a} is not ${b}`));
const radians = degrees => degrees * Math.PI / 180;

/** As camera.js has it: `lean` is 0 from straight above and 90 along the ground. */
function cameraAt(lean, turned) {
	const pitch = radians(lean), turn = radians(turned);
	return { back: [-Math.sin(pitch) * Math.sin(turn), Math.cos(pitch), Math.sin(pitch) * Math.cos(turn)], right: [Math.cos(turn), 0, Math.sin(turn)] };
}

/** 40 dots wide without its edge, and two lines high. */
const look = more => ({ wide: 42, high: 21, turns: 0, yaw: 0, pitch: 0, move: [0, 0, 0], ...more });

test('a text stands above its place, and its middle in the middle', () => {
	const { from, across, up } = sheetOf(look(), PLAIN, cameraAt(45, 0));
	near(from, [-.5, -.025, 0], 'its lower left corner');
	near(across, [42 * .025, 0, 0], 'to the right');
	near(up, [0, 21 * .025, 0], 'up');
	const larger = sheetOf(look({ move: [1, 2, 3] }), [0, 0, -2, 0, 3, 0, 1, 0, 0], cameraAt(45, 0));
	near(larger.from, [1, 2 - .075, 3 + 1], 'turned to the east, larger and moved');
	near(larger.across, [0, 0, -2 * 42 * .025], 'to the right');
});

test('one that turns looks at whoever looks at it', () => {
	for (const [lean, turned] of [[0, 0], [60, 0], [60, 130], [89, -45], [0, 77]]) {
		const camera = cameraAt(lean, turned), { from, across, up } = sheetOf(look({ turns: 3, move: [0, 1, 0] }), PLAIN, camera);
		near(across.map(part => part / 42 / .025), camera.right, 'as wide as the window goes');
		assert.ok(isFront(camera.back.map((part, i) => part * -9 + from[i]), across, up), 'its front');
		// Moved up means up in the window
		near([0, 1, 2].map(i => from[i] + across[i] * 20 / 42 + up[i] / 21), [0, 1, 2].map(i => across[i] * 0 + up[i] / 21 / .025), 'where it is');
	}
});

test('one that turns around the way up stays upright', () => {
	const { across, up } = sheetOf(look({ turns: 1 }), PLAIN, cameraAt(20, 90));
	near(across.map(part => part / 42 / .025), [0, 0, 1], 'from the west');
	near(up, [0, 21 * .025, 0], 'upright');
	// Leaning back by its own angle: a positive one looks down
	const leaning = sheetOf(look({ turns: 1, pitch: 30 }), PLAIN, cameraAt(20, 0));
	near(leaning.up.map(part => part / 21 / .025), [0, Math.cos(radians(30)), Math.sin(radians(30))], 'its top comes nearer');
});

test('one that turns up and down keeps its side', () => {
	const above = sheetOf(look({ turns: 2, yaw: 90 }), PLAIN, cameraAt(0, 0));
	near(above.across.map(part => part / 42 / .025), [0, 0, 1], 'looks west');
	near(above.up.map(part => part / 21 / .025), [1, 0, 0], 'lies flat for whoever is above');
	near(sheetOf(look({ turns: 2, yaw: 90 }), PLAIN, cameraAt(90, 0)).up, [0, 21 * .025, 0], 'stands for whoever is on the ground');
});

test('texts show from the front alone', () => {
	const { across, up } = sheetOf(look(), PLAIN, cameraAt(45, 0));
	assert.ok(isFront([0, 0, -5], across, up), 'from the south');
	assert.ok(!isFront([0, 0, 5], across, up), 'from the north');
});

test('pictures are read as the server writes them', () => {
	const bytes = new Uint8Array(3 + 32 + 2 * 3 * 4 + 32), file = bytes.subarray(3), view = new DataView(bytes.buffer, 3);
	[2, 3, 1].forEach((number, i) => view.setInt32(i * 4, number, true));
	[90, -30, 1, 2, 3].forEach((number, i) => view.setFloat32(12 + i * 4, number, true));
	file[32] = 7;
	view.setInt32(56 + 8, 2, true);
	const [first, second] = readTexts(file);
	assert.deepEqual([first.wide, first.high, first.turns, first.yaw, first.pitch, first.move], [2, 3, 1, 90, -30, [1, 2, 3]]);
	assert.equal(first.dots.length, 24);
	assert.equal(first.dots[0], 7);
	assert.deepEqual([second.wide, second.turns, second.dots.length], [0, 2, 0]);
});

test('the largest have a picture first, and what nobody can read has none', () => {
	const numbers = [], add = (x, size) => numbers.push(x, 70, 0, size, 0, 0, 0, size, 0, 0, 0, size, 0, 1);
	add(10, 1);
	add(30, 4);
	add(63, .5);
	add(5, 1);
	const part = { x: 1, z: 0, folder: 'data/', numbers: new Float32Array(numbers), end: 14 * 3, amount: 1, own: [0, 14, 28, 42].map((at, i) => ({ at, name: i + 5 })) };
	const all = nearest([part], [64, 70, 0]);
	assert.deepEqual(all.map(one => one.name), ['data/texts/1_0,6', 'data/texts/1_0,5'], 'the last one is in a room that nobody sees');
	assert.equal(all[0].reach, 4 * REACH);
	near(all[0].place, [94, 70, 0], 'its place in the world');
	const many = { ...part, own: Array.from({ length: 500 }, () => ({ at: 0, name: 1 })) };
	assert.equal(nearest([many], [64, 70, 0]).length, MOST);
	// From straight above the camera is 900 blocks away and shows what one sees from 20
	assert.equal(nearest([part], [94, 970, 0]).length, 0);
	const above = nearest([part], [94, 970, 0], 900 / 20);
	assert.equal(above.length, 3, 'all are near enough from above, however far away the camera is');
	assert.equal(above[0].reach, 4 * REACH * 45);
});
