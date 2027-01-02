// What the server knows about the city: its place, the shapes of blocks, which files there are, and how high it is.
import { load, loadChange } from './file.js';
import { BYTES, Heights, namesFor } from './heights.js';
import { forNow } from './keep.js';
import { LAST_PICTURES, placeOf, widthOf } from './levels.js';
import { touch } from './redraw.js';
import { settings } from './settings.js';
import { readAddress } from './worlds.js';

const TRY_AGAIN = 2000;

const json = async url => (await ask(url)).json();

/** The first time, the answers index.html asked for early; from then on, new ones. Goes on asking until one comes. */
async function ask(url) {
	const first = early[url] ?? fetch(url).catch(() => null);
	delete early[url];
	let answer = await first;
	while (!answer || answer.status >= 500) {
		await new Promise(done => setTimeout(done, TRY_AGAIN));
		answer = await fetch(url).catch(() => null);
	}
	return answer;
}

/** Null when there is no such file. */
async function unzip(url) {
	const answer = await ask(url);
	return answer.ok && new Response(answer.body.pipeThrough(new DecompressionStream('gzip')));
}

// A world has no files yet when it has only just come onto the map
const loadList = async ({ folder }) => (await unzip(`data/${folder}list.gz`) || new Response('{}')).json();

/** A part of the list, or null once nobody wants it any more. Whatever else comes, also a 404, only means that it is not here yet: without it the page would take the land for open sea. */
async function loadPart(world, name, isWanted) {
	while (isWanted()) {
		try {
			const file = await unzip(`data/${world.folder}${name}.gz`);
			if (file) return await file.json();
		} catch {
			// The line broke in the middle of it
		}
		await new Promise(done => setTimeout(done, TRY_AGAIN));
	}
	return null;
}

const bytesOf = async answer => new Uint8Array(await answer.arrayBuffer());
/** So many places at once fit into one address. */
const PLACES = 32;

/** The exact heights of places, one after the other. */
async function loadTops({ folder }, names) {
	const lists = Array.from({ length: Math.ceil(names.length / PLACES) }, (_, i) => names.slice(i * PLACES, (i + 1) * PLACES));
	const parts = await Promise.all(lists.map(async list => {
		const file = await unzip(`data/${folder}tops/${list}.gz`);
		return file ? bytesOf(file) : new Uint8Array(list.length * BYTES);
	}));
	const all = new Uint8Array(names.length * BYTES);
	parts.forEach((part, i) => all.set(part, i * PLACES * BYTES));
	return all;
}

/** Rough heights of the whole world, and exact ones of the places with these names. */
async function loadHeights(world, names) {
	const [rough, tops] = await Promise.all([unzip(`data/${world.folder}rough.gz`).then(file => file && bytesOf(file)), loadTops(world, names)]);
	const heights = new Heights(world, rough, names => loadTops(world, names), touch);
	heights.put(names, tops);
	return heights;
}

/** The place from before the graphics were lost, as view.js wrote it down. */
function keptPlace() {
	try {
		const { x, z, d, p, r } = JSON.parse(forNow.get('back'));
		return [x, z, d, p, r];
	} catch {
		return null;
	}
}

const shapesAddresses = version => ['shapes.json.gz', 'textures.gz'].map(name =>
	new URL(`data/${name}?v=${version}`, location).href);
const loadShapes = version => Promise.all(shapesAddresses(version).map(loadSurely));

/** Without the shapes there are no real blocks, so it goes on asking for them. */
async function loadSurely(url) {
	for (;;) {
		try {
			return (await load(url)).bytes;
		} catch {
			await new Promise(done => setTimeout(done, TRY_AGAIN));
		}
	}
}

/** Calls `take` with every file of the list: level, x, z, which of its four pieces there are, version. */
function readList({ files = {} }, take) {
	for (const [level, [xs, zs, pieces, versions]] of Object.entries(files)) {
		let x = 0, z = 0, version = 0;
		for (let i = 0; i < xs.length; i++) take(+level, x += xs[i], z += zs[i], pieces[i], version += versions[i]);
	}
}

/** What of a world stands in many places of the page. When any of it changes, only a new page shows that. */
const FIXED = ['id', 'name', 'kind', 'folder', 'middle', 'radius', 'half', 'sea', 'west', 'north', 'size', 'globe'];
/** Texts, too, are in many places. */
const fixedOf = ({ worlds, texts, language }) => JSON.stringify([worlds.map(world => FIXED.map(name => world[name] ?? null)), texts, language]);

/** Makes an object like another one. Whoever has it sees that too. */
function become(object, other) {
	for (const name in object) if (!(name in other)) delete object[name];
	Object.assign(object, other);
}

/** What placeOf gives, back into a place: shifted up and down again, so that places below zero are below zero. */
const atPlace = place => ({ x: place << 2 >> 17, z: place << 17 >> 17 });
const partName = (east, south) => `list/${east}_${south}`;

/** Starts as soon as this file is here, while the rest of the page is still on its way. */
const start = loadAbout().then(async ({ worlds, ...about }) => {
	const { world, place } = readAddress(worlds), names = namesFor(world, keptPlace() ?? place ?? homeOf(world));
	const [list, heights] = await Promise.all([loadList(world), loadHeights(world, names)]);
	// What nobody took is of no use later on, as it may be old by then
	for (const url in early) if (url !== 'map.json') delete early[url];
	return { worlds, about, world, list, heights };
});

/** While the server is starting there is no world on the map yet. */
async function loadAbout() {
	if (known?.about.worlds.length) return known.about;
	for (;;) {
		const about = await json('map.json');
		if (about.worlds.length) return about;
		await new Promise(resolve => setTimeout(resolve, 1000));
	}
}

export class City {
	/** Promises the shapes, which only the workers read, and the pictures of blocks. Undefined until somebody comes near them. */
	shapes;
	/** Of each level, by place: sixteen times the version of the file, and which of its four pieces there are. */
	#files;
	/** The list of a large world leaves out what is only needed near by. That comes in squares so many blocks wide, or 0 when all is here. */
	#part = 0;
	/** What has come or is coming of those, by place. `isHere` says which. */
	#parts = new Map();
	/** The address of each file when it was loaded first, by the same without a version. */
	#first = new Map();
	/** What the addresses of the files of a world begin with, and its folder. */
	#home;
	/** The highest version of any file that this page has heard of. */
	version;
	/** How high everything is in the open world. */
	heights;
	/** What the server says that is the same for all worlds. */
	#same;

	static async load() {
		const city = new City(), { world, list, heights, ...rest } = await start;
		Object.assign(city, rest);
		city.#same = rest.about;
		city.show({ world, list, heights });
		// Without a server that writes it into the page
		if (!known) wear(city.about);
		return city;
	}

	/**
	 * Fetches what `show` needs to go over to another world, at a place or where all of it is in the picture. The shapes
	 * are the same for all, but may have grown.
	 */
	async fetch(world, place) {
		const names = namesFor(world, place ?? homeOf(world));
		const [{ shapes, props, banners, signs, displayTexts }, list, heights] = await Promise.all([json('map.json'), loadList(world), loadHeights(world, names)]);
		return { world, shapes, props, banners, signs, displayTexts, list, heights };
	}

	show({ world, list, heights }) {
		/** What the server says about the open world: where it lies, and what kind it is. */
		this.about = settings.about = { ...this.#same, shapes: this.about.shapes, props: this.about.props, banners: this.about.banners, signs: this.about.signs, displayTexts: this.about.displayTexts, ...world };
		this.heights = heights;
		this.#files = Array.from({ length: LAST_PICTURES + 1 }, () => new Map());
		this.version = list.version ?? 0;
		this.#part = list.parts ?? 0;
		this.#parts = new Map();
		readList(list, (...file) => this.note(file));
	}

	/** Gets the part of the list with the files near a place, unless it is here. */
	#partAt(x, z) {
		const east = Math.floor(x / this.#part), south = Math.floor(z / this.#part), name = placeOf(east, south);
		let part = this.#parts.get(name);
		if (!part) {
			this.#parts.set(name, part = { name: partName(east, south), isHere: false });
			// Another world may be open by then
			const files = this.#files, isWanted = () => files === this.#files;
			part.coming = loadPart(this.about, part.name, isWanted).then(list => {
				if (!isWanted()) return;
				// News that came meanwhile know more than this
				readList(list, (...file) => file[4] > (this.versionOf(...file) || 0) && this.note(file));
				part.isHere = true;
				touch();
			});
		}
		return part;
	}

	/** The world has grown so large that its list comes in parts, or is no longer that large. Of what the page knew until now it has all parts, as nothing there may become rough again. */
	#changeTo(part) {
		this.#part = part;
		this.#parts = new Map();
		if (!part) return;
		this.#files.forEach((files, level) => {
			// Four pieces lie in a file
			const wide = widthOf(level) * 2;
			if (wide > part) return;
			for (const place of files.keys()) {
				const { x, z } = atPlace(place), east = Math.floor(x * wide / part), south = Math.floor(z * wide / part), name = placeOf(east, south);
				if (!this.#parts.has(name)) this.#parts.set(name, { name: partName(east, south), isHere: true, coming: Promise.resolve() });
			}
		});
	}

	/** Whether the page knows all files of finer pieces at the place of this one. When not, it sends for them. */
	knows(level, x, z) {
		const width = widthOf(level);
		return !this.#part || this.#partAt(x * width, z * width).isHere;
	}

	/** Waits until it does. */
	async know(level, x, z) {
		if (!this.knows(level, x, z)) await this.#partAt(x * widthOf(level), z * widthOf(level)).coming;
	}

	/** Takes over what the owner of the server has changed. Returns false when that needs a new page. */
	follow({ worlds, ...same }) {
		// While the server starts it does not know them yet
		if (!worlds.length) return true;
		if (fixedOf({ worlds, ...same }) !== fixedOf({ ...this.about, worlds: this.worlds })) return false;
		worlds.forEach((world, i) => become(this.worlds[i], world));
		this.#same = same;
		const { shapes, props, banners, signs, displayTexts, water, id } = this.about;
		// These come with the files that need them, or the page has worked them out
		become(this.about, { ...same, shapes, props, banners, signs, displayTexts, water, ...worlds.find(world => world.id === id) });
		return true;
	}

	note([level, x, z, pieces, version]) {
		this.#files[level].set(placeOf(x, z), version * 16 + pieces);
	}

	versionOf(level, x, z) {
		return Math.floor(this.#files[level].get(placeOf(x, z)) / 16);
	}

	/** Under which address a file was loaded first, when that is another one than now. Otherwise notes this one. */
	firstAddress(url) {
		const path = url.split('?')[0], first = this.#first.get(path);
		if (!first) this.#first.set(path, url);
		return first === url ? undefined : first;
	}

	/** Whether there is a piece at this place. Four neighbours share a file, which has one bit for each. */
	has(level, x, z) {
		return (this.#files[level].get(placeOf(x >> 1, z >> 1)) % 16 >> (x & 1 | (z & 1) << 1) & 1) === 1;
	}

	hasFile(level, x, z) {
		return this.#files[level].get(placeOf(x, z)) % 16 > 0;
	}

	/** The places of all pieces of a level. */
	places(level) {
		return [...this.#files[level]].flatMap(([place, file]) => {
			const { x, z } = atPlace(place);
			return [0, 1, 2, 3].filter(i => file % 16 >> i & 1).map(i => [x * 2 + (i & 1), z * 2 + (i >> 1)]);
		});
	}

	/** The version is part of the address, so browsers keep a file until it changes. */
	address(level, x, z) {
		return `${this.home}${level}/${x}_${z}.gz?v=${this.versionOf(level, x, z)}`;
	}

	/** What the addresses of all its files begin with. Kept, as the picture asks all the time and browsers take long to put one together. */
	get home() {
		const { folder } = this.about;
		if (this.#home?.folder !== folder) this.#home = { folder, url: new URL(`data/${folder}`, location).href };
		return this.#home.url;
	}

	/** They are large, and nobody needs them who only looks from afar. */
	loadShapes() {
		shapesAddresses(this.about.shapes).forEach(url => this.firstAddress(url));
		this.shapes = loadShapes(this.about.shapes);
	}

	/** Returns whether the shapes that are here are others than before. */
	async refresh(shapesVersion) {
		if (!this.shapes) {
			this.about.shapes = shapesVersion;
			return false;
		}
		const isOther = shapesVersion !== this.about.shapes;
		if (isOther) {
			const addresses = shapesAddresses(shapesVersion);
			// Copies, since the shapes are given away to a worker
			this.shapes = Promise.all(addresses.map(url => loadChange(url, this.firstAddress(url)).then(({ bytes }) => bytes.slice())));
			await this.shapes;
			this.about.shapes = shapesVersion;
		}
		return isOther;
	}

	async refreshHeights() {
		const { about } = this, heights = await loadHeights(about, this.heights.names);
		if (about === this.about) this.heights = heights;
	}

	/** What the server says now, when index.html could have been an old one out of the browser's store. */
	async confirm() {
		return known ? json('map.json') : this.about;
	}

	/** Whether the server draws blocks or props in another way than when this page last heard of it. */
	async hasOtherLooks() {
		const { shapes, props, banners, signs, displayTexts } = await json('map.json');
		return shapes !== this.about.shapes || props !== this.about.props || banners !== this.about.banners || signs !== this.about.signs || displayTexts !== this.about.displayTexts;
	}

	/** What changed on the server since this page last heard of it. */
	async missed() {
		const known = this.#files, isWanted = () => known === this.#files;
		const [about, list] = await Promise.all([json('map.json'), loadList(this.about)]);
		if (isWanted() && !!list.parts !== !!this.#part) this.#changeTo(list.parts ?? 0);
		const parts = await Promise.all([...this.#parts.values()].map(({ name }) => loadPart(this.about, name, isWanted)));
		const files = [];
		for (const one of [list, ...parts]) {
			readList(one ?? {}, (level, x, z, pieces, version) => {
				if (this.versionOf(level, x, z) !== version) files.push([level, x, z, pieces, version]);
			});
		}
		return { shapes: about.shapes, props: about.props, banners: about.banners, signs: about.signs, displayTexts: about.displayTexts, files, version: list.version };
	}
}
