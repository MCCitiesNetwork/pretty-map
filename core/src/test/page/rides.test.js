// What players ride: where it is, who sits where, and what it is made of. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { registerHooks } from 'node:module';
import { test } from 'node:test';

const WEB = new URL('../../main/resources/web/', import.meta.url), MODULE = new URL('../../../../platforms/paper/modules/players/src/main/', import.meta.url);
const PLAYERS = 'resources/page/players/';
// On the server the scripts of a module lie one folder below those of the page
registerHooks({
	resolve: (name, context, next) => next(name.startsWith('../') && context.parentURL?.includes(PLAYERS) ? new URL(name.slice(3), WEB).href : name, context),
});
globalThis.requestAnimationFrame = () => 0;
let now = 0;
performance.now = () => now;
const load = name => import(new URL(PLAYERS + name, MODULE));
const { roster } = await load('roster.js');
const { Figure } = await load('figures.js');
const { findRides, KINDS } = await load('rides.js');
const { BODIES, CORNER, makeMount, placesOf, WEARS, wordOf } = await load('mount-models.js');
const { parts } = await import(new URL('parts.js', WEB));

const tell = news => parts.tell(['players', news]);
const player = (id, x, y = 0, turn = 0) => [id, id, x * 10, y * 10, 0, turn, 3];
const ghast = (x, turn, ...riders) => [7, 'happy-ghast', 'ghast harness-red', x * 10, 0, 0, turn, 0, ...riders];
const near = (is, wanted, off = 1e-6) => is.forEach((value, i) => assert.ok(Math.abs(value - wanted[i]) < off, `${is} is not ${wanted}`));
function begin(news) {
	tell({ all: [] });
	now = 0;
	tell(news);
}

test('mounts come and go with the players, and keep gliding while others get on', () => {
	begin({ all: [player('a', 0), player('b', 50)], mounts: [ghast(0, 0, 0, 0)] });
	tell({ movedBy: [], mountsBy: [0, 100, 0, 0, 90, 0] });
	const [mount] = roster.mounts;
	now = 550;
	near(mount.at(now), [5, 0, 0]);
	assert.equal(mount.turn, 90);
	tell({ movedBy: [], mounts: [ghast(10, 90, 0, 0, 1, 1)] });
	assert.equal(roster.mounts[0], mount);
	near(mount.at(now), [5, 0, 0]);
	assert.deepEqual(mount.riders.map(({ player: { id }, seat }) => [id, seat]), [['a', 0], ['b', 1]]);
	tell({ movedBy: [0, 10, 0, 0, 0, 0] });
	assert.equal(roster.mounts.length, 1);
	tell({ movedBy: [], mounts: [] });
	assert.equal(roster.mounts.length, 0);
	tell({ all: [player('a', 0)], mounts: [ghast(0, 0, 0, 0)] });
	tell({ all: [player('a', 0)] });
	assert.equal(roster.mounts.length, 0);
});

test('everybody hears of one message once, with all of it taken in', () => {
	const heard = [];
	roster.listeners.push(() => heard.push(roster.mounts.length));
	begin({ all: [player('a', 0)], mounts: [ghast(0, 0, 0, 0)] });
	tell({ movedBy: [], mounts: [] });
	roster.listeners.pop();
	assert.deepEqual(heard, [0, 1, 0]);
});

test('what this version does not know is left out, with its riders as they always were', () => {
	begin({ all: [player('a', 0)], mounts: [[7, 'dragon', 'dragon-red', 0, 0, 0, 0, 0, 0, 0]] });
	assert.equal(findRides().size, 0);
});

test('who gets on or off where nobody sees it is still drawn afterwards', () => {
	begin({ all: [player('a', 0)], mounts: [ghast(0, 0, 0, 0)] });
	const [a] = roster.players, figure = new Figure(a), riding = findRides().get(a), NEAR = 30, BEHIND_THE_EYE = 0;
	riding.ride.see(1, true);
	const show = (seat, high) => {
		for (let i = 0; i < 60; i++) {
			now += 16;
			figure.step(now, seat);
			figure.see(high, 60);
		}
	};
	const isDrawn = () => assert.ok(figure.isNear && figure.height >= 1.875 && Number.isFinite(figure.height), `drawn ${figure.height} blocks high`);
	show(riding, NEAR);
	isDrawn();
	// Whoever looks the other way sees neither of them, and then the page no longer has the player on the mount
	show(undefined, BEHIND_THE_EYE);
	assert.equal(figure.isNear, false);
	show(riding, NEAR);
	isDrawn();
	show(undefined, NEAR);
	isDrawn();
	// Somebody on foot who gets on behind the eye
	show(undefined, BEHIND_THE_EYE);
	show(riding, BEHIND_THE_EYE);
	show(riding, NEAR);
	isDrawn();
});

test('riders sit where the game has them, and grow and turn with what they sit on', () => {
	begin({ all: [player('a', 0), player('b', 0)], mounts: [ghast(0, 90, 0, 0, 1, 1)] });
	const riders = findRides(), [a, b] = roster.players.map(who => new Figure(who)), { ride } = riders.get(a.player);
	for (const larger of [1, 5]) {
		ride.step(now);
		ride.see(larger, true);
		a.step(now, riders.get(a.player));
		b.step(now, riders.get(b.player));
		const k = ride.scale;
		assert.ok(larger === 1 ? k === 1 : k > 2 && k < 5);
		// It looks to the west
		near(a.at, [-1.7 * k, 64 + 3.4 * k, 0]);
		near(b.at, [0, 64 + 3.4 * k, -1.7 * k]);
		a.see(10, 60);
		assert.equal(a.height, 1.875 * k);
	}
});

test('nobody slides on their seat while it flies and turns, and then all of it rests', () => {
	begin({ all: [player('a', 0)], mounts: [ghast(0, 0, 0, 0)] });
	const riders = findRides(), figure = new Figure(roster.players[0]), seat = riders.get(figure.player), { ride } = seat;
	const step = () => {
		ride.step(now);
		ride.see(3, true);
		figure.step(now, seat);
		figure.see(10, 60);
	};
	step();
	assert.ok(!figure.isMoving);
	tell({ movedBy: [0, 60, 0, 0, 120, 0], mountsBy: [0, 60, 0, 0, 120, 0] });
	let hasMoved = false;
	for (; now < 5000; now += 16) {
		step();
		const [x, y, z] = figure.at.map((value, i) => (value - ride.at[i]) / ride.scale);
		assert.ok(Math.abs(Math.hypot(x, z) - 1.7) < 1e-6 && Math.abs(y - 3.4) < 1e-6);
		near([Math.atan2(x, z)], [Math.atan2(Math.sin(ride.turn), Math.cos(ride.turn))]);
		hasMoved ||= Object.values(ride.turns).some(([turn]) => Math.abs(turn - .4) > .1);
	}
	assert.ok(hasMoved, 'its tentacles swing');
	assert.ok(!figure.isMoving && !ride.isMoving, 'or the page never sleeps');
	assert.ok(Object.values(ride.turns).every(([turn]) => turn === .4), 'and hang still');
	const { look } = ride;
	now += 16;
	step();
	assert.equal(ride.look, look);
});

test('whoever gets on or off goes there softly', () => {
	begin({ all: [player('a', 3)], mounts: [ghast(0, 0, 0, 0)] });
	const figure = new Figure(roster.players[0]), seat = findRides().get(figure.player), { ride } = seat;
	let last = null;
	for (const on of [undefined, seat, undefined]) {
		for (let i = 0; i < 100; i++, now += 16) {
			ride.step(now);
			ride.see(4, true);
			figure.step(now, on);
			figure.see(10, 60);
			const here = [...figure.at, figure.height];
			if (last) assert.ok(Math.hypot(...here.map((value, k) => value - last[k])) < 2, `jumps at ${i}`);
			last = here;
		}
		assert.ok(!figure.isMoving);
		near(figure.at, on ? ride.seat(0) : [3, 64, 0]);
	}
});

test('on an animal the head follows the eyes, and the rest only when that is not enough', () => {
	const glance = turn => {
		begin({ all: [player('a', 0, 0, turn)], mounts: [ghast(0, 0, 0, 0)] });
		const figure = new Figure(roster.players[0]), seat = findRides().get(figure.player);
		seat.ride.step(now);
		figure.step(now, seat);
		return [figure.turn, figure.glance].map(value => Math.round(value * 180 / Math.PI) % 360);
	};
	assert.deepEqual(glance(-40), [0, 40]);
	assert.deepEqual(glance(320), [-0, 40]);
	const [body, head] = glance(180);
	assert.ok(Math.abs(head) <= 85 && Math.abs(Math.abs(body + head) - 180) < 2);
});

/** Each kind with all it can wear. */
function worns() {
	const horses = ['horse', 'marks', 'armor', 'donkey', 'chests', 'horsesaddle'];
	return Object.entries({
		'happy-ghast': ['ghast', 'harness'], boat: ['boat', 'chestboat'], raft: ['raft', 'chestraft'], minecart: ['minecart'], cushion: ['cushion'],
		pig: ['pig', 'pigsaddle'], strider: ['strider', 'stridersaddle'], llama: ['llama', 'llamachests', 'carpet'], horse: horses, donkey: horses,
		mule: horses, 'skeleton-horse': horses, 'zombie-horse': horses, camel: ['camel', 'camelsaddle'], 'sitting-camel': ['camel', 'camelsaddle'],
	}).flatMap(([body, words]) => words.map(word => [word, body]));
}

test('a cart points up its rail, to the side its x points to', () => {
	const high = tilt => {
		const places = placesOf(BODIES.minecart, {}, tilt), at = name => places[16 * Object.keys(BODIES.minecart.parts).indexOf(name) + 13];
		return at('back') - at('front');
	};
	assert.equal(high(0), 0);
	assert.ok(high(Math.PI / 4) > .7 && high(-Math.PI / 4) < -.7);
});

test('boats and carts look the way the game has them', () => {
	const at = (kind, name) => [...placesOf(BODIES[kind]).slice(16 * Object.keys(BODIES[kind].parts).indexOf(name) + 12)].slice(0, 3);
	assert.ok(at('boat', 'front')[2] > .9 && at('boat', 'back')[2] < -.9 && Math.abs(at('boat', 'front')[0]) < .1);
	assert.ok(at('raft', 'left_paddle')[0] * at('raft', 'right_paddle')[0] < 0);
	assert.ok(at('horse', 'head')[2] > .8 && at('camel', 'head')[2] > .6);
});

test('all that moves rests at last, or the page never sleeps', () => {
	for (const kind of Object.keys(KINDS)) {
		begin({ all: [player('a', 0)], mounts: [[7, kind, 'x', 0, 0, 0, 0, 0, 0, 0]] });
		const { ride } = findRides().get(roster.players[0]);
		tell({ movedBy: [], mountsBy: [0, 40, 0, 0, 90, 45] });
		const seen = new Set();
		for (; now < 4000; now += 16) {
			ride.step(now);
			ride.see(1, true);
			seen.add(JSON.stringify(ride.turns));
		}
		assert.ok(!ride.isMoving, kind);
		assert.ok(['minecart', 'cushion', 'sitting-camel'].includes(kind) ? seen.size === 1 : seen.size > 20, `${kind} moves its legs`);
	}
});

test('each kind has a body, and all that it wears fits on it', () => {
	assert.deepEqual(Object.keys(KINDS).sort(), Object.keys(BODIES).sort());
	for (const [kind, body] of Object.entries(BODIES)) {
		const places = placesOf(body, KINDS[kind].turns(1, 1));
		assert.equal(places.length, 16 * Object.keys(body.parts).length);
		assert.ok(places.every(Number.isFinite));
		for (const name of Object.keys(KINDS[kind].turns(1, 1))) assert.ok(name in body.parts, `${kind} has no ${name}`);
	}
	const worn = new Set();
	for (const [word, body] of worns()) {
		const corners = makeMount(BODIES[body], WEARS[word]);
		worn.add(word);
		assert.ok(corners.every(Number.isFinite));
		for (let i = CORNER - 1; i < corners.length; i += CORNER) assert.ok(corners[i] >= 0, `${word} has a part that ${body} has not`);
		for (let i = 0; i < corners.length; i += 3 * CORNER) {
			const [a, b, c] = [0, 1, 2].map(k => corners.slice(i + k * CORNER, i + k * CORNER + 3));
			const [u, v] = [b, c].map(end => end.map((value, k) => value - a[k]));
			const out = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]], normal = corners.slice(i + 3, i + 6);
			assert.ok(out[0] * normal[0] + out[1] * normal[1] + out[2] * normal[2] > 0, 'seen from outside, or it would not be drawn');
		}
	}
	assert.deepEqual([...worn].sort(), Object.keys(WEARS).sort());
	assert.deepEqual([...new Set(worns().map(([, body]) => body))].sort(), Object.keys(BODIES).sort());
});

test('the server has a picture for all that is worn', () => {
	const java = readFileSync(new URL('java/com/minecraftcitiesnetwork/prettymap/players/MountPictures.java', MODULE), 'utf8');
	const names = [...java.matchAll(/Map\.entry\("(\w+)"/g)].map(([, name]) => name);
	for (const word of Object.keys(WEARS)) assert.ok(names.includes(word), word);
	assert.equal(wordOf('armor-leather#a06540'), 'armor');
	assert.equal(wordOf('pigsaddle'), 'pigsaddle');
});
