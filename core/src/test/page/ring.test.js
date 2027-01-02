// That the card of a link opens however soon it is there. A mistake on the way would also leave out the panel, whose script needs the card.
import assert from 'node:assert/strict';
import { test } from 'node:test';

const ring = { hidden: true, style: {}, dataset: {}, children: [], classList: { toggle() { } }, querySelectorAll: () => [], addEventListener() { } };
Object.assign(globalThis, { say: (name, english) => english, addEventListener() { }, requestAnimationFrame: () => 0, visualViewport: ring, innerWidth: 1000, innerHeight: 700,
	document: { querySelector: () => ring, createElement: () => ({ ...ring }), addEventListener() { } }, matchMedia: () => ({ matches: false }), homeOf: () => [0, 0, 100, 0, 0] });
const { Camera } = await import('../../main/resources/web/camera.js');
const { showRing } = await import('../../main/resources/web/ring.js');

test('a ring waits for the first picture', () => {
	const cam = new Camera({ about: { kind: 'land', sea: 62, middle: [0, 0], radius: 5000, start: [0, 0, 100, 0, 0] }, heights: { at: () => 64, atLeast: () => 64, keepAround() { } } });
	globalThis.view = { cam, afterPicture: [], heightAt: () => 0 };
	showRing([12, -30]);
	assert.equal(ring.hidden, true);
	cam.aim(innerWidth, innerHeight);
	view.afterPicture.forEach(draw => draw());
	assert.match(ring.style.transform, /^translate\(\d+px, \d+px\)$/);
	assert.equal(ring.hidden, false);
});
