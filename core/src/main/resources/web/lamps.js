// Where lamps shine at night, on the graphics chip: only what lies around the middle of the picture, in three levels, each four
// times as rough as the one before. docs/map-format.md describes the files.
import { load } from './file.js';
import { touch } from './redraw.js';
import { Rooms } from './rooms.js';
import { Wishes } from './wishes.js';

/** Cells along each side of a file, files along each side of what is kept of a level, and how many blocks a cell of the first has. */
const WIDE = 256, KEPT = 8, BLOCKS = 2;
export const LEVELS = 3, KEPT_CELLS = WIDE * KEPT;
/** Nobody sees the finest level when so many blocks lie in a pixel. */
const FINEST_UNTIL = 6;
const AT_ONCE = 6, TRY_AGAIN = 5000, LOOK_EVERY = 60_000;
const LIGHT = 15, LIGHT_BITS = 4, HALF = WIDE * WIDE / 2;
const UNIT = 7;

export const cellOf = level => BLOCKS * 4 ** level;
const dark = new Uint16Array(WIDE * WIDE);

export class Lamps {
	#gl;
	#folder;
	#texture;
	/** The version of each file there is, by its name. */
	#versions = new Map();
	/** The light under cover, which nobody sees from afar. */
	rooms;
	/** What lies in each place of the texture: { name, version }. */
	#places = Array.from({ length: LEVELS * KEPT * KEPT }, () => ({ name: null, version: null }));
	#wishes;
	#timer;
	#isClosed = false;
	/** The first cells from the west and north that are kept of each level, as pairs. */
	corners = new Int32Array(LEVELS * 2);
	/** The first level that is kept from so far away. */
	finest = 0;

	constructor(gl, folder) {
		this.#gl = gl;
		this.#folder = `data/${folder}light/`;
		this.#texture = gl.createTexture();
		this.#bind();
		gl.texStorage3D(gl.TEXTURE_2D_ARRAY, 1, gl.R16UI, KEPT_CELLS, KEPT_CELLS, LEVELS);
		for (const kind of [gl.TEXTURE_MIN_FILTER, gl.TEXTURE_MAG_FILTER]) gl.texParameteri(gl.TEXTURE_2D_ARRAY, kind, gl.NEAREST);
		this.#wishes = new Wishes(this.#folder, AT_ONCE, ({ at }, bytes) => {
			this.#bind();
			this.#write(at, unpack(bytes));
		});
		this.rooms = new Rooms(gl, this.#folder, name => this.#versions.get(name) ?? null);
		this.#look();
	}

	#bind() {
		this.#gl.activeTexture(this.#gl.TEXTURE0 + UNIT);
		this.#gl.bindTexture(this.#gl.TEXTURE_2D_ARRAY, this.#texture);
	}

	/** Asks which files there are, now and then again: lamps that are built show once the server has saved them. */
	async #look() {
		let wait = LOOK_EVERY;
		try {
			if (!document.hidden) await this.#readList();
		} catch (error) {
			console.warn(error);
			wait = TRY_AGAIN;
		}
		if (!this.#isClosed) this.#timer = setTimeout(() => this.#look(), wait);
	}

	async #readList() {
		const { bytes } = await load(new URL(`${this.#folder}list.gz`, location).href), list = new Int32Array(bytes.buffer, 0, bytes.length >> 2);
		const versions = new Map();
		for (let i = 0; i < list.length; i += 4) versions.set(`${list[i]}/${list[i + 1]}_${list[i + 2]}`, list[i + 3] >>> 0);
		const isOther = versions.size !== this.#versions.size || [...versions].some(([name, version]) => this.#versions.get(name) !== version);
		this.#versions = versions;
		if (isOther && !this.#isClosed) touch();
	}

	/** Keeps what lies around the camera, and binds the texture. Returns the number of its unit. */
	keepAround(camera, x) {
		const { z, blocksPerPixel } = camera, wanted = [];
		this.#bind();
		this.finest = blocksPerPixel < FINEST_UNTIL ? 0 : 1;
		for (let level = this.finest; level < LEVELS; level++) {
			const width = WIDE * cellOf(level), west = Math.round(x / width) - KEPT / 2, north = Math.round(z / width) - KEPT / 2;
			this.corners.set([west * WIDE, north * WIDE], level * 2);
			for (let i = 0; i < KEPT * KEPT; i++) {
				const column = west + i % KEPT, row = north + (i / KEPT | 0), name = `${level}/${column}_${row}`;
				const at = [modulo(column), modulo(row), level], place = this.#places[(level * KEPT + at[1]) * KEPT + at[0]];
				const version = this.#versions.get(name) ?? null;
				if (place.name !== name || version === null) {
					if (place.version !== null) this.#write(at, dark);
					Object.assign(place, { name, version: null });
				}
				if (place.version === version) continue;
				const square = [column * width, row * width, width];
				if (!camera.isSquareBeside(...square)) continue;
				const far = Math.hypot((column + .5) * width - x, (row + .5) * width - z) / width;
				wanted.push({ name, version, place, at, far, isAhead: !camera.seesSquare(...square) });
			}
		}
		this.#wishes.set(wanted.sort((a, b) => a.isAhead - b.isAhead || a.far - b.far));
		return UNIT;
	}

	#write([column, row, level], cells) {
		const gl = this.#gl;
		gl.texSubImage3D(gl.TEXTURE_2D_ARRAY, 0, column * WIDE, row * WIDE, level, WIDE, WIDE, 1, gl.RED_INTEGER, gl.UNSIGNED_SHORT, cells);
	}

	close() {
		this.#isClosed = true;
		clearTimeout(this.#timer);
		this.#wishes.close();
		this.#gl.deleteTexture(this.#texture);
		this.rooms.close();
	}
}

const modulo = value => (value % KEPT + KEPT) % KEPT;

/** Four bits of light for each cell, and then for each that is lit how much higher it lies than the lit one before. */
function unpack(bytes) {
	const cells = new Uint16Array(WIDE * WIDE);
	let at = HALF, height = 0;
	for (let i = 0; i < cells.length; i++) {
		const light = bytes[i >> 1] >> (i & 1) * LIGHT_BITS & LIGHT;
		if (!light) continue;
		height = height + bytes[at++] & 255;
		cells[i] = height << LIGHT_BITS | light;
	}
	return cells;
}
