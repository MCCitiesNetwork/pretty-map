// What the real parts of the page show of a flat world while files are still on their way: after zooming out, and when somebody comes back to the page.
import assert from 'node:assert/strict';
import { test } from 'node:test';

const WIDE = 1280, HIGH = 800, END = 4000;
/** A graphics chip, and everything else that only has to be there. */
const nothing = new Proxy(() => nothing, {
	get: (_, name) => name === Symbol.iterator ? [][Symbol.iterator].bind([]) : name === Symbol.toPrimitive ? () => '' : nothing,
});
Object.assign(globalThis, { workers: [0, 1].map(() => ({ sent: [], postMessage(message) { this.sent.push(message); } })), earlyPieces: {},
	document: nothing, visualViewport: nothing, addEventListener() {}, requestAnimationFrame: () => 0, matchMedia: () => ({ matches: false }),
	innerWidth: WIDE, innerHeight: HIGH, devicePixelRatio: 1, homeOf: () => [0, 0, 79, 0, 0] });
const WEB = '../../main/resources/web/';
const { Camera } = await import(`${WEB}camera.js`);
const { Chooser } = await import(`${WEB}choose.js`);
const { Fader } = await import(`${WEB}fade.js`);
const { BLOCKS, ROUGH, widthOf } = await import(`${WEB}levels.js`);
const { Pieces } = await import(`${WEB}pieces.js`);

const DETAIL = { blocks: 4, cells: 6, isFine: false };
const heights = { at: () => 64, atLeast: () => 64, keepAround() {}, highestIn: () => 140, lowestIn: () => 120 };
const city = { heights, places: () => [[-1, -1], [-1, 0], [0, -1], [0, 0]], has: () => true, knows: () => true, hasFile: () => false,
	address: (level, x, z) => `http://map/${level}/${x}_${z}?v=1`, firstAddress: () => undefined,
	about: { sea: 62, kind: 'land', middle: [0, 0], radius: END, start: [0, 0, 79] } };

/** The workers send all that was asked for. */
function answer() {
	for (const worker of workers) {
		for (const { ids, url } of worker.sent.splice(0)) {
			if (!ids) continue;
			for (const id of ids.filter(Boolean)) {
				worker.onmessage({ data: { id, solid: new Uint32Array(2), clear: new Uint32Array(0), lo: 0, h: 70, ms: 1, parts: [] } });
			}
			worker.onmessage({ data: { done: true, size: 1, times: [0, 0], url } });
		}
	}
}

/** A page that shows its first place completely, and the rough city around it. */
function open() {
	const camera = new Camera(city), pieces = new Pieces(nothing, city, () => {}), fader = new Fader(camera), chooser = new Chooser(pieces, camera, city);
	Object.assign(camera, { x: 30, z: 30, d: 300, p: 50, r: 20 });
	for (let i = 0; i < 200; i++) camera.stand(50);
	/** Draws a picture as view.js does, and returns the pieces in it. */
	const draw = () => {
		pieces.unpack();
		pieces.frame++;
		camera.aim(WIDE, HIGH);
		pieces.startPicture();
		const items = fader.blend(chooser.choose(DETAIL), 16, pieces.frame);
		pieces.ask();
		if (pieces.isComplete) {
			pieces.startAhead();
			chooser.lookAhead(DETAIL);
			pieces.ask();
		}
		return items.map(({ piece }) => piece);
	};
	for (let i = 0; i < 400; i++) {
		draw();
		answer();
	}
	return { camera, pieces, fader, draw };
}

/** How many of 200 points of the window lie on the world and show none of these pieces. */
function emptyPoints(camera, shown) {
	const places = new Set(shown.map(({ level, x, z }) => `${widthOf(level)} ${x} ${z}`)), widths = [...new Set(shown.map(({ level }) => widthOf(level)))];
	let empty = 0;
	for (let x = 32; x < WIDE; x += 64) {
		for (let y = 40; y < HIGH; y += 80) {
			const at = camera.groundAt(x, y, WIDE, HIGH);
			if (!at || Math.max(...at.slice(0, 2).map(Math.abs)) > END) continue;
			if (!widths.some(width => places.has(`${width} ${Math.floor(at[0] / width)} ${Math.floor(at[1] / width)}`))) empty++;
		}
	}
	return empty;
}

test('whoever comes back finds the same picture, and what nobody saw is let go', () => {
	const { pieces, fader, draw } = open(), idsOf = shown => shown.map(({ id }) => id).sort();
	const before = idsOf(draw()), { count } = pieces;
	pieces.keepOnly(fader.pieces);
	assert.ok(pieces.count < count, `${pieces.count} of ${count}`);
	assert.deepEqual(idsOf(draw()), before);
	assert.ok(pieces.isComplete);
});

test('whoever comes back and moves at once sees no holes, however long the files take', () => {
	const ways = {
		drag: camera => { camera.x += 4; camera.z -= 3; }, far: camera => { camera.x += 60; }, turn: camera => { camera.r += 12; },
		'zoom out': camera => { camera.d *= 1.12; }, lean: camera => { camera.p = Math.min(80, camera.p + 3); },
	};
	for (const [name, move] of Object.entries(ways)) {
		const { camera, pieces, fader, draw } = open();
		draw();
		pieces.keepOnly(fader.pieces);
		for (let i = 0; i < 10; i++) {
			move(camera);
			assert.equal(emptyPoints(camera, draw()), 0, `${name}, picture ${i}`);
		}
	}
});

test('all of the rough city stays meanwhile, as nobody knows where somebody looks next', () => {
	const { pieces, fader, draw } = open(), places = [0, 1, 2, 3].flatMap(x => [0, 1, 2, 3].map(z => [ROUGH, x, z]));
	draw();
	const before = places.filter(place => pieces.find(...place)?.state === 'here');
	assert.ok(before.length);
	pieces.keepOnly(fader.pieces);
	assert.deepEqual(places.filter(place => pieces.find(...place)?.state === 'here'), before);
});

test('after zooming out the fine pieces that are here stay until the next coarser ones come, and no more fine ones are sent for', () => {
	const { camera, draw } = open(), middle = [WIDE / 2, HIGH / 2, WIDE, HIGH];
	const finestInMiddle = shown => {
		const [x, z] = camera.groundAt(...middle);
		return Math.min(...shown.filter(piece => piece.x === Math.floor(x / widthOf(piece.level)) && piece.z === Math.floor(z / widthOf(piece.level))).map(({ level }) => level));
	};
	assert.equal(finestInMiddle(draw()), BLOCKS);
	// From there the level after the next one is enough
	camera.d *= 8;
	for (let i = 0; i < 20; i++) {
		// That brings places into the picture whose fine pieces are not here
		camera.r += 4;
		assert.equal(finestInMiddle(draw()), BLOCKS, `picture ${i}`);
	}
	const asked = new Set(workers.flatMap(({ sent }) => sent).filter(({ url }) => url).map(({ url }) => +url.split('/')[3]));
	for (let i = 0; i < 60; i++) {
		answer();
		draw();
	}
	const finest = finestInMiddle(draw());
	assert.ok(finest > 1 && finest < ROUGH, `level ${finest}`);
	assert.ok(asked.has(finest) && Math.min(...asked) === finest, `sent for levels ${[...asked]}`);
});
