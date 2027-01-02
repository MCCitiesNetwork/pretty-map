// What the page knows of heights, and how it keeps up while land is drawn. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { BOTTOM, BYTES, GROUND, Heights, namesFor, ROOFS } from '../../main/resources/web/heights.js';

/** Two places wide and long, around the middle of the world. */
const WORLD = { size: 128, west: -512, north: -512 };
const PLACE = 64;

/** A server whose heights a test can change. All of it is `ground` high at first. */
function server(ground = 40) {
	const places = new Map(['-1_-1', '0_-1', '-1_0', '0_0'].map(name => [name, new Uint8Array(BYTES).fill(ground)]));
	const asked = [];
	return {
		places, asked,
		load: async names => {
			asked.push(names);
			const all = new Uint8Array(names.length * BYTES);
			names.forEach((name, i) => all.set(places.get(name), i * BYTES));
			return all;
		},
	};
}

const open = ({ load }, rough = new Uint8Array(16 * 16 * 2).fill(40)) => new Heights(WORLD, rough, load, () => {});
const until = () => new Promise(resolve => setTimeout(resolve, 5));

test('the camera first needs where it looks and where it stands', () => {
	assert.deepEqual(namesFor(WORLD, [10, 10, 100]), ['0_0']);
	assert.deepEqual(namesFor(WORLD, [10, 10, 300, 60, 180]), ['0_0', '0_-1']);
	assert.deepEqual(namesFor(WORLD, [99_999, -99_999, 1]), ['0_-1'], 'never beside the world');
});

test('a height is null until it is here, and never too high meanwhile', async () => {
	const from = server(), heights = open(from);
	assert.equal(heights.at(3, 3, ROOFS), null);
	assert.equal(heights.atLeast(3, 3, ROOFS), 80 + BOTTOM);
	await until();
	assert.equal(heights.at(3, 3, ROOFS), 80 + BOTTOM);
	assert.deepEqual(from.asked, [['0_0']], 'asked for once');
});

test('single changes count at once, with and without exact heights', async () => {
	const heights = open(server());
	heights.at(0, 0, ROOFS);
	await until();
	// The first spot of place 0_0 lies in the middle of the list, the first of all in a place that is not here
	heights.change([64 * 128 + 64, 90, 0, 70]);
	assert.equal(heights.at(0, 0, ROOFS), 180 + BOTTOM);
	assert.equal(heights.highestIn(0, 0, 64), 180);
	assert.equal(heights.highestIn(-512, -512, 64), 140);
	heights.change([64 * 128 + 64, 40]);
	assert.equal(heights.highestIn(0, 0, 64), 80, 'lower again, as all of the place is known');
});

test('new land loads only the places that are different', async () => {
	const from = server(), heights = open(from);
	heights.at(0, 0, ROOFS);
	await until();
	from.asked.length = 0;
	from.places.get('0_0')[0] = 100;
	from.places.get('-1_-1')[PLACE * PLACE] = 10;
	await heights.renew(['0_0', '-1_-1']);
	assert.deepEqual(from.asked, [['0_0', '-1_-1']]);
	assert.equal(heights.at(0, 0, ROOFS), 200 + BOTTOM);
	assert.equal(heights.highestIn(0, 0, 64), 200);
	assert.equal(heights.lowestIn(-512, -512, 64), 20, 'rough heights also where nobody needs exact ones');
	assert.deepEqual(heights.names, ['0_0'], 'and those are not kept');
});

test('a place that is on its way ends up with the newest heights', async () => {
	const from = server(), answers = [];
	const heights = new Heights(WORLD, new Uint8Array(512).fill(40), names => new Promise(resolve => {
		from.load(names).then(all => answers.push(() => resolve(all)));
	}), () => {});
	heights.at(0, 0, ROOFS);
	await until();
	from.places.get('0_0')[0] = 100;
	const done = heights.renew(['0_0']);
	await until();
	// The newer answer comes first
	answers.pop()();
	await until();
	answers.pop()();
	await done;
	assert.equal(heights.at(0, 0, ROOFS), 200 + BOTTOM);
});

test('whoever waits hears once all heights are here', async () => {
	const heights = open(server());
	let calls = 0;
	assert.equal(heights.when([[0, 0], [-1, -1]], () => calls++), false);
	assert.equal(calls, 0);
	await until();
	assert.equal(calls, 1);
	assert.equal(heights.when([[0, 0]], () => calls++), true);
	assert.equal(calls, 2);
	assert.equal(heights.at(0, 0, GROUND), 80 + BOTTOM);
});

test('a line without any width has heights as well, also where two of the rough numbers meet', () => {
	const heights = open(server()), sides = [-512, -128, -65, -64, -63, 0, 64, 511, 512];
	for (const side of sides) {
		assert.deepEqual(heights.rangeIn(side, -100, side, 100), [80, 80], `x = ${side}`);
		assert.deepEqual(heights.rangeIn(-100, side, 100, side), [80, 80], `z = ${side}`);
	}
});

test('rough heights of a world of another size give lowest heights, and never something that is no number', () => {
	for (const rough of [undefined, new Uint8Array(0), new Uint8Array(8 * 8 * 2).fill(40)]) {
		const heights = open(server(), rough ?? null);
		for (const plane of [ROOFS, GROUND]) assert.equal(heights.atLeast(300, 300, plane), BOTTOM);
		assert.deepEqual(heights.rangeIn(-500, -500, 500, 500), [0, 0]);
	}
});
