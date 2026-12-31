// When the list of layers has the switch for text displays, and what it does.
import assert from 'node:assert/strict';
import { beforeEach, test } from 'node:test';

/** As much of an element as the list and the panel ask for. */
const element = more => ({ children: [], dataset: {}, attributes: {}, textContent: '', listeners: {},
	setAttribute(name, value) { this.attributes[name] = String(value); }, getAttribute(name) { return this.attributes[name]; },
	addEventListener() { }, querySelector: () => element(), querySelectorAll: () => [], replaceChildren(...all) { this.children = all; }, ...more });
const list = element({ id: 'layers' }), opener = element({ attributes: { 'aria-controls': 'layers' } });
const panel = element({ querySelectorAll: () => [opener] });
Object.assign(globalThis, { say: (name, english) => english, addEventListener() { }, requestAnimationFrame() { }, wear() { }, innerWidth: 1000, innerHeight: 700, visualViewport: element(),
	document: { querySelector: name => ({ '#layers': list, '#panel': panel })[name] ?? element(), createElement: () => element(), addEventListener() { } } });
const { areTextsShown } = await import('../../main/resources/web/text-layer.js');
const { settings } = await import('../../main/resources/web/settings.js');
const { redraw } = await import('../../main/resources/web/redraw.js');

const CITY = { id: 'city', displayTexts: 7 }, NETHER = { id: 'nether', displayTexts: 7 };
const names = () => list.children.map(button => button.textContent);
const press = () => list.children[0].onclick();

beforeEach(() => {
	settings.about = {};
	areTextsShown({ id: 'none', displayTexts: 0 }, false);
});

test('the switch comes with the first text and stays in that world', () => {
	assert.equal(areTextsShown(CITY, false), false);
	assert.deepEqual(names(), [], 'there is nothing to switch on');
	areTextsShown(CITY, true);
	assert.deepEqual(names(), ['Text displays']);
	areTextsShown(CITY, false);
	assert.deepEqual(names(), ['Text displays'], 'it does not come and go with each move of the camera');
	areTextsShown(NETHER, false);
	assert.deepEqual(names(), [], 'another world has none');
});

test('the owner can show them at first or never, and keep them on the server', () => {
	settings.about = { layers: { ':texts': { show: 'at-first' } } };
	assert.equal(areTextsShown(CITY, true), true);
	settings.about = { layers: { ':texts': { show: 'never' } } };
	settings.changed();
	assert.equal(areTextsShown(CITY, true), false);
	assert.deepEqual(names(), []);
	assert.equal(areTextsShown({ ...CITY, displayTexts: 0 }, true), false);
	assert.deepEqual(names(), [], 'the page gets no texts at all');
});

test('texts show only once somebody wants them', () => {
	assert.equal(areTextsShown(CITY, true), false);
	redraw.isNeeded = false;
	press();
	assert.ok(redraw.isNeeded, 'the picture is another one');
	assert.equal(areTextsShown(CITY, true), true);
	assert.equal(list.children[0].attributes['aria-pressed'], 'true');
	press();
	assert.equal(areTextsShown(CITY, true), false);
});
