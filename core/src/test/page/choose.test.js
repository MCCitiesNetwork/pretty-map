// Which pieces make up the picture, however high the land lies that somebody looks at.
import assert from 'node:assert/strict';
import { test } from 'node:test';

/** A page that has everything and shows nothing: the camera asks the list of layers whether the globe is on. */
const nothing = new Proxy(() => nothing, { get: (_, name) => name === Symbol.iterator ? [][Symbol.iterator].bind([]) : name === Symbol.toPrimitive ? () => '' : nothing });
Object.assign(globalThis, { document: nothing, visualViewport: nothing, addEventListener() { }, innerWidth: 2100, innerHeight: 1150, devicePixelRatio: 1, location: { search: '' },
	matchMedia: () => ({ matches: false }), requestAnimationFrame: () => 0, homeOf: () => [0, 0, 79, 0, 0] });
const { Camera } = await import('../../main/resources/web/camera.js');
const { Chooser } = await import('../../main/resources/web/choose.js');
const { BLOCKS, ROUGH } = await import('../../main/resources/web/levels.js');
const { BOTTOM } = await import('../../main/resources/web/heights.js');

/** The least detail that any computer gets. */
const LEAST = { blocks: 1, cells: 2.5, isFine: false };
const LOW = 64, MOUNTAIN = 156, PEAK = 290, TREES = 10;

/** Somebody looks at the middle of a world whose ground is flat and so high. */
function visitor(ground, about = {}, knows = () => true) {
	const heights = { at: () => ground, atLeast: () => ground, keepAround() { } };
	const city = { heights, places: () => [-1, 0].flatMap(x => [[x, -1], [x, 0]]),
		about: { sea: 62, kind: 'normal', middle: [0, 0], radius: 4000, start: [0, 0, 79], ...about } };
	const here = { state: 'here' }, camera = new Camera(city);
	const pieces = { frame: 0, has: () => true, knows, topOf: () => ground - BOTTOM + TREES, groundOf: () => 0, find: () => here, get: level => ({ ...here, level }) };
	const chooser = new Chooser(pieces, camera, city);
	return { camera, look(lean, distance) {
		[camera.p, camera.d] = [lean, distance];
		// Until it stands still
		for (let i = 0; i < 200; i++) camera.stand(50);
		camera.aim(innerWidth, innerHeight);
		pieces.frame += 5;
		const chosen = chooser.choose(LEAST);
		return { nearest: Math.min(...chosen.map(({ distance }) => distance)), real: chosen.filter(({ piece }) => piece.level === BLOCKS).length, finest: Math.min(...chosen.map(({ piece }) => piece.level)) };
	} };
}

test('leaning never takes the real blocks away from what somebody looks at', () => {
	for (const ground of [LOW, MOUNTAIN, PEAK]) {
		const { look } = visitor(ground);
		for (let lean = 0; lean <= 80; lean++) assert.ok(look(lean, 79).real > 0, `ground at ${ground}, ${lean} degrees`);
	}
});

test('a mountain counts as no farther away than low land, and no closer', () => {
	for (const lean of [0, 20, 33, 45, 60]) {
		for (const distance of [40, 79, 150, 400]) {
			const low = visitor(LOW).look(lean, distance).nearest;
			for (const ground of [MOUNTAIN, PEAK]) {
				const high = visitor(ground).look(lean, distance).nearest;
				assert.ok(Math.abs(high - low) < 2, `${high} and not ${low}: ground at ${ground}, ${lean} degrees from ${distance}`);
			}
		}
	}
});

test('the land far below a flying player gets no more detail than from up there', () => {
	const { camera, look } = visitor(LOW);
	camera.lookUp = PEAK;
	assert.equal(look(33, 79).real, 0);
	assert.ok(camera.eye[1] + BOTTOM > PEAK, 'the camera is up there');
	camera.lookUp = null;
	assert.ok(look(33, 79).real > 0);
});

test('on a curved world as well', () => {
	const planet = { globe: 'part', radius: 900 };
	for (const distance of [600, 900, 1500]) {
		const [low, high] = [LOW, PEAK].map(ground => visitor(ground, planet)), [near, far] = [low, high].map(({ look }) => look(33, distance).nearest);
		assert.ok(high.camera.ball, `a ball from ${distance}`);
		assert.ok(Math.abs(far - near) < near * .05, `${far} and not ${near} from ${distance}`);
	}
});

test('the rough city stays until it is known which finer pieces there are', () => {
	const unknown = visitor(LOW, {}, () => false).look(0, 79);
	assert.equal(unknown.finest, ROUGH);
	assert.equal(visitor(LOW).look(0, 79).finest, BLOCKS);
});
