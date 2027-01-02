// The camera stays with a player, also when nothing else keeps the page awake.
import assert from 'node:assert/strict';
import { registerHooks } from 'node:module';
import { test } from 'node:test';

const ROOT = new URL('../../../../', import.meta.url), WEB = new URL('core/src/main/resources/web/', ROOT), PLAYERS = '/page/players/';
registerHooks({ resolve: (name, context, next) =>
	next(context.parentURL?.includes(PLAYERS) && name.startsWith('../') ? new URL(name.slice(3), WEB).href : name, context) });
let now = 1000, asked = [];
performance.now = () => now;
const nothing = new Proxy(() => nothing, { get: (_, name) => name === Symbol.iterator ? [][Symbol.iterator].bind([]) : name === Symbol.toPrimitive ? () => '' : nothing });
Object.assign(globalThis, { document: nothing, addEventListener() {}, matchMedia: () => ({ matches: false }), requestAnimationFrame: frame => asked.push(frame) });
const { follow } = await import(new URL('platforms/paper/modules/players/src/main/resources/page/players/follow.js', ROOT));
const { parts } = await import(new URL('parts.js', WEB));
const { redraw, run } = await import(new URL('redraw.js', WEB));

/** Lets the page go on until it sleeps. Returns after how many frames. */
function untilAsleep() {
	let frames = 0;
	for (; asked.length && frames < 1000; frames++) {
		now += 16;
		for (const frame of asked.splice(0)) frame(now);
	}
	return frames;
}

test('each news of a player wakes a page that follows one, and no other page', () => {
	run(() => { redraw.isNeeded = false; }, () => {});
	parts.tell(['players', { all: [['a', 'Ann', 0, 640, 0, 0, 0]] }]);
	assert.ok(untilAsleep() < 1000);
	parts.tell(['players', { movedBy: [0, 50, 0, 0, 0, 0] }]);
	assert.equal(untilAsleep(), 0, 'nobody is followed');
	follow.start('a');
	assert.ok(untilAsleep() < 1000);
	parts.tell(['players', { movedBy: [0, 50, 0, 0, 0, 0] }]);
	assert.ok(untilAsleep() > 10, 'the camera has to go on');
	parts.tell(['players', { all: [] }]);
	assert.equal(follow.id, null, 'whoever is gone is let go');
});
