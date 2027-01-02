// When a planet becomes a ball. Without a browser: node --test src/test/page/
import assert from 'node:assert/strict';
import { test } from 'node:test';

/** A page that has everything and shows nothing: the globe asks the list of layers whether it is on. */
const nothing = new Proxy(() => nothing, { get: (_, name) => name === Symbol.iterator ? [][Symbol.iterator].bind([]) : name === Symbol.toPrimitive ? () => '' : nothing });
Object.assign(globalThis, { document: nothing, addEventListener() { }, location: { search: '' }, matchMedia: () => ({ matches: false }) });
const { radiusOf, roundness } = await import('../../main/resources/web/globe.js');

const PLANET = { globe: 'whole', middle: [0, 0], radius: 2000, half: [2000, 1000] };
const roundAt = (share, z) => roundness({ x: 0, z, d: share * radiusOf(PLANET), farthest: 5000 }, PLANET);

test('close to a pole a planet is a closed ball before one sees over it', () => {
	for (const z of [-950, -800, 800, 950]) assert.equal(roundAt(.36, z), 1);
	assert.ok(roundAt(.36, 0) < .7, 'elsewhere it stays flat for longer');
	assert.equal(roundAt(.71, 0), 1);
	for (const z of [0, 950]) assert.equal(roundAt(.14, z), 0, 'and close to the ground it is flat everywhere');
});

test('on the way to a pole it only gets rounder, without a jump', () => {
	let last = roundAt(.36, 0);
	for (let z = 10; z <= 1000; z += 10) {
		const now = roundAt(.36, z);
		assert.ok(now >= last && now - last < .03, `from ${last} to ${now} at ${z}`);
		last = now;
	}
});

test('a page that came before its worlds were open may still curve', async () => {
	const mayCurveWith = async worlds => {
		globalThis.known = { about: { worlds } };
		try { return (await import(`../../main/resources/web/globe.js?worlds=${JSON.stringify(worlds)}`)).mayCurve; } finally { delete globalThis.known; }
	};
	assert.equal(await mayCurveWith([]), true, 'nobody knows yet which worlds there will be');
	assert.equal(await mayCurveWith([{ globe: 'whole' }]), true);
	assert.equal(await mayCurveWith([{}]), false, 'a flat world need not load anything for it');
});
