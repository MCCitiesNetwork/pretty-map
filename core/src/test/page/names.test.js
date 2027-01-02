// names.js on a page without a browser: who shows while the camera and the players move, and how long that keeps the page awake.
import assert from 'node:assert/strict';
import { registerHooks } from 'node:module';
import { test } from 'node:test';

const ROOT = new URL('../../../../', import.meta.url);
const WEB = new URL('core/src/main/resources/web/', ROOT), PLAYERS = '/page/players/';
const code = text => `data:text/javascript,${encodeURIComponent(text)}`;
const STUBS = {
	'../layers.js': code('export const isShown = () => true, isLeftOut = () => false; export function listLayers() {}'),
	'../view.js': code(''), './faces.js': code('export function showFace() {}'), './player-card.js': code('export function choose() {}'),
};
registerHooks({
	resolve: (name, context, next) => {
		const isPlayers = context.parentURL?.includes(PLAYERS);
		if (isPlayers && STUBS[name]) return { url: STUBS[name], shortCircuit: true };
		return next(isPlayers && name.startsWith('../') ? new URL(name.slice(3), WEB).href : name, context);
	},
});
let now = 1000, frames = new Map(), count = 0;
performance.now = () => now;
const element = () => ({ style: { setProperty() {} }, append() {}, after() {}, remove() {}, addEventListener() {}, classList: { toggle() {} }, offsetWidth: 40, children: [], dataset: {}, querySelectorAll: () => [] });
const made = [];
Object.assign(globalThis, { say: (n, e) => e, addEventListener() {}, innerWidth: 1000, innerHeight: 700, visualViewport: element(),
	requestAnimationFrame: f => { frames.set(++count, f); return count; },
	document: { querySelector: element, addEventListener() {}, createElement: tag => { const e = element(); if (tag === 'b') made.push(e); return e; } },
	matchMedia: () => ({ matches: false }), localStorage: { getItem: () => null, setItem() {} }, distanceFor: b => b, homeOf: () => [0, 0, 700, 0, 0] });
const { settings } = await import(new URL('settings.js', WEB));
const { Camera } = await import(new URL('camera.js', WEB));
const about = settings.about = { kind: 'land', sea: 62, middle: [0, 0], radius: 5000, start: [0, 0, 700, 0, 0] };
const flat = () => 64, camera = new Camera({ about, heights: { at: flat, atLeast: flat, keepAround() {} } });
globalThis.view = { canvas: element(), about, touch() {}, moving: null };
await import(new URL('platforms/paper/modules/players/src/main/resources/page/players/names.js', ROOT));
const { parts } = await import(new URL('parts.js', WEB));

/** One frame of the browser. When `at` is given, the camera is there and the city is drawn. */
function frame(x) {
	now += 16;
	const asked = [...frames.values()];
	frames.clear();
	if (x !== undefined) {
		camera.x = x;
		camera.aim(1000, 700);
		view.moving.draw(camera, now, null);
	}
	for (const f of asked) f(now);
}

test('somebody who walks into the picture shows there, also when the camera moved meanwhile', () => {
	Object.assign(camera, { x: 0, z: 0, d: 50, p: 0, r: 0 });
	frame(5000);
	const half = 5000 - camera.groundAt(0, 350, 1000, 700)[0];
	parts.tell(['players', { all: [['a', 'Ann', 0, 640, 0, 0, 0]] }]);
	for (let i = 0; i < 100; i++) frame();
	// She walks 5 blocks in this second, and the camera, far away until now, comes to where she walks into the picture
	parts.tell(['players', { movedBy: [0, 50, 0, 0, 0, 0] }]);
	for (let i = 0; i < 10; i++) frame();
	const stop = 3.7 + half;
	for (let i = 0; i < 10; i++) frame(5000 + (stop - 5000) * (i + 1) / 10);
	for (let i = 0; i < 200; i++) frame();
	const seen = made.at(-1);
	assert.equal(seen.hidden, false);
});

test('somebody who walks about outside of the picture keeps nobody awake', () => {
	Object.assign(camera, { x: 3000, z: 0 });
	parts.tell(['players', { movedBy: [0, 50, 0, 0, 0, 0] }]);
	frame(3000);
	for (let i = 0; i < 3; i++) frame();
	assert.equal(frames.size, 0);
	assert.ok(made.at(-1).hidden);
});
