// Opens the page in a real browser and uses it: ./gradlew browserTest. Never compares pictures, as every graphics chip draws a little
// differently, and never waits for a fixed time, only until something is there.
const { after, afterEach, before, beforeEach, test } = require('node:test'), assert = require('node:assert/strict'), { mkdirSync, readFileSync } = require('node:fs'), path = require('node:path');
const { chromium } = require('playwright-core'), { SmallMap } = require('./small-map.js');

const PATIENCE = +process.env.MAP_PATIENCE || 30_000;
const PICTURES = path.resolve(__dirname, '../../../build/reports/browser');
/** Draws without a graphics chip, so that it is the same everywhere. */
const CHROME = { channel: 'chrome', args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader'] };
const LARGE = { viewport: { width: 1000, height: 700 } }, PHONE = { viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true };

const map = new SmallMap();
let browser, page, errors;

before(async () => {
	[browser] = await Promise.all([chromium.launch(CHROME), map.start()]);
});

after(async () => {
	await browser?.close();
	await map.kill();
});

beforeEach(() => {
	errors = [];
});

afterEach(async ({ name, error }) => {
	if (error && page) {
		mkdirSync(PICTURES, { recursive: true });
		await page.screenshot({ path: `${PICTURES}/${name.replace(/\W+/g, '-')}.png` }).catch(() => { });
	}
	await page?.context().close();
	page = null;
});

/** @param place what stands in the address: x, z, distance, pitch and turn */
async function open(place = '', screen = LARGE) {
	const context = await browser.newContext(screen);
	context.setDefaultTimeout(PATIENCE);
	page = await context.newPage();
	page.on('pageerror', error => errors.push(error.message));
	await page.goto(`${map.address}#${place}`);
	await settle();
}

/** Until all that belongs to the picture is in it. */
const settle = () => page.waitForFunction(() => window.view?.isComplete() && view.busy() === 0 && view.faces() > 0);

/**
 * How light the picture is, from 0 to 255, which part of it lies on an edge between two colours, and which part is different
 * than when `rest` came back.
 */
const look = isKept => page.evaluate(isKept => new Promise(done => {
	const { gl, canvas, afterPicture } = view;
	const read = () => {
		afterPicture.splice(afterPicture.indexOf(read), 1);
		const { width, height } = canvas, pixels = new Uint8Array(width * height * 4);
		gl.readPixels(0, 0, width, height, gl.RGBA, gl.UNSIGNED_BYTE, pixels);
		const before = window.lastPicture ?? pixels;
		if (isKept) window.lastPicture = pixels;
		let light = 0, edges = 0, changed = 0;
		for (let i = 0; i < pixels.length; i += 4) {
			light += (pixels[i] + pixels[i + 1] + pixels[i + 2]) / 3;
			if ([0, 1, 2].some(k => Math.abs(pixels[i + 4 + k] - pixels[i + k]) > 8)) edges++;
			if ([0, 1, 2].some(k => Math.abs(before[i + k] - pixels[i + k]) > 8)) changed++;
		}
		done({ light: light / width / height, edges: edges / width / height, changed: changed / width / height, error: gl.getError() });
	};
	afterPicture.push(read);
	view.touch();
}), isKept);

/** Until the real blocks are in the picture, which come after rough ones, and nothing in it changes any more. */
async function rest() {
	await page.waitForFunction(() => window.stats?.near > 0 && view.isComplete() && view.busy() === 0);
	await look(true);
	const until = Date.now() + PATIENCE;
	while ((await look(true)).changed > 0) assert.ok(Date.now() < until, 'the picture never stands still');
}

const camera = () => page.evaluate(() => ({ x: view.cam.x, z: view.cam.z, distance: view.cam.d, pitch: view.cam.p, turn: view.cam.r }));

async function isFine() {
	const { edges, error } = await look();
	// The sea and the sky are there without any town, but have none
	assert.ok(edges > .01, `there is hardly anything in the picture: ${edges}`);
	assert.equal(error, 0);
	assert.deepEqual(errors, []);
}

test('the whole town is drawn', async () => {
	await open();
	await isFine();
	assert.equal(await page.title(), 'Small map');
	// With another chip the page finds out anew how much detail it can draw
	assert.match(await page.evaluate(() => localStorage.getItem('sharpness-chip')) ?? 'no name', /SwiftShader/);
});

test('what lies around the land never flickers while the camera moves', async () => {
	await open('0,0,300,47,-8');
	// Whole pictures without the open sea are so different that they can harm people
	const jumps = await page.evaluate(() => new Promise(done => {
		const { gl, canvas, cam, afterPicture } = view, { p, r } = cam, pixel = new Uint8Array(4);
		// It happened where nobody has been yet, and this town has no such land: as if the map were larger than what is drawn
		view.about.radius = 3000;
		let before, jumps = 0, i = 0;
		const move = () => Object.assign(cam, { r: r + i * .4, p: p + Math.sin(i / 13) * 12, d: 1147 * (1 + .25 * Math.sin(i / 8)) });
		const read = () => {
			gl.readPixels(canvas.width * .03, canvas.height * .6, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, pixel);
			const light = pixel[0] + pixel[1] + pixel[2];
			if (Math.abs(light - (before ?? light)) > 60) jumps++;
			before = light;
			if (++i === 120) {
				afterPicture.splice(afterPicture.indexOf(read), 1);
				done(jumps);
				return;
			}
			move();
			view.touch();
		};
		move();
		afterPicture.push(read);
		view.touch();
	}));
	assert.equal(jumps, 0);
	assert.deepEqual(errors, []);
});

test('blocks are drawn up close', async () => {
	await open('0,0,60,60,30');
	await rest();
	await isFine();
	// The picture is the same without WebAssembly, only later
	const runs = await Promise.all(page.workers().map(worker => worker.evaluate(async () => (await import(new URL('quick-faces.js', location.href))).isRunning())));
	assert.ok(runs.includes(true), 'faces are found the quick way');
});

/** The colour that most of the picture has. */
const mainColour = () => page.evaluate(() => new Promise(done => {
	const { gl, canvas, afterPicture } = view;
	const read = () => {
		afterPicture.splice(afterPicture.indexOf(read), 1);
		const { width, height } = canvas, pixels = new Uint8Array(width * height * 4), found = new Map();
		gl.readPixels(0, 0, width, height, gl.RGBA, gl.UNSIGNED_BYTE, pixels);
		for (const pixel of new Uint32Array(pixels.buffer)) found.set(pixel, (found.get(pixel) ?? 0) + 1);
		const [[most]] = [...found].sort((a, b) => b[1] - a[1]);
		done([most & 255, most >> 8 & 255, most >> 16 & 255]);
	};
	afterPicture.push(read);
	view.touch();
}));

test('flat land is as light in rough cells as in real blocks', async () => {
	// From straight above, where most of the picture is the ground
	await open('0,0,150,0,0');
	await rest();
	const real = await mainColour();
	await page.evaluate(() => { view.sharp = .5; view.touch(); });
	await page.waitForFunction(() => window.stats.near === 0 && view.isComplete() && view.busy() === 0);
	const rough = await mainColour();
	// Cells have five bits of each colour, so they can be half a step of these away
	assert.ok(rough.every((part, i) => Math.abs(part - real[i]) <= 5), `${rough} instead of ${real}`);
	assert.deepEqual(errors, []);
});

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
	const x = page.getByRole('textbox', { name: 'X' }), z = page.getByRole('textbox', { name: 'Z' });
	const isThere = (x, z) => page.waitForFunction(([x, z]) => Math.floor(view.cam.x) === x && Math.floor(view.cam.z) === z, [x, z]);
	await x.click();
	await page.keyboard.type('-40');
	await page.keyboard.press('Tab');
	await page.keyboard.type('25');
	await page.keyboard.press('Enter');
	await isThere(-40, 25);
	assert.equal((await camera()).distance, 150);
	// Both at once, as the map copies them
	await z.fill('12 ~ -30');
	await z.press('Enter');
	await isThere(12, -30);
	const saysAgain = () => page.waitForFunction(() => document.querySelector('#where [name=x]').value === '12');
	await saysAgain();
	// Nonsense moves nothing, and is gone afterwards
	await x.fill('home');
	await x.press('Enter');
	await x.press('Escape');
	await saysAgain();
	await isThere(12, -30);
	assert.deepEqual(errors, []);
});

test('somebody flies freely, shows others the very same picture, and comes back', async () => {
	await open('0,0,150,60,0');
	const { distance } = await camera();
	await page.getByRole('button', { name: 'Fly' }).click();
	await page.waitForFunction(() => view.cam.flight && location.search.split(',').length === 6);
	const typed = page.getByRole('textbox', { name: 'X' }), height = () => page.evaluate(() => view.cam.flight.height), before = await height();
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
	await page.getByRole('button', { name: '3D' }).click();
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

test('it gets dark at night', async () => {
	await open('0,0,200,30,0');
	const { light } = await look();
	await page.getByRole('button', { name: 'Layers' }).click();
	await page.getByRole('button', { name: 'Night' }).click();
	await page.waitForFunction(() => view.relief);
	await isFine();
	const dark = await look();
	assert.ok(dark.light < light * .7, `${dark.light} is not much darker than ${light}`);
});

test('the grid lies on the borders of the maps in the game', async () => {
	// Near a corner of four of them, west and north of 0
	await open('-50,-80,90,0,0');
	await rest();
	await page.getByRole('button', { name: 'Layers' }).click();
	await page.getByRole('button', { name: 'Grid of in-game maps' }).click();
	await page.waitForFunction(() => view.relief);
	await isFine();
	const { changed, away } = await page.evaluate(() => new Promise(done => {
		const { gl, canvas, afterPicture, cam } = view;
		const read = () => {
			afterPicture.splice(afterPicture.indexOf(read), 1);
			const { width, height } = canvas, pixels = new Uint8Array(width * height * 4), before = window.lastPicture;
			gl.readPixels(0, 0, width, height, gl.RGBA, gl.UNSIGNED_BYTE, pixels);
			const { left, top } = cam.toScreen(-64, cam.y + 64, -64, width, height);
			let changed = 0, away = 0;
			for (let i = 0; i < pixels.length; i += 4) {
				if ([0, 1, 2].every(k => Math.abs(before[i + k] - pixels[i + k]) <= 8)) continue;
				changed++;
				const x = i / 4 % width + .5, y = height - Math.floor(i / 4 / width) - .5;
				if (Math.min(Math.abs(x - left), Math.abs(y - top)) > 5) away++;
			}
			done({ changed, away });
		};
		afterPicture.push(read);
		view.touch();
	}));
	assert.ok(changed > 1000, `only ${changed} pixels belong to lines`);
	assert.ok(away < changed * .05, `${away} of ${changed} pixels lie elsewhere`);
});

/** Builds a tower beside the middle of the picture, and waits until its height is known and it is in the picture. */
async function seeTower(x, z) {
	const { height, before } = await page.evaluate(([x, z]) => ({ height: view.heightAt(x, z, 0), before: window.lastPicture }), [x + 6, z + 6]);
	assert.ok(before);
	map.build(x, z);
	await page.waitForFunction(([x, z, height]) => view.heightAt(x, z, 0) > height + 20, [x + 6, z + 6, height]);
	const until = Date.now() + PATIENCE;
	while ((await look()).changed < .02) assert.ok(Date.now() < until, 'the tower is not in the picture');
	await settle();
	await isFine();
}

test('an open page follows the settings', async () => {
	await open('0,0,200,50,0');
	// What the page has found out itself. This town has no sea, so it is made up
	await page.evaluate(() => { view.about.water = [.1, .2, .3]; });
	map.set({ title: 'Another name', 'only-flat': true, 'time-of-day': 'night' });
	await page.waitForFunction(() => document.title === 'Another name');
	await page.waitForFunction(() => view.cam.p === 0);
	assert.equal(await page.locator('#solid').isHidden(), true);
	await page.getByRole('button', { name: 'Layers' }).click();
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
	const context = await browser.newContext({ ...LARGE, colorScheme: 'dark' });
	page = await context.newPage();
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
	await isSearch('Search');
	map.set({ messages: { language: 'de', page: { search: 'Suche', layers: 'Ebenen', measure: '<b>Messen</b>', 'sea-level': 'Meer', blocks: 'Blöcke' } } });
	// It loads anew, not all pages at once
	await isSearch('Suche');
	assert.equal(await page.evaluate(() => document.documentElement.lang), 'de');
	await page.waitForFunction(() => window.view?.relief !== undefined || document.querySelector('#time'));
	await page.getByRole('button', { name: 'Ebenen' }).click();
	await page.getByText('Meer', { exact: true }).waitFor();
	await page.locator('#ruler').click();
	assert.equal(await page.locator('#measure strong').textContent(), '<b>Messen</b>');
	assert.equal(await page.locator('#measure dd').first().textContent(), '0 Blöcke');
	assert.equal(await page.locator('#measure dt').first().textContent(), 'Length');
	map.set({});
	await isSearch('Search');
});

test('open pages follow the limits and layers of the owner', async () => {
	await open('0,0,200,70,0');
	map.set({ steepest: 40, layers: { ':sea': { show: 'never' }, ':lines': { name: 'Steps', order: -1 }, 'test:places': { name: 'Sights' } } });
	await page.waitForFunction(() => view.cam.p === 40);
	await page.getByRole('button', { name: 'Layers' }).click();
	await page.waitForFunction(() => [...document.querySelectorAll('#layers button[data-id]')].map(button => button.textContent).join()
		=== 'Steps,Claims,Sights,Grid of in-game maps,Height colours');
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
	await page.locator('#layers', { hasText: 'Sea level' }).waitFor();
	assert.deepEqual(errors, []);
});

/** The examples in docs/own-page.md, by the names that stand in their first lines. */
const examples = () => Object.fromEntries([...readFileSync(path.resolve(__dirname, '../../../docs/own-page.md'), 'utf8')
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
	await page.getByRole('button', { name: 'Layers' }).click();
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
	page = await (await browser.newContext(LARGE)).newPage();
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
	page = await (await browser.newContext(LARGE)).newPage();
	const lost = page.waitForEvent('requestfailed', request => request.url().includes('never.js'));
	await openWith({ 'extra.js': 'import "https://127.0.0.1:1/never.js";' }, place);
	await lost;
	await settle();
	await isFine();
	assert.equal(await page.evaluate(() => sessionStorage.getItem('again')), null);
});

test('what is built shows at once', async () => {
	await open('30,60,150,50,0');
	await rest();
	await seeTower(60, 60);
});

test('a claim is painted onto whatever stands there, however high it is', async () => {
	map.build(-100, 0);
	// Straight down onto the roof
	await open('-94,6,60,0,0');
	await page.waitForFunction(() => view.heightAt(-94, 6, 0) > 20);
	await rest();
	const roof = () => page.evaluate(() => new Promise(done => {
		const { gl, canvas, afterPicture } = view, read = () => {
			afterPicture.splice(afterPicture.indexOf(read), 1);
			const pixel = new Uint8Array(4);
			gl.readPixels(canvas.width / 2 + 20, canvas.height / 2 + 20, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, pixel);
			done([...pixel].slice(0, 3));
		};
		afterPicture.push(read);
		view.touch();
	}));
	const bare = await roof(), wanted = bare.map((part, i) => part / 2 + (i ? 0 : 127.5));
	await page.getByRole('button', { name: 'Layers' }).click();
	await page.getByRole('button', { name: 'Claims' }).click();
	const until = Date.now() + PATIENCE;
	for (let now = bare; now.some((part, i) => Math.abs(part - wanted[i]) > 6); now = await roof()) assert.ok(Date.now() < until, `the roof is ${now} instead of ${wanted}`);
	await page.keyboard.press('Escape');
	await page.mouse.click(520, 330);
	await page.locator('#card', { hasText: 'Old Mill' }).waitFor();
	await isFine();
});

test('the page goes on after the server was killed', async () => {
	await open('-30,60,150,50,0');
	await rest();
	await map.kill();
	await map.start();
	await seeTower(-60, 60);
});

test('files that were made smaller show the same, and what is built there as well', async () => {
	// The start after the last test has packed them. The browser reads no other file in this format
	const guessed = page => page.waitForResponse(async answer => /\/0\/0_-1\.gz/.test(answer.url()) && (await answer.body()).subarray(0, 4).toString() === 'LMG1');
	const context = await browser.newContext(LARGE);
	page = await context.newPage();
	page.on('pageerror', error => errors.push(error.message));
	const isRead = guessed(page);
	await page.goto(`${map.address}#30,-60,150,50,0`);
	await settle();
	await isRead;
	await rest();
	await isFine();
	await seeTower(60, -60);
});

test('all of it fits on a phone', async () => {
	await open('', PHONE);
	await page.getByRole('button', { name: 'Layers' }).tap();
	await page.locator('#layers').waitFor();
	const outside = await page.evaluate(() => [...document.querySelectorAll('#panel, #camera, #panel button, #camera button')].filter(part => part.offsetParent).filter(part => {
		const { left, right, top, bottom } = part.getBoundingClientRect();
		return left < 0 || top < 0 || right > innerWidth || bottom > innerHeight;
	}).map(part => part.outerHTML.slice(0, 80)));
	assert.deepEqual(outside, []);
	assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
	await isFine();
});
