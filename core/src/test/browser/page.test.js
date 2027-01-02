// What somebody does with the page, and what its owner may change, in a real browser: ./gradlew browserTest. Never waits for a fixed
// time, only until something is there.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import path from 'node:path';
import { LARGE, PATIENCE, PHONE, camera, errors, isFine, look, map, noteErrors, open, openEmpty, openLook, page, rest, settle } from './open-page.js';

test('buttons zoom and tilt', async () => {
	await open();
	const first = await camera();
	await page.getByRole('button', { name: 'Zoom in' }).click();
	await page.waitForFunction(distance => view.cam.d < distance * .8, first.distance);
	await page.getByRole('button', { name: '3D' }).click();
	await page.waitForFunction(pitch => view.cam.p > pitch + 20, first.pitch);
	await settle();
	await isFine();
});

test('the mouse moves the map', async () => {
	await open('0,0,150,0,0');
	const first = await camera();
	await page.mouse.move(500, 350);
	await page.mouse.down();
	await page.mouse.move(400, 300, { steps: 5 });
	await page.mouse.up();
	await page.waitForFunction(({ x, z }) => view.cam.x > x + 5 && view.cam.z > z + 5, first);
	await settle();
	await isFine();
});

test('a pinch on the touchpad of a Mac zooms in Safari as well', async () => {
	await open('0,0,300,0,0');
	const first = await camera();
	const pinch = (kind, scale) => page.evaluate(([kind, scale]) => document.querySelector('canvas').dispatchEvent(
		Object.assign(new Event(kind, { bubbles: true, cancelable: true }), { scale, clientX: 500, clientY: 350 })), [kind, scale]);
	await pinch('gesturestart', 1);
	for (const scale of [1.2, 1.5, 2]) await pinch('gesturechange', scale);
	assert.ok(Math.abs((await camera()).distance - first.distance / 2) < 1);
	// A second one goes on from there
	await pinch('gestureend', 2);
	await pinch('gesturestart', 1);
	await pinch('gesturechange', .5);
	assert.ok(Math.abs((await camera()).distance - first.distance) < 1);
	assert.deepEqual(errors, []);
});

test('typed coordinates bring the map there', async () => {
	await open('0,0,150,0,0');
	const search = page.locator('#bar input');
	const isThere = (x, z) => page.waitForFunction(([x, z]) => Math.floor(view.cam.x) === x && Math.floor(view.cam.z) === z, [x, z]);
	// As people write them, and as the map copies them
	for (const [typed, x, z] of [['-40 25', -40, 25], ['12 ~ -30', 12, -30]]) {
		await search.fill(typed);
		await search.press('Enter');
		await isThere(x, z);
	}
	await page.locator('#card', { hasText: 'This place' }).waitFor();
	assert.deepEqual(errors, []);
});

test('a link opens the card of its place, and the way back leads out of the card', async () => {
	await openEmpty();
	noteErrors();
	await page.goto(`${map.address}?at=0,0,150,0,0&show=12,-30`);
	await settle();
	const card = page.locator('#card', { hasText: 'This place' });
	await card.waitFor();
	assert.match(await page.locator('#place').textContent(), /12.*-30/);
	assert.ok(!page.url().includes('show='), 'the address is not about that place for good');
	await page.keyboard.press('Escape');
	await card.waitFor({ state: 'hidden' });
	await page.mouse.click(300, 600);
	await page.locator('#card').waitFor();
	await page.goBack();
	await page.locator('#card').waitFor({ state: 'hidden' });
	await page.locator('#layers').waitFor();
	// A link to another place on the same page works while a card is open
	await page.mouse.click(300, 600);
	await page.locator('#card').waitFor();
	await page.evaluate(() => {
		location.hash = '#40,-30,200,48,0';
	});
	await page.waitForFunction(() => Math.hypot(view.cam.x - 40, view.cam.z + 30) < 1);
	await page.locator('#card').waitFor({ state: 'hidden' });
	await isFine();
});

test('somebody flies freely, shows others the very same picture, and comes back', async () => {
	await open('0,0,150,60,0');
	const { distance } = await camera();
	await openLook();
	await page.getByRole('button', { name: 'Free flight' }).click();
	await page.waitForFunction(() => view.cam.flight && location.search.split(',').length === 6);
	await page.locator('#steer').waitFor();
	const typed = page.locator('#bar input'), height = () => page.evaluate(() => view.cam.flight.height), before = await height();
	await page.keyboard.down('Shift');
	await page.waitForFunction(before => view.cam.flight.height < before - 10, before);
	await page.keyboard.up('Shift');
	// With the last key the address says where that ended
	await page.waitForFunction(() => Math.abs(location.search.split(',').at(-1) - view.cam.flight.height) < .06);
	const { x, z } = await camera(), low = await height();
	await typed.click();
	await page.keyboard.type('w');
	await rest();
	assert.deepEqual([(await camera()).z, await height()], [z, low]);
	await typed.press('Escape');
	await page.goto('about:blank');
	await page.goBack();
	await settle();
	const again = await camera();
	assert.ok(Math.hypot(again.x - x, again.z - z, await height() - low) < .2, 'the link leads elsewhere');
	await isFine();
	await page.getByRole('button', { name: 'Leave flight' }).click();
	await page.waitForFunction(() => !view.cam.flight);
	const back = await camera();
	assert.ok(Math.hypot(back.x, back.z) < distance, `it ends far away from there: ${back.x}, ${back.z}`);
	await isFine();
});

test('a search finds a marker and shows what it is', async () => {
	await open();
	await page.locator('#bar input').fill('town');
	await page.locator('#search button', { hasText: 'Town Hall' }).click();
	await page.locator('#card', { hasText: 'Open every day' }).waitFor();
	assert.deepEqual(errors, []);
});

test('a click on a marker shows what it is', async () => {
	await open('0,0,200,0,0');
	// Its name comes a little after the land
	await page.waitForFunction(() => view.overlay);
	const until = Date.now() + PATIENCE;
	while (await page.locator('#card').isHidden()) {
		assert.ok(Date.now() < until, 'no click opened it');
		await page.mouse.click(500, 350);
		await look();
	}
	await page.locator('#card', { hasText: 'Town Hall' }).waitFor();
	assert.deepEqual(errors, []);
});

test('an open page follows the settings', async () => {
	await open('0,0,200,50,0');
	// What the page has found out itself. This town has no sea, so it is made up
	await page.evaluate(() => { view.about.water = [.1, .2, .3]; });
	map.set({ title: 'Another name', 'only-flat': true, 'time-of-day': 'night' });
	await page.waitForFunction(() => document.title === 'Another name');
	await page.waitForFunction(() => view.cam.p === 0);
	assert.equal(await page.locator('#solid').isHidden(), true);
	await openLook();
	await page.locator('#time [aria-pressed=true]', { hasText: 'Night' }).waitFor();
	await page.waitForFunction(() => view.relief);
	// Without lamps there is only the day, whatever else is set
	assert.deepEqual(await page.evaluate(() => view.about.water), [.1, .2, .3], 'the sea keeps its colour');
	map.set({ 'time-of-day': 'night', night: false });
	await page.locator('#time').waitFor({ state: 'hidden' });
	await page.waitForFunction(() => !view.relief);
	map.set({});
	await page.waitForFunction(() => document.title === 'Small map' && !document.querySelector('#time').hidden);
	assert.equal(await page.locator('#solid').isVisible(), true);
	await isFine();
});

test('the very first picture looks as the owner wants it', async () => {
	map.set({ theme: 'light', 'accent-colour': '#7a2cc0', hide: ['search', 'zoom'] });
	await openEmpty({ ...LARGE, colorScheme: 'dark' });
	// None of the scripts is there yet
	await page.route('**/*.js', route => route.abort());
	const read = () => page.evaluate(() => {
		const look = getComputedStyle(document.documentElement), isSeen = part => document.querySelector(part).checkVisibility();
		return { box: look.getPropertyValue('--box'), action: look.getPropertyValue('--action'), search: isSeen('#bar input'), zoom: isSeen('[data-zoom]') };
	});
	const until = Date.now() + PATIENCE;
	do await page.goto(map.address);
	while ((await read()).search && Date.now() < until);
	assert.deepEqual(await read(), { box: '#fff', action: '#7a2cc0', search: false, zoom: false });
	map.set({});
});

test('the page speaks as the owner wants it, and never reads that as HTML', async () => {
	await open('0,0,200,0,0');
	const isSearch = placeholder => page.locator(`#bar input[placeholder="${placeholder}"]`).waitFor();
	await isSearch('Search places, 120 -40');
	// Pages load anew within ten seconds, each at a moment of its own. This one does so at once
	const hurry = () => { Math.random = () => 0; };
	await page.addInitScript(hurry);
	await page.evaluate(hurry);
	map.set({ messages: { language: 'de', page: { 'search-hint': 'Orte suchen', 'map-look': 'Aussehen', measure: '<b>Messen</b>', 'sea-level': 'Meer', blocks: 'Blöcke' } } });
	await isSearch('Orte suchen');
	assert.equal(await page.evaluate(() => document.documentElement.lang), 'de');
	await page.waitForFunction(() => window.view?.relief !== undefined || document.querySelector('#time'));
	await page.getByRole('button', { name: 'Aussehen' }).click();
	await page.getByText('Meer', { exact: true }).waitFor();
	await page.locator('#ruler').click();
	assert.equal(await page.locator('#measure strong').textContent(), '<b>Messen</b>');
	assert.equal(await page.locator('#measure dd').first().textContent(), '0 Blöcke');
	assert.equal(await page.locator('#measure dt').first().textContent(), 'Length');
	map.set({});
	await isSearch('Search places, 120 -40');
});

test('open pages follow the limits and layers of the owner', async () => {
	await open('0,0,200,70,0');
	map.set({ steepest: 40, layers: { ':sea': { show: 'never' }, ':lines': { name: 'Steps', order: -1 }, 'test:places': { name: 'Sights' } } });
	await page.waitForFunction(() => view.cam.p === 40);
	await openLook();
	await page.waitForFunction(() => ['#layers', '#over'].map(list => [...document.querySelectorAll(`${list} > button`)].map(button => button.textContent).join()).join('|')
		=== 'Claims,Sights|Steps,Grid of in-game maps,Height colours');
	await page.getByRole('button', { name: '2D' }).click();
	await page.waitForFunction(() => view.cam.p === 0);
	await page.getByRole('button', { name: '3D' }).click();
	await page.waitForFunction(() => view.cam.p === 40);
	// It has arrived, so nothing is drawn any more
	await page.evaluate(() => {
		window.lastDrawn = performance.now();
		view.afterPicture.push(() => { window.lastDrawn = performance.now(); });
	});
	await page.waitForFunction(() => performance.now() - window.lastDrawn > 1000);
	map.set({});
	await page.locator('#over', { hasText: 'Sea level' }).waitFor();
	assert.deepEqual(errors, []);
});

/** The examples in docs/own-page.md, by the names that stand in their first lines. */
const examples = () => Object.fromEntries([...readFileSync(path.resolve(import.meta.dirname, '../../../../docs/own-page.md'), 'utf8')
	.matchAll(/^```\w+\n((?:<!--|\/\*|\/\/) (\S+)[^]*?)^```$/gm)].map(([, text, name]) => [name, text]));

test('an open page takes what its owner has written, as the docs say', async t => {
	t.after(takeBack);
	await open('0,0,200,50,0');
	const { 'style.css': style, ...files } = examples();
	assert.equal(Object.keys(files).length, 6);
	map.write({ ...files, 'own/castle.svg': '<svg xmlns="http://www.w3.org/2000/svg" width="20" height="20"/>' });
	map.set({ 'style.css': style });
	// It loads anew by itself, and then again only when something is different
	await page.getByRole('button', { name: 'Rules' }).click();
	await page.getByText('Do not build within 10 blocks').waitFor();
	await page.waitForFunction(() => document.querySelector('#hello img').naturalWidth === 20);
	await page.evaluate(() => { window.isSame = true; });
	map.set({ 'style.css': style, title: 'Another name' });
	await page.waitForFunction(() => document.title === 'Another name');
	await page.getByRole('button', { name: 'To the castle' }).click();
	await page.waitForFunction(() => Math.abs(view.cam.x - 40) < 1 && Math.abs(view.cam.z + 25) < 1 && Math.abs(view.cam.d - 150) < 1);
	await page.mouse.click(700, 350);
	await page.waitForFunction(() => /^-?\d+ -?\d+ -?\d+$/.test(document.querySelector('#clicked').textContent));
	await page.getByRole('button', { name: 'Back', exact: true }).click();
	await page.getByRole('button', { name: 'Castle button' }).click();
	await page.locator('#hello').waitFor({ state: 'hidden' });
	await page.evaluate(() => view.enter(view.about.id, [5, 6, 300, 0, 0]));
	assert.deepEqual([await camera(), await page.evaluate(() => view.about.name)], [{ x: 5, z: 6, distance: 300, pitch: 0, turn: 0 }, 'Town']);
	assert.equal(await page.evaluate(() => window.isSame), true);
	assert.equal(await page.evaluate(() => document.compatMode), 'CSS1Compat');
	assert.deepEqual(errors, []);
	takeBack();
	await page.waitForFunction(() => window.view && !document.querySelector('#hello'));
	await settle();
	await isFine();
});

/** Gives the page these files of its owner, and opens it once it has them. */
async function openWith(files, place = '') {
	map.write(files);
	map.set({});
	const until = Date.now() + PATIENCE, names = JSON.stringify(Object.keys(files));
	while (!(await (await fetch(map.address)).text()).includes(names)) assert.ok(Date.now() < until, 'the page never gets them');
	await page.goto(map.address + place);
}

const takeBack = () => {
	map.write({});
	map.set({});
};

test('a mistake in a file of the owner leaves a way to the map', async t => {
	t.after(takeBack);
	const place = '?at=0,0,200,50,0';
	await openEmpty();
	await openWith({ 'camera.js': 'export class Camera {', 'extra.js': 'import "https://127.0.0.1:1/never.js";' }, place);
	await page.locator('#sorry', { hasText: 'camera.js, extra.js' }).waitFor();
	await page.getByRole('button', { name: 'Open it without them' }).click();
	await settle();
	assert.equal((await camera()).distance, 200);
	// Nor does it go back to the others, once it has heard of them
	const seen = await page.evaluate(() => new Promise(done => {
		const news = new EventSource('live?world=town');
		news.addEventListener('page', ({ data }) => done([data, sessionStorage.getItem('page')]));
	}));
	assert.equal(seen[0], seen[1]);
	assert.match(page.url(), /page=built-in/);
	await isFine();
	// Without its workers the page starts, but there is nothing on it
	await page.goto('about:blank');
	await openWith({ 'mesh-cells.js': 'export const a = ;' });
	await page.locator('#sorry', { hasText: 'mesh-cells.js' }).waitFor();
	// The map does not need extra.js, so it shows without it, and does not open again to get it
	await page.context().close();
	await openEmpty();
	const lost = page.waitForEvent('requestfailed', request => request.url().includes('never.js'));
	await openWith({ 'extra.js': 'import "https://127.0.0.1:1/never.js";' }, place);
	await lost;
	await settle();
	await isFine();
	assert.equal(await page.evaluate(() => sessionStorage.getItem('again')), null);
});

test('all of it fits on a phone', async () => {
	await open('', PHONE);
	const height = () => page.locator('#panel').evaluate(panel => panel.offsetHeight), low = await height();
	assert.ok(low < 200, `the panel covers ${low} pixels of the map`);
	await page.locator('#grip').tap();
	await page.waitForFunction(low => document.querySelector('#panel').offsetHeight > low * 2, low);
	await openLook();
	const outside = await page.evaluate(() => [...document.querySelectorAll('#panel, #camera, #look, #start button, #look button, #camera button')].filter(part => part.checkVisibility()).filter(part => {
		const { left, right, top, bottom } = part.getBoundingClientRect();
		return left < 0 || top < 0 || right > innerWidth || bottom > innerHeight;
	}).map(part => part.outerHTML.slice(0, 80)));
	assert.deepEqual(outside, []);
	assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
	await isFine();
});
