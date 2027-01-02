// What the graphics chip gets for heads, banners and signs: where each stands, which picture it has, and how much of it shows.
import assert from 'node:assert/strict';
import { test } from 'node:test';

Object.assign(globalThis, { workers: [{ files: 0, postMessage() {} }], requestAnimationFrame: () => 0 });
const { take } = await import('../../main/resources/web/aside.js');
const { makeOwnLooks } = await import('../../main/resources/web/own-looks.js');
const { makeSigns, placeOfSign } = await import('../../main/resources/web/signs.js');

/** What was handed over last of where things stand. */
let handed;
const known = { getExtension: () => null, getProgramParameter: (_, what) => what === 'LINK_STATUS',
	bufferData: (_, data, use) => { if (use === 'DYNAMIC_DRAW') handed = [...data]; } };
const gl = new Proxy(known, { get: (own, name) => own[name] ?? (/^[A-Z]/.test(name) ? name : () => ({})) });

test('each one stands at its place with its own picture, as much as its piece shows', async () => {
	const looks = await makeOwnLooks(gl, { corners: new Float32Array(6 * 8), wide: 8, high: 8, across: 4, down: 4,
		bring: async names => ({ pictures: names.map(() => new Uint8Array(256)), all: [] }) });
	// As props.js has them: place 3, which way its east goes at 3 and 5, and the light at 13
	const numbers = Float32Array.from({ length: 48 }, (_, i) => i / 64), at = [0, 16, 32];
	const parts = [{ id: 'a', x: 2, z: 3, amount: .25, end: 32, numbers, own: [{ at: 0, name: 11 }, { at: 16, name: 12 }, { at: 32, name: 13 }] },
		{ id: 'b', x: -1, z: 0, amount: .75, end: 48, numbers, own: [{ at: 32, name: 12 }] }];
	const draw = () => looks.draw(parts, { eye: [0, 0, 0] }, () => ({ at: {} }), [64, 128]);
	assert.equal(draw(), 0, 'no picture is here');
	await new Promise(done => setTimeout(done, 5));
	assert.equal(draw(), 3, 'the third is beyond the end');
	const stand = (from, x, z, slot, amount) => [from / 64 + x * 64 - 64, (from + 1) / 64, (from + 2) / 64 + z * 64 - 128, (from + 13) / 64, (from + 3) / 64, (from + 5) / 64, slot, amount];
	assert.deepEqual(handed, [...stand(at[0], 2, 3, 0, .25), ...stand(at[1], 2, 3, 1, .25), ...stand(at[2], -1, 0, 1, .75)]);
});

test('a sign stands where the server says, turned and lit as it is', async () => {
	const [X, Y, Z, WALL_TO_WEST, LIGHT] = [5, 70, 9, 17, 23], sent = [];
	workers[0].postMessage = message => sent.push(message);
	// As SeenSigns.java writes a single one
	const signs = Uint8Array.from([1, 0, 0, 0, 0, 0, 0, 0, 7, 0, 0, 0, 0, 0, 0, 0, X, Z, Y, 0, WALL_TO_WEST, LIGHT]);
	const identity = Float32Array.from({ length: 16 }, (_, i) => i % 5 ? 0 : 1);
	const camera = { eye: [0, Y, 0], matrix: identity, back: [0, 0, 1], right: [1, 0, 0] }, parts = [{ id: 'a', x: 0, z: 0, areRoomsSeen: false, signs, folder: '' }];
	const drawn = await makeSigns(gl), draw = () => drawn.draw(parts, camera, () => ({ at: {} }), [0, 0], 1);
	draw();
	take({ file: sent[0].file, bytes: new Uint8Array(1e6) });
	await new Promise(done => setTimeout(done, 5));
	draw();
	const [x, y, z, east, south] = placeOfSign(WALL_TO_WEST);
	assert.deepEqual(handed, [...Float32Array.from([X + x, Y + y, Z + z, LIGHT, east, south, 0, 1])]);
});

test('signs are looked for again only when others may have a picture', async () => {
	workers[0].postMessage = () => {};
	// So many in a square of 20 x 20 blocks, as SeenSigns.java writes them
	const piece = count => Uint8Array.from([count & 255, count >> 8, 0, 0, 0, 0, 0, 0, 7, 0, 0, 0, 0, 0, 0, 0, ...[i => i % 20, i => Math.floor(i / 20), () => 70, () => 0, () => 16, () => 6]
		.flatMap(part => Array.from({ length: count }, (_, i) => part(i)))]);
	for (const [count, steps] of [[100, [0, 0, 0, 1]], [400, [0, 1, 1, 1]]]) {
		const drawn = await makeSigns(gl), parts = [{ id: count, x: 0, z: 0, areRoomsSeen: false, signs: piece(count), folder: '' }];
		const look = (x, back = [0, 0, 1]) => {
			handed = null;
			const matrix = Float32Array.from({ length: 16 }, (_, i) => i % 5 ? 0 : 1);
			drawn.draw(parts, { eye: [x, 70, 0], matrix, back, right: [1, 0, 0] }, () => ({ at: {} }), [0, 0], 1);
			return handed ? 1 : 0;
		};
		assert.equal(look(0), 1);
		assert.deepEqual([look(.2), look(2), look(2, [1, 0, 0]), look(6, [1, 0, 0])], steps, `${count} signs`);
		parts.push({ ...parts[0], id: `${count} more`, x: 1 });
		assert.equal(look(6, [1, 0, 0]), 1, 'another piece came');
	}
});

/** Draws pictures with these numbers, all in one piece, and says which of them stand on the sheet. */
function looksOf(bring) {
	const names = new Map(), numbers = new Float32Array(16 * 8);
	return makeOwnLooks(gl, { corners: new Float32Array(6 * 8), wide: 8, high: 8, across: 2, down: 1, bring: async wanted => {
		const there = await bring(wanted);
		return { pictures: wanted.map(name => there.includes(name) ? new Uint8Array(256) : null), all: [] };
	} }).then(looks => ({ looks, draw: list => {
		const id = list.join();
		names.set(id, list.map((name, i) => ({ at: i * 16, name })));
		return looks.draw([{ id, x: 0, z: 0, amount: 1, end: numbers.length, numbers, own: names.get(id) }], { eye: [0, 0, 0] }, () => ({ at: {} }), [0, 0]);
	} }));
}
const soon = () => new Promise(done => setTimeout(done, 5));

test('a picture that is not there yet comes once the server has it, though nobody has moved', async () => {
	const asked = [], there = [1];
	const { looks, draw } = await looksOf(async names => { asked.push(names.join()); return there; });
	draw([1, 2]);
	await soon();
	for (let i = 0; i < 5; i++) assert.equal(draw([1, 2]), 1);
	assert.deepEqual(asked, ['1,2'], 'nobody asks for the second again');
	there.push(2);
	looks.hear([2]);
	draw([1, 2]);
	await soon();
	assert.equal(draw([1, 2]), 2);
	assert.deepEqual(asked, ['1,2', '2']);
});

test('what was heard of while it was on its way is asked for again', async () => {
	let isFirst = true;
	const { looks, draw } = await looksOf(async () => { await soon(); const is = isFirst; isFirst = false; return is ? [] : [7]; });
	draw([7]);
	looks.hear([7]);
	await soon(); await soon();
	draw([7]);
	await soon(); await soon();
	assert.equal(draw([7]), 1);
});

test('a picture that failed to come is asked for again after a while, though nobody has moved', async context => {
	context.mock.method(console, 'warn', () => 0);
	let asked = 0;
	const { draw } = await looksOf(async () => { if (!asked++) throw new Error('gone'); return [3]; });
	draw([3]);
	await soon();
	draw([3]);
	assert.equal(asked, 1, 'not at once');
	const now = Date.now();
	context.mock.method(Date, 'now', () => now + 60_000);
	draw([3]);
	await soon();
	assert.equal(draw([3]), 1);
	assert.equal(asked, 2);
});

test('pictures without room come once others are no longer in the picture', async () => {
	const { draw } = await looksOf(async names => names);
	draw([1, 2, 3]);
	await soon();
	for (let i = 0; i < 3; i++) assert.equal(draw([1, 2, 3]), 2, 'there is room for two');
	draw([2, 3]);
	await soon();
	assert.equal(draw([2, 3]), 2);
});
