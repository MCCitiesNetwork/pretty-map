// Fetches the pieces of the city that the picture needs, and keeps them on the graphics chip.
import { freest, giveBack, take } from './aside.js';
import { free } from './free.js';
import { discard, upload, uploadBiomes, uploadSkin } from './graphics.js';
import { BLOCKS, ByPlace, COARSEST, LAST_CELLS, nameOf, PICTURES, placesAbove, PROPS, ROUGH, TALLEST, widthOf } from './levels.js';
import { Pictures } from './pictures.js';
import { touch, wake } from './redraw.js';
import { mostOf, watersOf } from './sea.js';

/** Files on their way at the same time, and those among them that are only loaded ahead. */
const FILES_AT_ONCE = 20, FILES_AHEAD = 6;
/** Finished pieces go to the graphics chip a few per frame, so that no frame has to wait for a crowd of them. */
const BYTES_PER_FRAME = 1.5e6, MS_PER_FRAME = 3;
const BYTES_PER_FACE = 8;
/** 128 x 128 colours of two bytes, and smaller copies. */
const BYTES_PER_SKIN = 43_700;
/** Faces kept on the graphics chip, in bytes. Beyond that, those go that were not in the picture for the longest time. */
const KEPT = matchMedia('(pointer: coarse)').matches ? 64e6 : 256e6;
/** But not those that were seen this many frames ago. Looked at only once in a few frames. */
const FORGET_AFTER = 60, FORGET_EVERY = 8;
/** Things that stand on roofs. */
const ABOVE_ROOFS = 16;
/** Dips in the ground. */
const BELOW_GROUND = 8;
/** A file that did not come is asked for again after so many milliseconds. */
const TRY_AGAIN = 5000;

const pathOf = url => url.split('?')[0];
const fileLevel = level => Math.max(0, level);
const kindOf = level => level === BLOCKS ? 'near' : level <= LAST_CELLS ? 'cells' : 'far';

const sizeOf = ({ solid, clear, skin }) => ((solid?.count ?? 0) + (clear?.count ?? 0)) * BYTES_PER_FACE + (skin ? BYTES_PER_SKIN : 0);

export class Pieces {
	#gl;
	#city;
	#pieces = new ByPlace();
	#wanted = new Map();
	#finished = [];
	#tops = new ByPlace();
	#grounds = new ByPlace();
	#missing = 0;
	#onTable;
	#begin;
	#files = 0;
	#bytes = 0;
	/** Counts the worlds: what comes for an earlier one is thrown away. */
	#world = 0;
	/** Files that are being fetched because something in them is new. */
	#renewing = new Set();
	#measured = { bytes: 0, files: 0, fetchMs: 0, unpackMs: 0, meshMs: 0, meshes: 0 };
	/** Pieces that are on their way. */
	#coming = 0;
	#pictures;
	/** Who waits for the runs of a file, by numbers. */
	#readers = new Map();
	#reads = 0;
	/** The worker that reads the first shapes. Without it one of the others does. */
	#reader;
	#canRead = true;
	#isReading = false;
	#learned;
	/** Kept once the workers know the first shapes of blocks, or nobody could read them. */
	#haveLearned = new Promise(resolve => {
		this.#learned = resolve;
	});
	/** The number of the frame that is being drawn. */
	frame = 0;

	/** Kept as soon as a worker has said something: from then on nothing holds up the first picture any more. */
	hasBegun = new Promise(resolve => {
		this.#begin = resolve;
	});

	/** `onTable` gets what the graphics chip has to know about the shapes of blocks, worked out by a worker. */
	constructor(gl, city, onTable) {
		this.#gl = gl;
		this.#city = city;
		this.#onTable = onTable;
		this.#pictures = new Pictures(gl, city, message => {
			const worker = freest();
			worker.files++;
			worker.postMessage(message);
		});
		for (const worker of workers) this.#hire(worker);
	}

	#hire(worker) {
		worker.files = 0;
		worker.onmessage = ({ data }) => {
			this.#begin();
			if (data.tables || data.areUnread) {
				this.#learn(data);
			} else if (data.done) {
				this.#finishFile(worker, data);
			} else if (data.runs) {
				worker.files--;
				const { resolve, reject } = this.#readers.get(data.runs);
				if (data.pieces) resolve(data.pieces);
				else reject();
				this.#readers.delete(data.runs);
			} else if (data.file) {
				worker.files--;
				take(data);
			} else {
				if (data.picture) {
					worker.files--;
					this.#measured.bytes += data.size ?? 0;
				}
				this.#finished.push(data);
				wake();
			}
		};
	}

	#finishFile(worker, { size, times, url }) {
		worker.files--;
		this.#files--;
		this.#measured.files++;
		this.#measured.bytes += size;
		this.#measured.fetchMs += times[0];
		this.#measured.unpackMs += times[1];
		this.ask();
		// What was fetched may have changed again. And something high may have come that nobody knew to be in the picture
		if (this.#renewing.delete(pathOf(url)) || !this.#files) touch();
	}

	/** Pieces and pictures that are on their way. */
	get coming() {
		return this.#coming + this.#pictures.coming;
	}

	get count() {
		return this.#pieces.size;
	}

	/** Whether everything in the picture is as fine as it should be. */
	get isComplete() {
		return this.#missing === 0;
	}

	has(level, x, z) {
		return this.#city.has(fileLevel(level), x, z);
	}

	/** Whether anybody can say which finer pieces there are at the place of this one. When not, that is on its way. */
	knows(level, x, z, isAhead) {
		const isKnown = this.#city.knows(level, x, z);
		if (!isKnown && !isAhead) this.#missing++;
		return isKnown;
	}

	/** Returns a piece that somebody asked for before. */
	find(level, x, z) {
		return this.#pieces.get(level, x, z);
	}

	/** How high a place reaches, in blocks. Until its pieces were here this is a guess that misses high masts. */
	topOf(level, x, z) {
		if (level > LAST_CELLS) return TALLEST;
		let top = this.#tops.get(level, x, z);
		if (top === undefined) {
			const width = widthOf(level);
			this.#tops.set(level, x, z, top = this.#city.heights.highestIn(x * width, z * width, width) + ABOVE_ROOFS);
		}
		return top;
	}

	/** How low the ground of a place lies: a guess that misses pits. */
	groundOf(level, x, z) {
		let ground = this.#grounds.get(level, x, z);
		if (ground === undefined) {
			const width = widthOf(level);
			this.#grounds.set(level, x, z, ground = this.#city.heights.lowestIn(x * width, z * width, width) - BELOW_GROUND);
		}
		return ground;
	}

	#noteTop(level, x, z, top) {
		if (level > LAST_CELLS) return;
		for (const place of [[level, x, z], ...placesAbove(level, x, z)]) {
			const known = this.#tops.get(...place);
			if (known < top) this.#tops.set(...place, top);
		}
	}

	/** Forgets what was wanted. Has to come before the pieces of a new picture are asked for. */
	startPicture() {
		this.#forget(false);
		this.#missing = 0;
	}

	/** The same for what lies around the picture. That stays wanted while pictures come and go. */
	startAhead() {
		this.#forget(true);
	}

	#forget(isAhead) {
		for (const piece of this.#wanted.keys()) {
			if (piece.isAhead === isAhead) this.#wanted.delete(piece);
		}
	}

	/** Returns a piece, and notes that it is wanted when it is not here yet. Null when there is nothing at that place. */
	get(level, x, z, distance, isAhead) {
		let piece = this.find(level, x, z);
		if (!piece) {
			if (!this.has(level, x, z)) return null;
			piece = { id: nameOf(level, x, z), level, x, z, state: 'wanted' };
			this.#pieces.set(level, x, z, piece);
		}
		piece.used = this.frame;
		if (piece.state === 'wanted') {
			piece.isAhead = isAhead;
			this.#wanted.set(piece, distance);
		}
		if (!isAhead) {
			piece.isAhead = false;
			if (piece.state === 'wanted' || piece.state === 'coming') this.#missing++;
		}
		return piece;
	}

	/** Sends for what is wanted: first the whole city in a few big strokes, then the rough city, then what is near. */
	ask() {
		if (!this.#wanted.size) return;
		const worth = (piece, distance) => distance
			+ (piece.level === COARSEST ? -2e6 : piece.level >= ROUGH ? -1e6 : piece.level === BLOCKS ? 60 : 0);
		const sorted = [...this.#wanted].sort((a, b) => worth(...a) - worth(...b));
		for (const [piece] of sorted) {
			if (piece.isAhead && this.#missing) continue;
			if (this.#files >= (piece.isAhead ? FILES_AHEAD : FILES_AT_ONCE)) break;
			if (piece.state === 'wanted') this.#askFile(piece);
		}
	}

	/** Four neighbours lie in one file. Those that nobody wants now come out of the browser's store later on. */
	#askFile({ level, x, z }) {
		const fileX = x >> 1, fileZ = z >> 1;
		const ids = [0, 1, 2, 3].map(i => {
			const piece = this.find(level, fileX * 2 + (i & 1), fileZ * 2 + (i >> 1));
			if (!this.#wanted.delete(piece)) return null;
			piece.state = 'coming';
			return piece.id;
		});
		this.#send(level, fileX, fileZ, ids);
	}

	#send(level, fileX, fileZ, names) {
		const ids = names.map(name => name && `${this.#world} ${name}`);
		const { url, base, worker } = this.#prepare(level, fileX, fileZ);
		this.#files++;
		this.#coming += ids.filter(Boolean).length;
		// A file with pictures covers the same place as one of level 2
		const isWorn = level === LAST_CELLS && this.#city.hasFile(PICTURES, fileX, fileZ);
		const send = packed => worker.postMessage({ ids, kind: kindOf(level), url, base, packed, isWorn }, packed ? [packed] : []);
		if (earlyPieces[url]) earlyPieces[url].then(send);
		else send();
		delete earlyPieces[url];
	}

	#prepare(level, fileX, fileZ) {
		const url = this.#city.address(fileLevel(level), fileX, fileZ), base = this.#city.firstAddress(url);
		// One that changes again and again always goes to the same worker, which remembers it
		const worker = base ? workers[(fileX + fileZ & 0xffff) % workers.length] : freest();
		worker.files++;
		return { url, base, worker };
	}

	/** Promises the runs of the four pieces of a file of real blocks, for blocks.js. Null when there is no such file. */
	async read(fileX, fileZ) {
		await this.#city.know(BLOCKS, fileX * 2, fileZ * 2);
		if (!this.#city.hasFile(0, fileX, fileZ)) return null;
		const { url, base, worker } = this.#prepare(BLOCKS, fileX, fileZ), runs = ++this.#reads;
		worker.postMessage({ runs, url, base });
		return new Promise((resolve, reject) => this.#readers.set(runs, { resolve, reject }));
	}

	/** Hands finished pieces to the graphics chip. */
	unpack() {
		const from = performance.now();
		let left = BYTES_PER_FRAME;
		while (this.#finished.length && left > 0 && performance.now() - from < MS_PER_FRAME) {
			const mesh = this.#finished.shift();
			left -= (mesh.solid?.byteLength ?? 0) + (mesh.clear?.byteLength ?? 0) + (mesh.skin?.byteLength ?? 0);
			if (mesh.picture) this.#finished.push(...this.#pictures.take(mesh));
			else if (!this.#isUndressed(mesh)) this.#take(mesh);
		}
	}

	/** The world that a mesh is for, and the piece with that name now. */
	#pieceOf({ id }) {
		const [world, ...place] = id.split(/[ /_]/).map(Number);
		return [world, this.#pieces.get(...place)];
	}

	/** Puts a mesh aside when the picture it wears is not here yet. Rougher ones stand in until then. */
	#isUndressed(mesh) {
		if (!mesh.isWorn) return false;
		const [world, piece] = this.#pieceOf(mesh);
		if (!piece || world !== this.#world) return false;
		piece.picture = this.#pictures.of(piece, this.frame);
		if (!piece.picture || piece.picture.texture) return false;
		piece.picture.waiting.push(mesh);
		return true;
	}

	/** Gives the land from far away its pictures. `chosen` is what should be in the picture. */
	wear(chosen, dt, camera) {
		this.#pictures.wear(chosen, dt, this.frame, camera);
	}

	/** Whether pieces of level 2 wear the colour of every block. */
	isFine(camera) {
		return this.#pictures.isFine(camera);
	}

	wearAhead(chosen, camera) {
		this.#pictures.wearAhead(chosen, this.frame, camera);
	}

	#take(mesh) {
		const [world, piece] = this.#pieceOf(mesh);
		// Nobody counts what is for an earlier world any more, see `clear`
		if (world !== this.#world) return;
		this.#coming--;
		if (!piece) return;
		if (mesh.error) {
			if (piece.state === 'here') setTimeout(() => this.#spoil(piece), TRY_AGAIN);
			else piece.state = 'none';
			if (mesh.isLost) setTimeout(() => this.#wantAgain(piece), TRY_AGAIN);
			touch();
			return;
		}
		this.#measured.meshMs += mesh.ms;
		this.#measured.meshes++;
		this.#drop(piece);
		if (piece.level === COARSEST) this.#noteWater(piece, mesh.solid);
		piece.solid = upload(this.#gl, mesh.solid);
		piece.clear = upload(this.#gl, mesh.clear);
		piece.skin = uploadSkin(this.#gl, mesh.skin);
		piece.biomes = uploadBiomes(this.#gl, mesh.biomes);
		giveBack(mesh.solid, mesh.clear, mesh.skin, mesh.biomes?.picture);
		this.#bytes += sizeOf(piece);
		piece.first = mesh.first ?? 0;
		piece.parts = mesh.parts;
		piece.lowest = mesh.lo;
		piece.height = mesh.h;
		piece.state = 'here';
		this.#noteTop(piece.level, piece.x, piece.z, (piece.lowest + piece.height) * widthOf(piece.level) / 64);
		if (!piece.isAhead) touch();
	}

	#noteWater(piece, faces) {
		piece.waters = watersOf(piece, faces, this.#city.about);
		this.#city.about.water = mostOf(this.#pieces.all.map(({ waters }) => waters).filter(Boolean));
	}

	#drop(piece) {
		this.#bytes -= sizeOf(piece);
		discard(this.#gl, piece.solid);
		discard(this.#gl, piece.clear);
		discard(this.#gl, piece.skin);
		discard(this.#gl, piece.biomes);
		// It may still be fading
		piece.solid = piece.clear = piece.skin = piece.biomes = null;
	}

	#remove(piece) {
		this.#drop(piece);
		this.#pieces.delete(piece.level, piece.x, piece.z);
	}

	/** Lets go of what was not seen for a while. */
	tidy() {
		this.#pictures.tidy(this.frame, () => this.#pieces.all.filter(({ level }) => level === LAST_CELLS).map(piece => piece.picture));
		if (this.#bytes <= KEPT || this.frame % FORGET_EVERY) return;
		const old = this.#pieces.all.filter(piece => piece.state === 'here' && piece.used < this.frame - FORGET_AFTER);
		for (const piece of old.sort((a, b) => a.used - b.used)) {
			if (this.#bytes <= KEPT) break;
			this.#remove(piece);
		}
	}

	/**
	 * Lets go of all but these, while nobody looks at the page. What lies around them comes out of the browser's store again later on. Until then the
	 * rough city stands in, so that stays on all sides: whoever comes back may move on or turn around at once.
	 */
	keepOnly(shown) {
		const left = new Set([...shown, ...this.#pieces.all.filter(({ level }) => level >= ROUGH)]);
		for (const piece of this.#pieces.all) if (piece.state === 'here' && !left.has(piece)) this.#remove(piece);
		this.#pictures.keepOnly(new Set([...left].flatMap(({ picture, fine }) => [picture, fine])));
		// Without another picture nothing else would send this off to the graphics chip
		this.#gl.flush();
	}

	/** Lets go of everything, for another world. */
	clear() {
		for (const piece of this.#pieces.all) this.#drop(piece);
		this.#pieces.clear();
		this.#pictures.clear();
		this.#tops.clear();
		this.#grounds.clear();
		this.#wanted.clear();
		// Some of them wait for a picture that is gone now, and would never get here
		this.#coming = this.#missing = 0;
		this.#world++;
	}

	/** Lets go of all real blocks. The next picture asks for them again, and rough ones stand in until they are here. */
	forgetBlocks() {
		const isBlocks = id => id.startsWith(`${BLOCKS}/`), [old, others] = [[], []];
		// Pictures have no id, and what is for an earlier world goes anyway
		for (const mesh of this.#finished) (mesh.id?.startsWith(`${this.#world} ${BLOCKS}/`) ? old : others).push(mesh);
		for (const mesh of old) giveBack(mesh.solid, mesh.clear);
		this.#coming -= old.length;
		this.#finished = others;
		for (const piece of this.#pieces.all.filter(({ id }) => isBlocks(id))) {
			this.#remove(piece);
			this.#wanted.delete(piece);
		}
	}

	/**
	 * Starts the worker that will read the shapes. That takes as long as reading them, so it begins before they are here. Reading leaves 30 MB behind, and
	 * a worker of its own takes those with it.
	 */
	awaitShapes() {
		if (this.#reader) return;
		this.#reader = new Worker(new URL('mesher.js', import.meta.url), { type: 'module' });
		this.#reader.onerror = () => {
			this.#canRead = false;
		};
	}

	/** Hands the shapes to one worker, who reads them for all. Until then, those who have to mesh real blocks wait. */
	showShapes(shapes) {
		for (const worker of workers) worker.postMessage({ expectShapes: true });
		const read = () => workers[0].postMessage({ shapes }, [shapes.buffer]);
		// Only who knows the earlier ones can say whether these are others
		if (this.#isReading) {
			this.#haveLearned.then(read);
			return;
		}
		this.#isReading = true;
		this.awaitShapes();
		if (!this.#canRead) {
			read();
			return;
		}
		const reader = this.#reader;
		reader.onmessage = ({ data }) => {
			reader.terminate();
			free(shapes);
			this.#learn(data);
		};
		reader.onerror = () => {
			reader.terminate();
			read();
		};
		reader.postMessage({ shapes });
	}

	#learn(data) {
		// Real blocks go on waiting then, until other shapes come
		if (data.areUnread) {
			this.#learned();
			return;
		}
		for (const worker of workers) worker.postMessage({ tables: data.tables });
		giveBack(...Object.values(data.tables));
		this.#learned();
		this.#onTable(data);
	}

	#wantAgain(piece) {
		if (piece.state !== 'none') return;
		piece.state = 'wanted';
		touch();
	}

	#spoil(piece) {
		piece.isOld = true;
		touch();
	}

	/** Somebody built something. What is in the picture is fetched by `refresh`, and all else when it gets there. */
	renew(files) {
		for (const file of files) {
			this.#city.note(file);
			const [fileLevel, fileX, fileZ] = file, level = fileLevel || BLOCKS;
			// props.js asks for those when it draws
			if (fileLevel === PROPS) continue;
			this.#pictures.renew(...file);
			if (fileLevel >= PICTURES) continue;
			this.#noteRoofs(level, fileX, fileZ);
			for (const piece of this.#inFile(level, fileX, fileZ)) {
				if (piece && !this.has(level, piece.x, piece.z)) {
					this.#remove(piece);
				} else if (piece && piece.state !== 'wanted') {
					// One that was empty may have something now
					if (piece.state === 'none') piece.state = 'wanted';
					else this.#spoil(piece);
				}
			}
		}
	}

	/** What was built may be so high that it is in the picture, while the ground below is not. */
	#noteRoofs(level, fileX, fileZ) {
		const width = widthOf(level);
		for (let i = 0; i < 4; i++) {
			const x = fileX * 2 + (i & 1), z = fileZ * 2 + (i >> 1);
			this.#noteTop(level, x, z, this.#city.heights.highestIn(x * width, z * width, width) + ABOVE_ROOFS);
		}
	}

	#inFile(level, fileX, fileZ) {
		return [0, 1, 2, 3].map(i => this.find(level, fileX * 2 + (i & 1), fileZ * 2 + (i >> 1)));
	}

	/** Fetches what is new in the pieces that are drawn. The old ones stay until the new ones are here. */
	refresh(items) {
		for (const { piece: { isOld, state, level, x, z } } of items) {
			if (!isOld || state !== 'here') continue;
			const fileX = x >> 1, fileZ = z >> 1, path = pathOf(this.#city.address(fileLevel(level), fileX, fileZ));
			// Otherwise an older answer could come last
			if (this.#renewing.has(path)) continue;
			this.#renewing.add(path);
			this.#send(level, fileX, fileZ, this.#inFile(level, fileX, fileZ).map(piece => {
				if (!piece?.isOld || piece.state !== 'here') return null;
				piece.isOld = false;
				return piece.id;
			}));
		}
	}

	get measured() {
		const { bytes, files, fetchMs, unpackMs, meshMs, meshes } = this.#measured;
		return { bytes, files, fetchMs: Math.round(fetchMs / files), unpackMs: Math.round(unpackMs / files),
			buildMs: Math.round(meshMs / meshes), pieces: meshes, coming: this.coming, open: this.#files, onChip: this.#bytes + this.#pictures.bytes };
	}
}
