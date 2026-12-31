// What the page draws, in a real browser: ./gradlew browserTest. Never compares pictures, as every graphics chip draws a little
// differently, and never waits for a fixed time, only until something is there.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { PATIENCE, errors, isFine, look, map, noteErrors, open, openEmpty, page, rest, settle } from './open-page.js';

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
	await openEmpty();
	noteErrors();
	const isRead = guessed(page);
	await page.goto(`${map.address}#30,-60,150,50,0`);
	await settle();
	await isRead;
	await rest();
	await isFine();
	await seeTower(60, -60);
});
