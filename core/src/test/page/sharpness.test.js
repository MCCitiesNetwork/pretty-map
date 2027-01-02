// How much detail computers of different speeds end up with. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { beforeEach, test } from 'node:test';

const kept = new Map();
Object.assign(globalThis, {
	localStorage: { getItem: key => kept.get(key) ?? null, setItem: (key, value) => kept.set(key, String(value)), removeItem: key => kept.delete(key) },
	matchMedia: () => ({ matches: false }), requestAnimationFrame: () => 0, location: { search: '' }, innerWidth: 1280, innerHeight: 800, devicePixelRatio: 2,
});
const { Sharpness } = await import('../../main/resources/web/sharpness.js');

const FRAME = 1000 / 60, SECOND = 1000;
/** Computers by the work they do in a millisecond. The chip draws the best picture easily, the processor only the roughest one. */
const CHIP = { name: 'Chip', speed: 100 }, OTHER_CHIP = { name: 'Other chip', speed: 100 };
const OLD_CHIP = { name: 'Old chip', speed: 6 }, PROCESSOR = { name: 'Processor', speed: .9 };
const BEST = 10;

/** What a picture takes: blocks, and pixels with their points. */
const workOf = ({ blocks, cells, density, points }) => blocks ** 2 + cells ** 2 / 4 + density ** 2 * (4 + points);

/** Somebody opens the page and moves around for so long. Returns the detail at the end, and how many seconds were not smooth. */
function visit({ name, speed }, seconds, { scene = () => 1, start, kind } = {}) {
	const sharpness = new Sharpness(kind, name);
	start?.(sharpness);
	let slow = 0;
	const first = sharpness.detail;
	for (let now = 0; now < seconds * SECOND;) {
		sharpness.count(now, false);
		const frame = Math.max(1, Math.ceil(workOf(sharpness.detail) * scene(now / SECOND) / speed / FRAME)) * FRAME;
		if (frame > FRAME) slow += frame / SECOND;
		now += frame;
	}
	return { first, last: sharpness.detail, slow };
}

beforeEach(() => kept.clear());

test('a quick computer gets all detail, and a slow one what it can draw', () => {
	assert.equal(visit(CHIP, 60).last.blocks, BEST);
	const { last } = visit(PROCESSOR, 60);
	assert.ok(last.blocks < 3 && last.density < 2, JSON.stringify(last));
});

test('a slow computer begins with what was enough for it the last time', () => {
	const { last } = visit(OLD_CHIP, 60);
	assert.ok(last.blocks < BEST);
	assert.deepEqual(visit(OLD_CHIP, 1).first, last);
});

test('whoever leaves while it is not smooth begins with less the next time', () => {
	const sharpness = new Sharpness(undefined, PROCESSOR.name), { detail } = sharpness;
	for (let now = 0; sharpness.detail === detail; now += SECOND / 2) sharpness.count(now, false);
	assert.deepEqual(visit(PROCESSOR, 1).first, sharpness.detail);
});

test('another graphics chip begins anew', () => {
	const fresh = visit(CHIP, 1).first;
	kept.clear();
	visit(PROCESSOR, 60);
	assert.deepEqual(visit(CHIP, 1).first, fresh);
});

test('another graphics chip also begins anew below what is painted over the map', () => {
	const start = sharpness => sharpness.paintOver(true);
	const fresh = visit(CHIP, 1, { start }).first;
	kept.clear();
	visit(PROCESSOR, 60, { start });
	assert.deepEqual(visit(CHIP, 1, { start }).first, fresh);
});

test('another graphics chip begins anew with low detail as well', () => {
	const fresh = visit(CHIP, 1, { kind: 'low' }).first;
	kept.clear();
	visit(PROCESSOR, 60, { kind: 'low' });
	assert.notDeepEqual(visit(PROCESSOR, 1, { kind: 'low' }).first, fresh);
	// The page opens with the usual detail in between, which must not make it forget what is new for the other one
	visit(CHIP, 1);
	assert.deepEqual(visit(CHIP, 1, { kind: 'low' }).first, fresh);
});

test('the same chip gets all its detail back in one visit when it was only busy', () => {
	visit({ ...CHIP, speed: PROCESSOR.speed }, 60);
	assert.equal(visit(CHIP, 90).last.blocks, BEST);
});

test('what was kept before the page knew chips is not lost, and gets better as well', () => {
	const { last } = visit(PROCESSOR, 60), step = kept.get('sharpness');
	kept.clear();
	// Older versions kept nothing else
	kept.set('sharpness', step);
	assert.deepEqual(visit(CHIP, 1).first, last);
	assert.equal(visit(CHIP, 90).last.blocks, BEST);
});

test('detail that was enough counts for the next visit, also when somebody leaves early', () => {
	visit({ ...CHIP, speed: PROCESSOR.speed }, 60);
	let before = -1;
	for (let i = 0; i < 3; i++) {
		const { first } = visit(CHIP, 12);
		assert.ok(first.blocks * 100 + first.density > before, `visit ${i} begins no better`);
		before = first.blocks * 100 + first.density;
	}
});

test('a slow computer tries more detail only once in a visit', () => {
	visit(OLD_CHIP, 60);
	for (let i = 0; i < 5; i++) assert.ok(visit(OLD_CHIP, 120).slow < 2.5, 'it went on trying');
});

test('easy places do not make a slow computer stutter at the next hard one, visit after visit', () => {
	const scene = second => second < 20 ? .3 : 1;
	for (let i = 0; i < 3; i++) visit(OLD_CHIP, 60, { scene });
	for (let i = 0; i < 5; i++) assert.ok(visit(OLD_CHIP, 60, { scene }).slow < 1.5, `visit ${i}`);
});

test('a computer that got quicker without another name of its chip needs few visits', () => {
	for (let i = 0; i < 5; i++) visit(PROCESSOR, 60);
	const seen = [1, 2, 3].map(() => visit({ ...PROCESSOR, speed: CHIP.speed }, 60).last.blocks);
	assert.equal(seen.at(-1), BEST, seen.join());
});

test('detail that was not tried for long is not what the next visit begins with', () => {
	const { last } = visit(OLD_CHIP, 60);
	// Leaves in the moment after the first step up
	const sharpness = new Sharpness(undefined, OLD_CHIP.name);
	for (let now = 0; JSON.stringify(sharpness.detail) === JSON.stringify(last); now += FRAME) sharpness.count(now, false);
	assert.deepEqual(visit(OLD_CHIP, 1).first, last);
});

test('another graphics chip also forgets what was too much for the one before', () => {
	for (const [kind, isPainted] of [['usual', false], ['usual', true], ['low', false], ['low', true]]) {
		const start = sharpness => sharpness.paintOver(isPainted);
		kept.clear();
		const best = visit(CHIP, 90, { kind, start }).last;
		kept.clear();
		for (let i = 0; i < 4; i++) visit(PROCESSOR, 60, { kind, start });
		assert.ok([...kept.keys()].some(key => key.endsWith('-limit')), 'it has found its limit');
		assert.deepEqual(visit(CHIP, 90, { kind, start }).last, best, `${kind}, ${isPainted}`);
	}
});

test('a browser with another name of the chip each time does not make a slow computer begin anew for good', () => {
	for (let i = 0; i < 5; i++) visit({ ...PROCESSOR, name: `Random ${i}` }, 60);
	for (let i = 5; i < 10; i++) assert.ok(visit({ ...PROCESSOR, name: `Random ${i}` }, 60).slow < 1.5, `visit ${i}`);
});

test('short visits get better detail as well', () => {
	visit({ ...CHIP, speed: PROCESSOR.speed }, 60);
	const before = visit(CHIP, 1).first;
	for (let i = 0; i < 20; i++) visit(CHIP, 4);
	const { first } = visit(CHIP, 1);
	assert.ok(first.blocks > before.blocks, JSON.stringify(first));
});

test('what somebody else wrote there does no harm', () => {
	const { first } = visit(CHIP, 1);
	for (const wrong of ['x', '', '-1', '2.5', 'NaN', 'null']) {
		kept.clear();
		kept.set('sharpness', wrong).set('sharpness-painted', wrong);
		assert.deepEqual(visit(CHIP, 1).first, first, wrong);
		assert.deepEqual(visit(CHIP, 1, { start: sharpness => sharpness.paintOver(true) }).first, first, wrong);
	}
	// Another version may have had more steps
	kept.set('sharpness', '99').set('sharpness-painted', '99');
	assert.equal(visit(CHIP, 90).last.blocks, BEST);
	assert.equal(visit(CHIP, 90, { start: sharpness => sharpness.paintOver(true) }).last.blocks, BEST);
});

/** Nothing changes in the picture for a second, while the page could draw so many frames. Returns when that ends. */
function rest(sharpness, now, frames) {
	for (const end = now + SECOND; now < end; now += SECOND / frames) sharpness.rest(now);
	return now;
}

/** Moves around for so long, with so many frames a second. Returns when that ends. */
function move(sharpness, now, seconds, frames) {
	for (const end = now + seconds * SECOND; now < end; now += SECOND / frames) sharpness.count(now, false);
	return now;
}

test('a battery that allows fewer frames costs no detail, not in the next visit either', () => {
	visit({ ...CHIP, speed: PROCESSOR.speed }, 60);
	const sharpness = new Sharpness(undefined, CHIP.name);
	let now = rest(sharpness, 0, 60);
	now = rest(sharpness, move(sharpness, now, 8, 60), 60);
	const { detail } = sharpness;
	now = move(sharpness, now, 3, 30);
	assert.notDeepEqual(sharpness.detail, detail);
	rest(sharpness, now, 30);
	assert.deepEqual(sharpness.detail, detail);
	assert.equal(visit(CHIP, 90).last.blocks, BEST);
});

test('a battery does not hide what was too much before', () => {
	for (let i = 0; i < 3; i++) visit(OLD_CHIP, 60);
	assert.ok(kept.has('sharpness-limit'));
	const sharpness = new Sharpness(undefined, OLD_CHIP.name);
	rest(sharpness, move(sharpness, rest(sharpness, 0, 60), 3, 30), 30);
	assert.ok(kept.has('sharpness-limit'));
});

test('what is too much is remembered when the night came and went after climbing', () => {
	const sharpness = new Sharpness(undefined, OLD_CHIP.name);
	const now = move(sharpness, 0, 12, 60);
	sharpness.paintOver(true);
	sharpness.paintOver(false);
	move(sharpness, now, 3, 30);
	assert.ok(kept.has('sharpness-limit'));
	assert.ok(!kept.has('sharpness-painted-limit'));
});

test('what was too much without the night is not tried again below it', () => {
	const sharpness = new Sharpness(undefined, OLD_CHIP.name);
	const now = move(sharpness, 0, 3, 30), { detail } = sharpness;
	sharpness.paintOver(true);
	move(sharpness, now, 20, 60);
	assert.deepEqual(sharpness.detail, detail);
});

test('another kind of detail does not count what was smooth before', () => {
	visit(PROCESSOR, 60, { kind: 'low' });
	const before = kept.get('sharpness-low'), sharpness = new Sharpness('usual', PROCESSOR.name);
	const now = move(sharpness, 0, 2.8, 60);
	sharpness.begin('low');
	const { detail } = sharpness;
	move(sharpness, now, .8, 60);
	assert.deepEqual(sharpness.detail, detail);
	assert.equal(kept.get('sharpness-low'), before);
});

test('without a name of the chip the map works all the same', () => {
	assert.equal(visit({ ...CHIP, name: '' }, 60).last.blocks, BEST);
	assert.equal(visit({ ...CHIP, name: null }, 60).last.blocks, BEST);
});

test('without a memory the map works all the same', context => {
	const forbidden = () => {
		throw new Error('Not allowed');
	};
	for (const name of ['getItem', 'setItem', 'removeItem']) context.mock.method(localStorage, name, forbidden);
	assert.equal(visit(CHIP, 60).last.blocks, BEST);
});

test('few frames while a game kept the chip busy do not count for good as all that are possible', () => {
	// Without another rest: whoever follows a player, or has little people in the picture, never sees the page stand still
	const start = sharpness => rest(sharpness, 0, 20);
	const { last, slow } = visit(OLD_CHIP, 120, { start });
	assert.ok(last.blocks < BEST, JSON.stringify(last));
	assert.ok(slow < 10, `${slow} of 120 s were not smooth`);
	assert.deepEqual(last, visit(OLD_CHIP, 60).last);
});

/** Goes on in the same page: how many seconds were not smooth, and when that ends. */
function goOn(sharpness, now, seconds, speed) {
	let slow = 0;
	for (const end = now + seconds * SECOND; now < end;) {
		sharpness.count(now, false);
		const frame = Math.max(1, Math.ceil(workOf(sharpness.detail) / speed / FRAME)) * FRAME;
		if (frame > FRAME) slow += frame / SECOND;
		now += frame;
	}
	return { now, slow };
}

test('pictures that still wait for a busy chip after the map has moved do not count as all that are possible', () => {
	for (const waits of [[100, 100, 100], [180, 150, 100, 50], [500, 100]]) {
		kept.clear();
		const sharpness = new Sharpness(undefined, OLD_CHIP.name);
		let { now } = goOn(sharpness, 0, 20, OLD_CHIP.speed);
		const { detail } = sharpness;
		// The game leaves over few frames, and then the page stays awake for one second
		for (let round = 0; round < 5; round++) {
			now = move(sharpness, now, 3, 12);
			const until = now + SECOND;
			for (const wait of waits) sharpness.rest(now += wait);
			while (now < until) sharpness.rest(now += FRAME);
			now += 5 * SECOND;
			assert.ok(sharpness.detail.blocks <= detail.blocks, `${sharpness.detail.blocks} after ${waits}, round ${round}`);
		}
		assert.ok(goOn(sharpness, now, 60, OLD_CHIP.speed).slow < 3, `slow after ${waits}`);
	}
});

test('nobody gets more detail while a game keeps the chip busy, however smooth that looks beside the game', () => {
	const sharpness = new Sharpness(undefined, OLD_CHIP.name), { now } = goOn(sharpness, 0, 2, OLD_CHIP.speed), { detail } = sharpness;
	// Moves the map during the game, with all the frames that it leaves over
	const busy = move(sharpness, rest(sharpness, now, 12), 30, 12);
	assert.ok(sharpness.detail.blocks <= detail.blocks, JSON.stringify(sharpness.detail));
	assert.ok(goOn(sharpness, busy, 60, OLD_CHIP.speed).slow < 3);
});

test('a page that was opened during the game does not stay slow after it either', () => {
	const sharpness = new Sharpness(undefined, OLD_CHIP.name);
	const busy = move(sharpness, rest(sharpness, SECOND, 12), 60, 12);
	assert.ok(goOn(sharpness, busy, 60, OLD_CHIP.speed).slow < 5);
});

test('while only people move in the picture it learns as well that more frames are possible again', () => {
	const sharpness = new Sharpness(undefined, OLD_CHIP.name);
	// A battery allowed 30, and at 30 more detail was smooth
	let now = move(sharpness, rest(sharpness, SECOND, 30), 60, 30);
	assert.equal(sharpness.detail.blocks, BEST);
	for (const end = now + 3 * SECOND; now < end; now += FRAME) sharpness.stir(now);
	assert.ok(goOn(sharpness, now, 60, OLD_CHIP.speed).slow < 5);
});

test('it learns that also when somebody moves the map again and again meanwhile', () => {
	const sharpness = new Sharpness(undefined, OLD_CHIP.name);
	let now = move(sharpness, rest(sharpness, SECOND, 30), 60, 30), slow;
	for (let round = 0; round < 8; round++) {
		for (const end = now + 1.3 * SECOND; now < end; now += FRAME) sharpness.stir(now);
		({ now, slow } = goOn(sharpness, now, 5, OLD_CHIP.speed));
	}
	assert.equal(slow, 0);
});

test('it learns that also from a chip that is only a little too slow, with whole pictures among those of the people', () => {
	// Browsers show some pictures of such a chip after one frame of the screen and some after two, here 40 or 48 in a second
	for (const [drawn, stirred] of [[[1, 2], [1]], [[1, 1, 1, 2], [1, 1, 1, 2]]]) {
		kept.clear();
		const sharpness = new Sharpness(undefined, CHIP.name);
		let now = move(sharpness, rest(sharpness, SECOND, 30), 60, 30), isSmooth, count = 0;
		assert.equal(sharpness.detail.blocks, BEST);
		const next = frames => now += FRAME * (sharpness.detail.blocks === BEST ? frames[count++ % frames.length] : 1);
		for (let round = 0; round < 8; round++) {
			let i = 0;
			for (const end = now + 1.3 * SECOND; now < end; next(stirred)) i++ % 9 < 3 ? sharpness.count(now, false) : sharpness.stir(now);
			isSmooth = sharpness.detail.blocks < BEST;
			for (const end = now + 5 * SECOND; now < end; next(drawn)) sharpness.count(now, false);
		}
		assert.ok(isSmooth, `frames after ${drawn} of the screen`);
	}
});

test('uneven frames cost no detail', () => {
	// One frame in a while comes too early, and the next one too late
	for (const often of [7, 10, 20, 33]) {
		kept.clear();
		const sharpness = new Sharpness(undefined, CHIP.name);
		let now = SECOND, count = 0;
		const next = () => now += FRAME * (++count % often === 0 ? 1 : count % often === 1 && count > 1 ? 3 : 2);
		for (let round = 0; round < 12; round++) {
			for (const end = now + SECOND; now < end;) sharpness.rest(next());
			for (const end = now + 2 * SECOND; now < end;) sharpness.stir(next());
			for (const end = now + 5 * SECOND; now < end;) sharpness.count(next(), false);
		}
		assert.equal(sharpness.detail.blocks, BEST, `one in ${often}`);
	}
});

test('a few quick looks do not count as what the screen can show', () => {
	const sharpness = new Sharpness(undefined, CHIP.name);
	let now = rest(sharpness, SECOND, 30);
	// Now and then the frames come twice as quickly for a moment
	for (let round = 0; round < 10; round++) now = move(sharpness, move(sharpness, now, 1, 60), 5, 30);
	assert.equal(sharpness.detail.blocks, BEST);
});

test('screens with more than 60 frames a second get all detail, also without any rest', () => {
	for (const frames of [75, 90, 120, 144, 240]) {
		kept.clear();
		const sharpness = new Sharpness(undefined, CHIP.name);
		move(sharpness, SECOND, 60, frames);
		assert.equal(sharpness.detail.blocks, BEST, `${frames} Hz`);
	}
});

test('few frames while people move say nothing about the screen', () => {
	const sharpness = new Sharpness(undefined, OLD_CHIP.name);
	let now = rest(sharpness, SECOND, 60);
	for (const end = now + 5 * SECOND; now < end; now += SECOND / 20) sharpness.stir(now);
	const { detail } = sharpness;
	move(sharpness, now, 3, 30);
	assert.notDeepEqual(sharpness.detail, detail);
});

test('a sleep of the page is no slow screen, so a slow computer still gets less detail afterwards', () => {
	/** Nothing changes for so long, and frames go on without a picture. */
	const rest = (sharpness, from, seconds) => {
		let now = from;
		for (; now < from + seconds * SECOND; now += FRAME) sharpness.rest(now);
		return now;
	};
	for (const awake of [.1, .3, .45, .7]) {
		kept.clear();
		const sharpness = new Sharpness(undefined, OLD_CHIP.name), { blocks } = sharpness.detail;
		let now = rest(sharpness, 0, awake);
		// The page sleeps, the mouse moves for a moment, and then the map does
		now = rest(sharpness, now + 6 * SECOND, .1);
		for (let i = 0; i < 200; i++, now += FRAME * 3) sharpness.count(now, false);
		assert.ok(sharpness.detail.blocks < blocks, `${sharpness.detail.blocks} of ${blocks} after ${awake} s`);
	}
});

test('a quick computer that was busy for a few seconds gets its detail back without opening the page again', () => {
	const sharpness = new Sharpness(undefined, CHIP.name);
	let now = move(sharpness, 0, 60, 60);
	assert.equal(sharpness.detail.blocks, BEST);
	now = move(sharpness, move(sharpness, now, 8, 15), 1, 60);
	const { blocks } = sharpness.detail;
	assert.ok(blocks < 3, blocks);
	now = move(sharpness, now, 10, 60);
	assert.equal(sharpness.detail.blocks, blocks, 'not at once, or slow computers would go up and down');
	move(sharpness, now, 10, 60);
	assert.equal(sharpness.detail.blocks, BEST);
	assert.equal(new Sharpness(undefined, CHIP.name).detail.blocks, BEST, 'and the next visit begins with it');
});

test('when the chip is still busy then, that is no limit for the next visit', () => {
	const sharpness = new Sharpness(undefined, CHIP.name);
	let now = move(sharpness, move(sharpness, move(sharpness, 0, 60, 60), 8, 15), 1, 60);
	kept.delete('sharpness-limit');
	for (const { detail } = sharpness; sharpness.detail === detail;) now = move(sharpness, now, .1, 60);
	assert.equal(sharpness.detail.blocks, BEST, 'all of it at once');
	move(sharpness, now, 8, 15);
	assert.ok(sharpness.detail.blocks < 3);
	assert.ok(!kept.has('sharpness-limit'));
	assert.equal(visit(CHIP, 90).last.blocks, BEST);
});

test('it also comes back when the night came and went meanwhile', () => {
	const sharpness = new Sharpness(undefined, CHIP.name), now = move(sharpness, move(sharpness, 0, 60, 60), 8, 15);
	for (const isPainted of [true, false]) sharpness.paintOver(isPainted);
	assert.ok(sharpness.detail.blocks < BEST);
	move(sharpness, now, 25, 60);
	assert.equal(sharpness.detail.blocks, BEST);
});

test('it comes back only once in a visit, also when the night comes and goes', () => {
	const sharpness = new Sharpness(undefined, CHIP.name);
	let now = move(sharpness, 0, 60, 60);
	now = move(sharpness, move(sharpness, now, 8, 15), 25, 60);
	assert.equal(sharpness.detail.blocks, BEST);
	now = move(sharpness, move(sharpness, now, 8, 15), 1, 60);
	const { blocks } = sharpness.detail;
	now = move(sharpness, now, 200, 60);
	assert.equal(sharpness.detail.blocks, blocks);
	for (const isPainted of [true, false]) sharpness.paintOver(isPainted);
	move(sharpness, now, 200, 60);
	assert.equal(sharpness.detail.blocks, blocks);
});

test('a slow computer that knows its limit does not try more after a minute', () => {
	visit(OLD_CHIP, 300);
	assert.equal(kept.get('sharpness-limit'), '1');
	const { slow } = visit(OLD_CHIP, 60), long = visit(OLD_CHIP, 600);
	assert.ok(long.slow <= slow + 1, `${long.slow} seconds in ten minutes, and ${slow} in one`);
});

test('on a screen with 120 frames a second nobody loses detail for having only 70', () => {
	const sharpness = new Sharpness(undefined, CHIP.name);
	const now = move(sharpness, rest(sharpness, SECOND, 120), 60, 120);
	assert.equal(sharpness.detail.blocks, BEST);
	move(sharpness, now, 20, 70);
	assert.equal(sharpness.detail.blocks, BEST);
});
