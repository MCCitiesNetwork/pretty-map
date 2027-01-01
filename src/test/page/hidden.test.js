// What is left out because nobody sees it, and when it has to come back: the graphics chip is made up here, and answers as it is told.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { Hidden, NOT_DRAWN } from '../../main/resources/web/hidden.js';
import { ROUGH } from '../../main/resources/web/levels.js';

globalThis.requestAnimationFrame = () => 0;

/** A page with one piece of real blocks 100 blocks away, and the rough city below it. */
async function open({ standIn = true, faces = 5000 } = {}) {
	// What the chip sees of the boxes, whether anything is right before the camera, and how many pictures its answers are late
	const chip = { sees: false, isClose: false, late: 0, picture: 0, box: null }, drawn = [];
	let asking = null, isGreater = false;
	const known = {
		canvas: { width: 1000, height: 500 },
		createQuery: () => ({}),
		beginQuery: (_, query) => asking = query,
		drawArrays: () => Object.assign(asking, { answer: isGreater ? chip.isClose : chip.sees, at: chip.picture }),
		uniform4fv: (_, numbers) => chip.box ??= [...numbers.subarray(0, 8)],
		depthFunc: way => isGreater = way === 'GREATER',
		getQueryParameter: (query, what) => what === 'QUERY_RESULT' ? query.answer : chip.picture - query.at >= chip.late,
	};
	const gl = new Proxy(known, { get: (own, name) => own[name] ?? (/^[A-Z]/.test(name) ? name : () => ({})) });
	const stand = { level: ROUGH, x: 0, z: 0, solid: { count: 640 }, spans: new Int16Array(128).map((_, i) => i & 1 ? 95 : 44) };
	const piece = { level: 0, x: 1, z: 0, solid: { count: faces }, lowest: 50, height: 40 }, item = { piece, distance: 100, amount: 1, gone: null };
	const pieces = { changes: 0, find: () => standIn ? stand : null }, hidden = new Hidden(gl, pieces), camera = { eye: [-40, 70, 30], near: .5, far: 5000, zoom: 1, ball: null, matrix: [] };
	camera.westOf = x => x - camera.eye[0];
	/** Draws the next picture, with the camera so much farther. Returns what it shows. */
	const draw = (step = [0, 0, 0], more = []) => {
		chip.picture++;
		const isRough = hidden.hear();
		camera.eye = camera.eye.map((place, i) => place + step[i]);
		const items = hidden.replace([item, ...more], camera);
		hidden.ask([item], camera);
		drawn.push(item.isHidden);
		return { isRough, isLeftOut: item.isHidden, rough: items.find(each => each.squares)?.squares };
	};
	// Its program is made aside, after the first picture
	draw();
	await new Promise(done => setTimeout(done));
	drawn.length = 0;
	return { chip, item, stand, pieces, camera, draw, drawn };
}

test('what nobody sees is left out once the chip has said so, and only its own square of the rough city stands in', async () => {
	const { chip, draw } = await open();
	chip.late = 3;
	for (let i = 0; i < 3; i++) assert.equal(draw().isLeftOut, false, 'nothing is known yet');
	const { isLeftOut, rough } = draw();
	assert.equal(isLeftOut, true);
	assert.deepEqual([...rough].flatMap((foot, i) => foot === NOT_DRAWN ? [] : [[i, foot]]), [[1, 32]], 'its walls end below all land there, at a multiple of 16');
});

test('what comes into sight is drawn again, and the page hears that the last picture was rough', async () => {
	const { chip, draw } = await open();
	draw();
	assert.deepEqual([draw().isRough, draw().isLeftOut], [false, true]);
	chip.sees = true;
	draw();
	const { isRough, isLeftOut } = draw();
	assert.deepEqual([isRough, isLeftOut], [true, false]);
	assert.equal(draw().isRough, false, 'only once, or the page would never sleep');
});

test('an answer counts only for where the camera was', async () => {
	for (const step of [[9, 0, 0], [0, 9, 0], [0, 0, 9]]) {
		const { draw } = await open();
		draw();
		assert.equal(draw().isLeftOut, true);
		assert.equal(draw(step).isLeftOut, false, `after a jump by ${step}`);
	}
});

test('while the camera goes on evenly, late answers still count', async () => {
	const { chip, draw, drawn } = await open();
	chip.late = 3;
	for (let i = 0; i < 20; i++) draw([1, 0, 0]);
	assert.ok(drawn.slice(5).every(Boolean));
});

test('old answers are forgotten', async () => {
	const { chip, draw } = await open();
	draw();
	assert.equal(draw().isLeftOut, true);
	chip.late = Infinity;
	for (let i = 0; i < 20; i++) draw();
	assert.equal(draw().isLeftOut, false);
});

test('nothing is left out while a wall is right before the camera', async () => {
	const { chip, draw } = await open();
	chip.isClose = true;
	draw();
	assert.equal(draw().isLeftOut, false);
});

test('without the rough city, or while that itself shows, and for few faces everything is drawn', async () => {
	const bare = await open({ standIn: false }), small = await open({ faces: 100 }), fading = await open(), { draw, stand } = await open();
	fading.item.amount = .5;
	for (const page of [bare, small, fading]) {
		page.draw();
		assert.equal(page.draw().isLeftOut, false);
	}
	draw();
	assert.equal(draw([0, 0, 0], [{ piece: stand, distance: 0, amount: 1, gone: null }]).isLeftOut, false);
});

test('on a globe everything is drawn, also what was left out before', async () => {
	const { camera, draw } = await open();
	draw();
	assert.equal(draw().isLeftOut, true);
	camera.ball = {};
	assert.equal(draw().isLeftOut, false);
});

test('what changes is asked about anew', async () => {
	const { item, draw } = await open();
	draw();
	assert.equal(draw().isLeftOut, true);
	item.piece.solid = { count: 6000 };
	assert.equal(draw().isLeftOut, false);
});

test('when somebody builds, or something close by looks another way, answers from before do not count', async () => {
	const { pieces, draw } = await open(), wall = { piece: { level: 0, x: 0, z: 0, solid: null }, distance: 20, amount: .5, gone: null };
	draw();
	assert.equal(draw().isLeftOut, true);
	pieces.changes++;
	assert.deepEqual([draw().isLeftOut, draw().isLeftOut], [false, true]);
	assert.deepEqual([draw([0, 0, 0], [wall]).isLeftOut, draw().isLeftOut, draw().isLeftOut], [false, false, true]);
	wall.distance = 400;
	assert.equal(draw([0, 0, 0], [wall]).isLeftOut, true, 'far away it opens no view');
});

test('the box holds the piece and all that stands in for it, with its walls', async () => {
	const { chip, camera, draw } = await open(), [x, y, z] = camera.eye, ROOM = 2, WIDTH = 64;
	draw();
	const [west, low, north, , wide, high, long] = chip.box, holds = (from, size, first, last) => from <= first && from + size >= last;
	assert.ok(holds(west, wide, WIDTH - x - ROOM, 2 * WIDTH - x + ROOM));
	assert.ok(holds(north, long, -z - ROOM, WIDTH - z + ROOM));
	assert.ok(holds(low, high, 32 - y - ROOM, 95 - y + ROOM), 'the rough city is higher than the piece here, and its walls go further down');
});
