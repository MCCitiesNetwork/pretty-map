// The 3D view of the city. Puts the parts together and draws a picture whenever something changed.
import { Blocks } from './blocks.js';
import { Camera } from './camera.js';
import { Chooser } from './choose.js';
import { City } from './city.js';
import { Controls } from './controls.js';
import { Fader } from './fade.js';
import { Film } from './film.js';
import { GLOBE } from './globe.js';
import { chipOf, openGraphics, reopenWhenLost, whenSeen } from './graphics.js';
import { Hidden } from './hidden.js';
import { forNow } from './keep.js';
import { isLeftOut, isShown, toggle } from './layers.js';
import { lead } from './lead.js';
import { listen } from './news.js';
import { Painter, startPainter } from './painter.js';
import { parts } from './parts.js';
import { Pieces } from './pieces.js';
import { redraw, run, touch, wake } from './redraw.js';
import { settings } from './settings.js';
import { Sharpness } from './sharpness.js';
import { travel } from './travel.js';
import { addressOf, listWorlds, lookOf, readAddress, readShown } from './worlds.js';

/** A page around the view may set this: it is told before and after each picture, and keeps its own address. */
const app = window.embedded;
const canvas = document.querySelector('#c'), globeButton = document.querySelector('#globe');
const gl = openGraphics(canvas), chip = chipOf(gl);
const PLACE = ['x', 'z', 'd', 'p', 'r'];
/** Sharper than two pixels per point nobody can see. */
const measuring = { density: 2 };
/** While the picture moves: every so many frames. */
const LOOK_AHEAD_EVERY = 8;
/** How long the first frame after a rest counts. The rest itself would make everything begin with a jump. */
const FIRST_MS = 16;
/** Over so many milliseconds open pages load anew when there are other worlds. */
const SPREAD = 10_000;

/** Somebody who is gone for so many milliseconds did not only look at another page for a moment. */
const AWAY = 5000;

let hasDrawn = false;
const rememberPlace = () => {
	if (hasDrawn) forNow.set('back', JSON.stringify(placeNow()));
};
reopenWhenLost(canvas, rememberPlace);

const programs = startPainter(gl);
const city = await City.load();
const camera = new Camera(city);
const showTitle = () => {
	if (!app && city.about.title) document.title = city.about.title;
};
showTitle();
const painter = new Painter(gl, city, programs);
const film = new Film(gl);
const pieces = new Pieces(gl, city, showTable);
const blocks = camera.blocks = new Blocks((x, z) => pieces.read(x, z), touch);
const chooser = new Chooser(pieces, camera, city);
const fader = new Fader(camera);
const hidden = new Hidden(gl, pieces);
const sharpness = new Sharpness(city.about.detail, chip);

/** Where each world was looked at last. */
const places = new Map();

// The address holds the world and the place, so that both can be shared
function goTo(numbers) {
	numbers.slice(0, PLACE.length).forEach((number, i) => {
		camera[PLACE[i]] = number;
	});
	touch();
}

/** Where the camera is. In free flight its height comes last. */
const placeNow = () => [...PLACE.map(key => camera[key]), ...camera.flight ? [camera.flight.height] : []];

/** Goes on where free flight was, or begins with it where the owner wants that. */
function flyOn(place) {
	if (place ? place.length <= PLACE.length : !city.about.startsFlying) return null;
	if (!place) camera.d = Math.min(camera.d, camera.highest);
	return controls.fly(place?.[PLACE.length]).catch(error => console.warn(error));
}

function writeAddress() {
	const address = addressOf(city.worlds, city.about.id, placeNow());
	if (!app) history.replaceState(null, '', address);
}

/** A link names a place from at most so far away. */
const LINKED_FROM = 300;

/** A link that opens the card of a place. */
function linkTo([x, z]) {
	const { d, p, r } = camera;
	return `${location.origin}${location.pathname}${addressOf(city.worlds, city.about.id, [x, z, Math.min(d, LINKED_FROM), Math.min(p, camera.steepest), r])}&show=${Math.floor(x)},${Math.floor(z)}`;
}

const toShow = readShown();
const { place } = readAddress(city.worlds);
if (!app && place) goTo(place);
const back = takeBack();
if (back) goTo(back);
const controls = new Controls(canvas, camera, writeAddress, () => {
	lead.stop();
	travel.stop();
});
travel.onStart = () => controls.land();
travel.onRest = writeAddress;
travel.onZoom = () => controls.stopZoom();
lead.listeners.push(() => {
	controls.stop();
	if (lead.isTaken) controls.land();
	controls.keepsMiddle = lead.isTaken;
	if (!lead.isTaken) writeAddress();
});

const markWorld = listWorlds(city.worlds, id => enter(id).then(writeAddress));
let wanted, stopListening;

/** Opens a world, at a place or where it was looked at last. */
async function enter(id, place) {
	const world = city.worlds.find(world => world.id === id);
	wanted = world;
	if (id !== city.about.id) {
		const fetched = await city.fetch(world, place ?? places.get(id));
		await takeShapes(fetched);
		// Somebody may have chosen yet another one in the meantime
		if (wanted !== world) return;
		places.set(city.about.id, placeNow());
		stopListening();
		pieces.clear();
		blocks.clear();
		fader.clear();
		city.show(fetched);
		chooser.findRoots(city);
		open();
	}
	controls.stop();
	travel.stop();
	camera.home();
	const kept = place ?? places.get(id);
	goTo(kept ?? []);
	controls.showButtons();
	await flyOn(kept);
}

/** Shows which world is open, and hears its news from now on. */
function open() {
	markWorld(city.about.id);
	showLook();
	coverPoles();
	stopListening = listen(city, renew, openNewPage);
}

/** What stands around the map: the colour of its sky, and whether it can become a globe. */
function showLook() {
	document.documentElement.style.setProperty('--sky', `rgb(${lookOf(city.about).sky.map(value => Math.round(value * 255))})`);
	globeButton.hidden = !city.about.globe || isLeftOut(GLOBE);
	globeButton.ariaPressed = isShown(GLOBE);
}

document.querySelector('#home').onclick = () => view.goHome();
globeButton.onclick = () => {
	// Whoever sees all of the world goes on seeing all of it
	const isAllSeen = camera.d >= camera.farthest * .9;
	toggle(GLOBE);
	globeButton.ariaPressed = isShown(GLOBE);
	controls.stopZoom();
	if (isAllSeen) camera.d = camera.farthest;
	touch();
};

/** At its poles a planet runs together in one point. */
async function coverPoles() {
	const { about } = city;
	painter.poles = null;
	if (about.globe !== 'whole' || !about.half) return;
	try {
		const { coloursAtPoles } = await import('./poles.js'), [north, south] = await coloursAtPoles(city);
		if (city.about !== about || !north && !south) return;
		painter.poles = [north ?? south, south ?? north];
		touch();
	} catch (error) {
		// It only looks less nice without
		console.warn(error);
	}
}

/** The owner of the server has changed settings. Before this page came, they were the same. */
parts.on(':settings', {
	hear(news) {
		if (city.follow(news)) {
			settings.changed();
			touch();
		} else {
			const worlds = JSON.stringify([news.worlds.map(({ start, ...world }) => world), news.texts, news.language]);
			// Not all pages at the same moment
			setTimeout(() => openNewPage(worlds, 'worlds'), Math.random() * SPREAD);
		}
	},
	forget() { },
});
settings.onChange(() => {
	showTitle();
	showLook();
	sharpness.begin(city.about.detail);
});

/** The link to the owner's website. Loaded once there is one. */
let website = null;
const showWebsite = async () => {
	if (!website && !city.about.website && !city.about.logo) return;
	website ??= import('./website.js');
	(await website).showWebsite(city.about);
};
settings.onChange(() => showWebsite().catch(error => console.warn(error)));

/** The scripts of this page are from before an update, and may not understand the files of today, or it has other worlds or texts. */
function openNewPage(version, key = 'page') {
	// Only once, in case something in between still hands out the old page
	if (forNow.get(key) === version) return;
	whenSeen(() => {
		// Without a memory it might open again and again
		if (!forNow.set(key, version)) return;
		rememberPlace();
		location.reload();
	});
}

/** The place from before the graphics were lost. */
function takeBack() {
	const kept = forNow.get('back');
	forNow.remove('back');
	try {
		// A page from before an update kept it with names, in the same order
		return kept && Object.values(JSON.parse(kept));
	} catch {
		return null;
	}
}

async function takeShapes({ shapes, props, banners, signs, displayTexts }) {
	city.about.props = props;
	city.about.banners = banners;
	city.about.signs = signs;
	city.about.displayTexts = displayTexts;
	if (await city.refresh(shapes)) await sendShapes();
}

async function sendShapes() {
	const [shapes] = await city.shapes;
	pieces.showShapes(shapes);
}

function loadShapes() {
	city.loadShapes();
	sendShapes().catch(error => console.warn(error));
}

/** A worker has read the shapes. */
async function showTable({ table, tints, isOther }) {
	const [, pictures] = await city.shapes;
	if (isOther) {
		// With another resource pack the faces of all blocks have other numbers
		pieces.forgetBlocks();
		fader.clear();
	}
	painter.showShapes(table, tints, pictures);
	touch();
}

const shapesAtFirst = city.about.shapes;
city.confirm().then(about => {
	// Unless news were faster
	if (city.about.shapes === shapesAtFirst) lastNews = lastNews.then(() => takeShapes(about));
}).catch(error => console.warn(error));

let lastNews = Promise.resolve();

/** One after the other, or an older change could undo a newer one. */
function renew(change) {
	const { id } = city.about;
	lastNews = lastNews.then(() => take(change, id)).catch(error => console.warn(error));
}

async function take({ shapes, props, banners, signs, displayTexts, files, version, tops, places }, id) {
	await takeShapes({ shapes, props, banners, signs, displayTexts });
	if (city.about.id !== id) return;
	if (tops) city.heights.change(tops);
	else if (places) await city.heights.renew(places);
	else await city.refreshHeights();
	if (city.about.id !== id) return;
	window.view.overlay?.measureAgain();
	pieces.renew(files);
	blocks.renew(files.filter(([level]) => level === 0).map(([, x, z]) => [x, z]));
	city.version = version;
	chooser.findRoots(city);
	touch();
}

/** When the last frame was, or null when the page slept since. */
let last = null, scriptMs = 0, hasLookedAhead = false, mayLoadShapes = false;

const detailNow = () => ({ ...sharpness.detail, isFine: pieces.isFine(camera) });

function frame(now) {
	if (app) wake();
	app?.before(now);
	const dt = last === null ? FIRST_MS : Math.min(50, now - last);
	last = now;
	controls.move(dt);
	lead.move(camera, dt, now);
	travel.move(camera, dt);
	camera.keepInside();
	camera.stand(dt);
	pieces.unpack();
	if (hidden.hear()) touch();
	fitCanvas();
	if (!redraw.isNeeded) {
		if (!hasLookedAhead) lookAhead();
		if (redraw.isStirred) drawMoving(dt, now);
		else sharpness.rest(now);
		return;
	}
	draw(dt, now, false);
	scriptMs = performance.now() - now;
}

/** Draws only what moves, in front of the last picture. The first time that takes a whole picture, to have one to keep. */
function drawMoving(dt, now) {
	const depth = film.beginAgain();
	if (!depth) return draw(dt, now, true);
	redraw.isStirred = false;
	sharpness.stir(now);
	window.view.moving?.draw(camera, now, depth);
	film.end();
}

function draw(dt, now, isKept) {
	redraw.isNeeded = redraw.isStirred = false;
	pieces.frame++;
	camera.aim(canvas.width, canvas.height);
	pieces.startPicture();
	const chosen = chooser.choose(detailNow());
	const items = fader.blend(chosen, dt, pieces.frame);
	pieces.refresh(items);
	pieces.ask();
	pieces.wear(chosen, dt, camera);
	if (chooser.isNearBlocks && !city.shapes) {
		pieces.awaitShapes();
		if (mayLoadShapes) loadShapes();
	}
	hasLookedAhead = false;
	if (pieces.frame % LOOK_AHEAD_EVERY === 0) lookAhead();
	film.begin(sharpness.detail.points);
	const near = painter.draw(hidden.replace(items, camera), camera);
	hidden.ask(painter.seen, camera);
	// Both need to know how far away everything is, and copying that once is enough
	const depths = window.view.relief?.draw(camera, film, painter) ?? null;
	window.view.overlay?.draw(camera, dt, { film, city: painter, depths });
	if (isKept) film.keep();
	window.view.moving?.draw(camera, now, null);
	film.end();
	hasDrawn = true;
	pieces.tidy();
	sharpness.count(now, pieces.coming > 0);
	app?.drawn(camera.matrix, camera.eye);
	window.view.afterPicture.forEach(tell => tell(now));
	window.stats = { fps: sharpness.framesPerSecond, sharp: sharpness.detail.blocks, faces: painter.faces, busy: pieces.coming + painter.coming,
		near, tiles: pieces.count, bytes: pieces.measured.bytes };
}

/** Sends for what lies around the picture, once the picture itself is complete. */
function lookAhead() {
	if (!pieces.isComplete) return;
	pieces.startAhead();
	const around = chooser.lookAhead(detailNow());
	pieces.ask();
	pieces.wearAhead(around.filter(({ piece }) => camera.isBeside(piece)));
	hasLookedAhead = true;
}

function fitCanvas() {
	const density = Math.min(devicePixelRatio, measuring.density, sharpness.detail.density);
	const width = canvas.clientWidth * density | 0, height = canvas.clientHeight * density | 0;
	if (canvas.width === width && canvas.height === height) return;
	canvas.width = width;
	canvas.height = height;
	touch();
}

/** For measuring: draws frames as fast as it can, waiting for the graphics chip each time. Returns ms per frame. */
function bench(count = 30) {
	const pixel = new Uint8Array(4), times = [];
	for (let i = 0; i < count + 3; i++) {
		camera.r += .3;
		touch();
		const start = performance.now();
		frame(start);
		const script = performance.now() - start;
		gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, pixel);
		if (i > 2) times.push([performance.now() - start, script]);
	}
	const [ms, script] = times.sort((a, b) => a[0] - b[0])[count >> 1];
	return { ms: +ms.toFixed(1), script: +script.toFixed(1), faces: painter.faces };
}

// For the page around the view, for parts.js, and for tests
window.view = {
	get about() { return city.about; },
	/** Paints over the city, under everything else: relief.js, while one of its layers is on. */
	relief: null,
	/** Draws over each picture: markers.js, once there are markers. */
	overlay: null,
	/**
	 * Draws what moves in front of each picture, for a module. With `stir` it is drawn again and the city is not. Then it gets
	 * a texture that says how far away the city is at each pixel, and otherwise null, as the film still knows.
	 */
	moving: null,
	/** Called after each picture, with the time of its frame. */
	afterPicture: [],
	/** The place whose card a link wants to open, or null. */
	toShow,
	linkTo, writeAddress,
	goHome() {
		lead.stop();
		controls.goTo(homeOf(city.about));
	},
	/** Looks at a place from close by. */
	lookAt: (place, isLed) => controls.lookAt(place, isLed),
	back, enter, cam: camera, canvas, gl, bench, renew, touch,
	P: Object.defineProperties(measuring, {
		only: { get: () => painter.only, set: value => { painter.only = value; } },
		all: { get: () => painter.all, set: value => { painter.all = value; } },
	}),
	hands: controls.hands,
	ground: (x, y) => controls.ground(x, y),
	ray: (x, y) => controls.ray(x, y),
	zoom: (factor, x, y) => controls.zoom(factor, x, y),
	stop: () => controls.stop(),
	/** Lower than it is where the heights are not here yet. `whenHeights` waits for them. */
	heightAt: (x, z, plane) => city.heights.atLeast(x, z, plane),
	/** From the lowest ground to the highest roof of a rectangle, counted from the bottom of the world. Knows nothing of single masts. */
	rangeIn: (west, north, east, south) => city.heights.rangeIn(west, north, east, south),
	whenHeights: (blocks, use) => city.heights.when(blocks, use),
	eye: () => camera.eye,
	busy: () => pieces.coming + painter.coming,
	isComplete: () => pieces.isComplete,
	faces: () => painter.faces,
	script: () => scriptMs,
	load: () => pieces.measured,
	get matrix() { return camera.matrix; },
	set sharp(value) { sharpness.fix(value); },
	/** Whether anything is painted over the finished city. */
	set isPainted(value) { sharpness.paintOver(value); },
};
// Before the first picture, or it would jump
await flyOn(back ?? (app ? null : place));
// The first picture comes before the shapes. A map without any pieces must not wait for ever
Promise.race([pieces.hasBegun, new Promise(done => setTimeout(done, 1000))]).then(() => {
	mayLoadShapes = true;
	touch();
	return showWebsite();
}).catch(error => console.warn(error));
open();
if (!app) {
	addEventListener('hashchange', () => {
		lead.stop();
		const { world, place } = readAddress(city.worlds);
		enter(world.id, place);
	});
}
run(frame, () => {
	film.free();
	last = null;
});
// Browsers draw nothing for a page that nobody sees, so it would not even fall asleep, and keep all of the film
document.addEventListener('visibilitychange', () => {
	if (!document.hidden) return;
	film.free();
	// Whoever comes back finds the same picture. Phones close pages that hold much while nobody looks
	setTimeout(() => {
		if (document.hidden) pieces.keepOnly(fader.pieces);
	}, AWAY);
});
