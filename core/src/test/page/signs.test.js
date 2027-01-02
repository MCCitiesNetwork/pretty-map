// Which signs have a picture, and where it hangs. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { cornersOfSign, inPicture, nearest, placeOfSign, REACH, readSigns } from '../../main/resources/web/signs.js';

const near = (a, b, what) => a.forEach((part, i) => assert.ok(Math.abs(part - b[i]) < .002, `${what}: ${a} is not ${b}`));

/** As SeenSigns.java writes them: each sign is x, y, z, stand and light. */
function written(outside, signs, texts) {
	const bytes = new Uint8Array(16 + Math.ceil(signs.length * 6 / 4) * 4 + 5), piece = bytes.subarray(5), view = new DataView(bytes.buffer, 5);
	[outside, signs.length - outside].forEach((count, i) => view.setUint32(i * 4, count, true));
	view.setBigUint64(8, BigInt(texts), true);
	signs.forEach(([x, y, z, stand, light], i) => [x, z, y & 255, y >> 8, stand, light].forEach((part, column) => { piece[16 + column * signs.length + i] = part; }));
	return piece;
}

test('signs are read as the server writes them', () => {
	const texts = 2 ** 52 - 3, signs = readSigns(written(2, [[63, 300, 1, 37, 30], [0, 5, 62, 0, 6], [7, 256, 8, 16, 0]], texts));
	assert.equal(signs.count, 3);
	assert.equal(signs.outside, 2);
	assert.equal(signs.texts, texts);
	assert.deepEqual([...signs.x], [63, 0, 7]);
	assert.deepEqual([...signs.y], [300, 5, 256]);
	assert.deepEqual([...signs.z], [1, 62, 8]);
	assert.deepEqual([...signs.stand], [37, 0, 16]);
	assert.deepEqual([...signs.light], [30, 6, 0]);
});

test('text stands on its board', () => {
	// x, y, z, and where its east goes
	near(placeOfSign(0), [.5, 5 / 6, .5, 1, 0], 'on a post, looking south');
	near(placeOfSign(4), [.5, 5 / 6, .5, 0, 1], 'on a post, looking west');
	near(placeOfSign(16), [.5, .5208, .0625, 1, 0], 'on a wall, looking south');
	near(placeOfSign(17), [.9375, .5208, .5, 0, 1], 'on a wall, looking west');
	near(placeOfSign(18), [.5, .5208, .9375, -1, 0], 'on a wall, looking north');
	near(placeOfSign(19), [.0625, .5208, .5, 0, -1], 'on a wall, looking east');
	near(placeOfSign(20 + 18), [.5, .305, .5, -1.35, 0], 'hanging at a wall, in the middle of its block');
	near(placeOfSign(20 + 8), [.5, .305, .5, -1.35, 0], 'hanging below a block');
});

test('both sides can be read from outside', () => {
	const all = cornersOfSign();
	assert.equal(all.length, 2 * 6 * 8);
	for (let i = 0; i < all.length; i += 48) {
		const corners = Array.from({ length: 6 }, (_, k) => all.subarray(i + k * 8, i + k * 8 + 8)), way = corners[0][5];
		const [a, b, c] = corners, u = b.map((part, k) => part - a[k]), v = c.map((part, k) => part - a[k]);
		assert.ok((u[0] * v[1] - u[1] * v[0]) * way > 0, 'turned outwards');
		for (const corner of corners) {
			// The left of the picture is on the left of whoever looks at it, and its top is on top
			assert.equal(corner[6] === 0, corner[0] * way < 0);
			assert.equal(corner[7] === (way > 0 ? 0 : 48), corner[1] > 0);
			assert.ok(corner[2] * way > 0);
		}
	}
});

test('only the nearest have a picture, and rooms only once they are seen', () => {
	const signs = readSigns(written(40, Array.from({ length: 50 }, (_, i) => [i, 70, 3, 0, 6]), 100));
	const part = { x: -2, z: 1, areRoomsSeen: false, signs, folder: 'data/' }, eye = [-128, 71, 67];
	const all = nearest([part], eye, 7);
	assert.equal(all.length, 40);
	near(all[0].at, [-127.5, 70 + 5 / 6, 67.5], 'its place in the world');
	assert.equal(all[0].name, 'data/signs/-2_1,0.gz?v=107#0');
	assert.equal(all[33].name, 'data/signs/-2_1,1.gz?v=107#1');
	assert.equal(nearest([{ ...part, areRoomsSeen: true }], [-130, 71, 67], 7).length, 49, `not those much more than ${REACH} blocks away`);
	assert.deepEqual(nearest([part], [-128 + 39.4, 71, 67], 7, undefined, 3).map(sign => sign.name.split('#')[1]), ['7', '6', '5']);
	assert.equal(nearest([{ ...part, signs: { ...signs, texts: 2 ** 52 - 1 } }], eye, 7)[0].name.split('v=')[1], '6#0', 'as a number that browsers know exactly');
	assert.equal(nearest([part], [-128, 71 + REACH + 5, 67], 7).length, 0);
});

test('signs in the picture come before those behind the eye', () => {
	const signs = readSigns(written(50, Array.from({ length: 50 }, (_, i) => [i, 70, 3, 0, 6]), 100));
	const part = { x: 0, z: 0, areRoomsSeen: false, signs, folder: '' }, eye = [20, 71, 3];
	const numbers = nearest([part], eye, 7, east => east > 0, 32).map(({ at }) => Math.floor(at[0]));
	assert.deepEqual(numbers.slice(0, 3), [20, 21, 22]);
	assert.deepEqual(numbers.slice(29), [49, 19, 18]);
	// It looks north, and sees as far to each side as ahead
	const isSeen = inPicture([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, -1, -1, 0, 0, -.1, 0]);
	assert.ok(isSeen(0, 0, -5) && isSeen(5, -5, -5) && isSeen(6, 0, -5));
	assert.ok(!isSeen(0, 0, 5) && !isSeen(10, 0, -5) && !isSeen(0, 10, -5));
});
