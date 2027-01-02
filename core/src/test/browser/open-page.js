// Opens the page in Chrome for the tests beside this. Each file of them has a browser and a city of its own, so that several run at once.
import { after, afterEach, before, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { mkdirSync } from 'node:fs';
import path from 'node:path';
import { chromium } from 'playwright-core';
import { SmallMap } from './small-map.js';

export const PATIENCE = +process.env.MAP_PATIENCE || 30_000;
const PICTURES = path.resolve(import.meta.dirname, '../../../build/reports/browser');
/** Draws without a graphics chip, so that it is the same everywhere. */
const CHROME = { channel: 'chrome', args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader'] };
export const LARGE = { viewport: { width: 1000, height: 700 } }, PHONE = { viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true };

export const map = new SmallMap();
let browser;
/** What the test has open now, and what went wrong on it. */
export let page, errors;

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

/** A page with nothing on it yet, and a memory of its own. */
export async function openEmpty(screen = LARGE) {
	const context = await browser.newContext(screen);
	context.setDefaultTimeout(PATIENCE);
	page = await context.newPage();
}

/** From now on scripts of the page that fail count as errors. */
export const noteErrors = () => page.on('pageerror', error => errors.push(error.message));

/** @param place what stands in the address: x, z, distance, pitch and turn */
export async function open(place = '', screen = LARGE) {
	await openEmpty(screen);
	noteErrors();
	await page.goto(`${map.address}#${place}`);
	await settle();
}

/** Until all that belongs to the picture is in it. */
export const settle = () => page.waitForFunction(() => window.view?.isComplete() && view.busy() === 0 && view.faces() > 0);

/**
 * How light the picture is, from 0 to 255, which part of it lies on an edge between two colours, and which part is different
 * than when `rest` came back.
 */
export const look = isKept => page.evaluate(isKept => new Promise(done => {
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
export async function rest() {
	await page.waitForFunction(() => window.stats?.near > 0 && view.isComplete() && view.busy() === 0);
	await look(true);
	const until = Date.now() + PATIENCE;
	while ((await look(true)).changed > 0) assert.ok(Date.now() < until, 'the picture never stands still');
}

/** Opens the box with what changes how all of the map looks. */
export const openLook = () => page.getByRole('button', { name: 'Map look' }).click();

export const camera = () => page.evaluate(() => ({ x: view.cam.x, z: view.cam.z, distance: view.cam.d, pitch: view.cam.p, turn: view.cam.r }));

export async function isFine() {
	const { edges, error } = await look();
	// The sea and the sky are there without any town, but have none
	assert.ok(edges > .01, `there is hardly anything in the picture: ${edges}`);
	assert.equal(error, 0);
	assert.deepEqual(errors, []);
}
