// What stands near the camera. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { AIR, Blocks, HIDDEN } from '../../main/resources/web/blocks.js';

const WIDE = 66, GROUND = 64, STONE = 5, LEAVES = 7, GLASS_ROOM = 65534;

/** A piece in which every column has these runs, from the bottom of the world on: how many of what. But those of `other` where `isOther`. */
function pieceOf(runs, other = runs, isOther = () => false) {
	const counts = [], kinds = [], lengths = [];
	for (let i = 0; i < WIDE * WIDE; i++) {
		const column = isOther(i % WIDE - 1, (i / WIDE | 0) - 1) ? other : runs;
		counts.push(column.length);
		for (const [length, kind] of column) lengths.push(length) && kinds.push(kind);
	}
	return { lowest: 0, height: runs.reduce((sum, [length]) => sum + length, 0), counts, kinds, lengths };
}

/** Land up to 64, with this on it: how many of what. */
const above = (...runs) => [[GROUND + 63, HIDDEN], [1, STONE], ...runs, [200 - runs.reduce((sum, [length]) => sum + length, 0), AIR]];

async function withPieces(...pieces) {
	const blocks = new Blocks(async () => pieces.length === 1 ? Array(4).fill(pieces[0]) : pieces, () => { });
	for (const at of [[0, 0], [-1, 0], [0, -1], [-1, -1]]) blocks.at(at[0], GROUND, at[1]);
	await new Promise(done => setImmediate(done));
	return blocks;
}

test('it knows what stands at each place', async () => {
	const blocks = await withPieces(pieceOf(above(), above([2, AIR], [1, LEAVES]), (x, z) => x === 3 && z === 5), pieceOf(above()), null, pieceOf(above()));
	assert.deepEqual([62, 63, 64, 66, 67, 5000].map(y => blocks.at(3.5, y, 5.5)), [HIDDEN, STONE, AIR, LEAVES, AIR, AIR]);
	assert.equal(blocks.at(4, 66, 5), AIR);
	// The next file to the west and north has the same pieces
	assert.equal(blocks.at(3 - 128, 66, 5 - 128), LEAVES);
	assert.equal(blocks.at(3, 66, 70), null);
	assert.equal(blocks.at(3, -100, 5), HIDDEN);
});

test('a line ends at the first block on its way', async () => {
	const blocks = await withPieces(pieceOf(above(), above([10, LEAVES]), x => x === 20));
	assert.equal(blocks.leftBehind([40.5, 66, 8.5], [10.5, 66, 8.5]), 10);
	assert.equal(blocks.leftBehind([40.5, 100, 8.5], [10.5, 66, 8.5]), 0);
	// Glass has air behind it that is no block either
	const room = await withPieces(pieceOf(above([10, GLASS_ROOM])));
	assert.equal(room.leftBehind([40.5, 66, 8.5], [10.5, 66, 8.5]), 0);
});

test('from inside a wall it looks into the room, and finds what is behind that', async () => {
	const blocks = await withPieces(pieceOf(above(), above([10, STONE]), x => x === 10 || x === 30));
	assert.deepEqual(blocks.firstOn([10.5, 66, 8.5], [2, 0, 0]).map(Math.floor), [30, 66, 8]);
	assert.deepEqual(blocks.firstOn([20.5, 74, 8.5], [0, -1, 0]).map(Math.floor), [20, 63, 8]);
	assert.equal(blocks.firstOn([20.5, 74, 8.5], [0, 1, 0]), null);
});

test('the ground in a house is its floor, and not a cave below it, a table on it or a ship above it', async () => {
	const floor = async (runs, other, isOther, near = GROUND - 4) => (await withPieces(pieceOf(runs, other, isOther))).floorAt(8.5, 8.5, near);
	const house = [[4, AIR], [1, STONE]], cave = [[40, HIDDEN], [1, STONE], [5, AIR], [1, STONE], [GROUND + 16, HIDDEN], [1, STONE], [136, AIR]];
	assert.equal(await floor(above()), GROUND);
	assert.equal(await floor(above(...house)), GROUND);
	assert.equal(await floor(above([1, STONE], [3, AIR], [1, STONE]), above(...house), x => x !== 8), GROUND, 'a table');
	assert.equal(await floor(above(...house), above([5, STONE]), x => x === 8), GROUND, 'a wall');
	assert.equal(await floor(above([60, AIR], [9, STONE]), undefined, undefined, 90), GROUND, 'a ship');
	assert.equal(await floor(cave, undefined, undefined, 41 - 64), GROUND, 'a cave');
});

test('what somebody builds replaces what was there, and an older answer that comes late does not count', async () => {
	const answers = [], blocks = new Blocks(() => new Promise(done => answers.push(done)), () => news++);
	let news = 0;
	const come = async (i, runs) => {
		answers[i](Array(4).fill(pieceOf(runs)));
		await new Promise(done => setImmediate(done));
	};
	assert.equal(blocks.at(1, 65, 1), undefined);
	await come(0, above());
	assert.equal(blocks.at(1, 65, 1), AIR);
	blocks.renew([[0, 0], [7, 7]]);
	blocks.renew([[0, 0]]);
	assert.equal(answers.length, 3, 'nobody asked for the other file');
	assert.equal(blocks.at(1, 65, 1), AIR, 'until the new one is here');
	await come(2, above([3, STONE]));
	await come(1, above([3, LEAVES]));
	assert.equal(blocks.at(1, 65, 1), STONE);
	assert.equal(news, 2);
	blocks.clear();
	assert.equal(blocks.at(1, 65, 1), undefined);
});

test('a file that did not come is asked for again', async context => {
	context.mock.timers.enable({ apis: ['setTimeout'] });
	let asked = 0;
	const blocks = new Blocks(async () => {
		if (asked++ === 0) throw new Error('lost');
		return Array(4).fill(pieceOf(above()));
	}, () => { });
	assert.equal(blocks.at(1, 65, 1), undefined);
	await new Promise(done => setImmediate(done));
	context.mock.timers.tick(5000);
	await new Promise(done => setImmediate(done));
	assert.equal(blocks.at(1, 65, 1), AIR);
	assert.equal(asked, 2);
});
