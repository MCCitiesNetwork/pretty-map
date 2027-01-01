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
