// Which pieces wear a picture. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';

Object.assign(globalThis, { matchMedia: () => ({ matches: false }), requestAnimationFrame: () => 0, document: { hidden: false, addEventListener() { } } });
const { Pictures } = await import('../../main/resources/web/pictures.js');
const city = { hasFile: () => true, address: (level, x, z) => `${level}/${x}_${z}?v=1`, firstAddress: () => undefined };
/** A piece of this level has 64 columns of 16 blocks. */
const LEVEL = 4, COLUMN = 16;

/** How many pictures such a piece in the window, and then one beside it, send for. */
function asked(blocksPerPixel) {
	const sent = [], camera = { lean: 0, blocksPerPixel };
	const chosen = [{ piece: { level: LEVEL, x: 0, z: 0 }, distance: 1, isRest: false }];
	new Pictures({}, city, message => sent.push(message)).wear(chosen, 16, 1, camera);
	const inWindow = sent.length;
	new Pictures({}, city, message => sent.push(message)).wearAhead([{ ...chosen[0], piece: { level: LEVEL, x: 1, z: 0 } }], 1, camera);
	return [inWindow, sent.length - inWindow];
}

test('land wears pictures while its columns are larger than a pixel, and none that nobody would see', () => {
	assert.deepEqual(asked(1), [1, 1]);
	assert.deepEqual(asked(COLUMN * .9), [1, 1]);
	assert.deepEqual(asked(COLUMN * 1.1), [0, 0]);
	assert.deepEqual(asked(COLUMN * 100), [0, 0]);
});
