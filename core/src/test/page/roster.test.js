// How players of the module `players` get from one message to the next. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { registerHooks } from 'node:module';
import { test } from 'node:test';

const WEB = new URL('../../main/resources/web/', import.meta.url), PLAYERS = '/page/players/';
// On the server the scripts of a module lie one folder below those of the page
registerHooks({
	resolve: (name, context, next) => next(name.startsWith('../') && context.parentURL?.includes(PLAYERS) ? new URL(name.slice(3), WEB).href : name, context),
});
globalThis.requestAnimationFrame = () => 0;
let now = 0;
performance.now = () => now;
const { roster } = await import(`../../../../platforms/paper/modules/players/src/main/resources${PLAYERS}roster.js`);
const { parts } = await import('../../main/resources/web/parts.js');

const all = (x, look) => parts.tell(['players', { all: [['a', 'Ann', x * 10, 640, 0, 0, 0]], ...look && { look } }]);
const moveBy = x => parts.tell(['players', { movedBy: [0, x * 10, 0, 0, 0, 0] }]);
const at = time => roster.players[0].at(time)[0];

test('somebody glides for as long as it takes until the next message', () => {
	for (const [look, seconds] of [[undefined, 1], [{ every: 5 }, 5]]) {
		roster.replace([]);
		now = 0;
		all(0, look);
		moveBy(10);
		assert.equal(at(0), 0);
		assert.equal(at((seconds * 1000 + 100) / 2), 5);
		assert.ok(roster.players[0].isGliding(seconds * 1000));
		assert.equal(at(seconds * 1000 + 100), 10);
	}
});

test('how far is a teleport depends on the time in between', () => {
	roster.replace([]);
	all(0);
	moveBy(81);
	assert.equal(at(now), 81);
	all(81, { every: 2 });
	moveBy(-81);
	assert.equal(at(now), 81);
});

test('without anything said the look is the usual one again', () => {
	all(0, { people: false });
	assert.equal(roster.look.people, false);
	all(0);
	assert.deepEqual(roster.look, {});
});
