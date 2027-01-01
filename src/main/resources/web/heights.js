// How high the roofs and the ground are, one number for each 8 x 8 blocks. The page knows rough heights of the whole world,
// and exact ones only of the places it needs. docs/map-format.md describes the files.

/** Heights are halved to fit into a byte, and counted from the bottom of the world. */
export const BOTTOM = -64;
export const ROOFS = 0, GROUND = 1;

/** Spots are 8 blocks wide, rough ones 8 spots, and places with exact heights 64 spots. */
const SPOT_BITS = 3, ROUGH_BITS = 3, PLACE_BITS = 6, PLACE = 1 << PLACE_BITS;
/** So many bits of x and z tell where in its place a block is. */
export const BLOCK_BITS = SPOT_BITS + PLACE_BITS;
export const BYTES = PLACE * PLACE * 2;
/** So many places are kept that nobody needs just now. */
const KEPT = 64;

/** The names of the places that a camera needs first: where it looks, and where it stands. index.html does the same. */
export function namesFor({ size, west, north }, [x, z, d, p = 0, r = 0]) {
	const back = d * Math.sin(p * Math.PI / 180), turn = r * Math.PI / 180, last = size - 1 >> PLACE_BITS;
	const inside = (at, from) => (from >> BLOCK_BITS) + Math.min(last, Math.max(0, (at >> BLOCK_BITS) - (from >> BLOCK_BITS)));
	const nameAt = (x, z) => `${inside(x, west)}_${inside(z, north)}`;
	return [...new Set([nameAt(x, z), nameAt(x - back * Math.sin(turn), z + back * Math.cos(turn))])];
}

export class Heights {
	#size;
	#west;
	#north;
	/** The highest roof and the lowest ground of 8 x 8 spots each. */
	#rough;
	/** By number: { name, bytes, used, users, promise, late }. Without bytes they are on their way, and `late` is what changed meanwhile. */
	#places = new Map();
	#load;
	#onNews;
	/** Places that are sent for together. */
	#asked = [];
	#time = 0;
	/** The middles of what `keepAround` keeps, and all of it. */
	#middles = '';
	#around = new Set();

	/**
	 * @param rough those of a world of another size, as just after its area has changed, count as if nothing was known
	 * @param load gets names, and promises their bytes, one after the other. It has to go on until it has them
	 * @param onNews is called when exact heights have come
	 */
	constructor({ size, west, north }, rough, load, onNews) {
		this.#size = size;
		this.#west = west;
		this.#north = north;
		const count = (size >> ROUGH_BITS) ** 2 * 2;
		this.#rough = rough?.length === count ? rough : new Uint8Array(count);
		this.#load = load;
		this.#onNews = onNews;
	}

	/** The names of all places it has, or waits for. */
	get names() {
		return [...this.#places.values()].map(({ name }) => name);
	}

	/** Takes places that are here already. */
	put(names, bytes) {
		names.forEach((name, i) => {
			const [x, z] = name.split('_').map(Number), number = this.#numberOf(x << BLOCK_BITS, z << BLOCK_BITS);
			this.#places.set(number, { name, number, bytes: bytes.slice(i * BYTES, (i + 1) * BYTES), used: 0, users: 0 });
		});
	}

	#spot(at, from) {
		return Math.min(this.#size - 1, Math.max(0, at - from >> SPOT_BITS));
	}

	#numberOf(x, z) {
		return (this.#spot(z, this.#north) >> PLACE_BITS) * (this.#size >> PLACE_BITS) + (this.#spot(x, this.#west) >> PLACE_BITS);
	}

	/** A place, which is sent for when nobody has done so. */
	#place(number) {
		let place = this.#places.get(number);
		if (!place) {
			const wide = this.#size >> PLACE_BITS;
			place = { name: `${number % wide + (this.#west >> BLOCK_BITS)}_${(number / wide | 0) + (this.#north >> BLOCK_BITS)}`,
				number, bytes: null, users: 0, late: [] };
			place.promise = new Promise(resolve => {
				place.resolve = resolve;
			});
			this.#places.set(number, place);
			if (this.#asked.push(place) === 1) queueMicrotask(() => this.#ask());
		}
		place.used = ++this.#time;
		return place;
	}

	async #ask() {
		const places = this.#asked;
		this.#asked = [];
		const all = await this.#load(places.map(({ name }) => name));
		places.forEach((place, i) => {
			place.bytes = all.slice(i * BYTES, (i + 1) * BYTES);
			for (const [spot, height] of place.late) place.bytes[spot] = height;
			place.late = null;
			this.#refreshRough(place);
		});
		for (const place of places) place.resolve();
		this.#onNews();
	}

	/** Rough heights become exact again. */
	#refreshRough({ number, bytes }, only) {
		const places = this.#size >> PLACE_BITS, wide = this.#size >> ROUGH_BITS, inPlace = PLACE >> ROUGH_BITS;
		const west = number % places * inPlace, north = (number / places | 0) * inPlace;
		for (const plane of [ROOFS, GROUND]) {
			for (let i = 0; i < inPlace * inPlace; i++) {
				if (only !== undefined && only !== plane * inPlace * inPlace + i) continue;
				const row = i / inPlace | 0, column = i % inPlace, from = (plane * PLACE + (row << ROUGH_BITS)) * PLACE + (column << ROUGH_BITS);
				let value = bytes[from];
				for (let k = 0; k < 64; k++) {
					const height = bytes[from + (k >> 3) * PLACE + (k & 7)];
					if (plane === ROOFS ? height > value : height < value) value = height;
				}
				this.#rough[(plane * wide + north + row) * wide + west + column] = value;
			}
		}
	}

	/**
	 * Takes over what is different now: the place of each height in a list of all, and then its new number. Where exact
	 * heights are not here, the rough ones only grow apart, so that they still leave nothing out.
	 */
	change(changes) {
		const size = this.#size, wide = size >> ROUGH_BITS, touched = new Map();
		for (let i = 0; i < changes.length; i += 2) {
			const height = changes[i + 1], line = Math.floor(changes[i] / size), column = changes[i] % size;
			const plane = line < size ? ROOFS : GROUND, row = line - plane * size;
			const place = this.#places.get((row >> PLACE_BITS) * (size >> PLACE_BITS) + (column >> PLACE_BITS));
			const x = column & PLACE - 1, z = row & PLACE - 1, spot = (plane * PLACE + z) * PLACE + x;
			if (place?.bytes) {
				place.bytes[spot] = height;
				const inPlace = PLACE >> ROUGH_BITS, square = (plane * inPlace + (z >> ROUGH_BITS)) * inPlace + (x >> ROUGH_BITS);
				touched.set(`${place.number} ${square}`, [place, square]);
				continue;
			}
			place?.late.push([spot, height]);
			const rough = (plane * wide + (row >> ROUGH_BITS)) * wide + (column >> ROUGH_BITS);
			this.#rough[rough] = Math[plane === ROOFS ? 'max' : 'min'](this.#rough[rough], height);
		}
		for (const [place, square] of touched.values()) this.#refreshRough(place, square);
	}

	/**
	 * Loads places again in which much is different. Only the rough heights of those that nobody needs are kept. Whoever calls
	 * this has to wait for it before the next `renew` or `change`.
	 */
	async renew(names) {
		const all = await this.#load(names);
		for (const [i, name] of names.entries()) {
			const [x, z] = name.split('_').map(Number), number = this.#numberOf(x << BLOCK_BITS, z << BLOCK_BITS);
			const bytes = all.slice(i * BYTES, (i + 1) * BYTES), place = this.#places.get(number);
			// It may be on its way since before the change
			if (place && !place.bytes) await place.promise;
			if (place) place.bytes = bytes;
			this.#refreshRough({ number, bytes });
		}
	}

	/** How high the roofs of a square reach, in blocks from the bottom of the world. Knows nothing of single masts. */
	highestIn(x, z, width) {
		let highest = 0;
		this.#eachRough(x, z, width, ROOFS, height => {
			highest = Math.max(highest, height);
		});
		return highest * 2;
	}

	/** The same for the lowest ground. */
	lowestIn(x, z, width) {
		let lowest = 255;
		this.#eachRough(x, z, width, GROUND, height => {
			lowest = Math.min(lowest, height);
		});
		return lowest * 2;
	}

	/** Both for a rectangle of any size, from the lowest ground to the highest roof. */
	rangeIn(west, north, east, south) {
		let lowest = 255, highest = 0;
		this.#eachRough(west, north, east - west, GROUND, height => {
			lowest = Math.min(lowest, height);
		}, south - north);
		this.#eachRough(west, north, east - west, ROOFS, height => {
			highest = Math.max(highest, height);
		}, south - north);
		return [lowest * 2, highest * 2];
	}

	/** Also of a line, which has no width: at least one block counts. */
	#eachRough(x, z, width, plane, look, depth = width) {
		const wide = this.#size >> ROUGH_BITS, rough = (at, from) => this.#spot(at, from) >> ROUGH_BITS;
		const west = rough(x, this.#west), east = rough(x + Math.max(width, 1) - 1, this.#west);
		const north = rough(z, this.#north), south = rough(z + Math.max(depth, 1) - 1, this.#north);
		for (let row = north; row <= south; row++) {
			for (let column = west; column <= east; column++) look(this.#rough[(plane * wide + row) * wide + column]);
		}
	}

	/** How high the roofs or the ground are at a block. Null when that is not here yet: it is on its way then. */
	at(x, z, plane) {
		const column = this.#spot(x, this.#west), row = this.#spot(z, this.#north);
		const { bytes } = this.#place((row >> PLACE_BITS) * (this.#size >> PLACE_BITS) + (column >> PLACE_BITS));
		if (!bytes) return null;
		return bytes[(plane * PLACE + (row & PLACE - 1)) * PLACE + (column & PLACE - 1)] * 2 + BOTTOM;
	}

	/** The same, or something lower as long as it is not here. */
	atLeast(x, z, plane) {
		return this.at(x, z, plane) ?? this.lowestIn(x, z, 1) + BOTTOM;
	}

	/** Sends for what lies around these blocks, so that it is here before the camera is. Lets go of what is far away. */
	keepAround(blocks) {
		const middles = blocks.map(([x, z]) => this.#numberOf(x, z));
		if (middles.join() === this.#middles) return;
		this.#middles = middles.join();
		this.#around = new Set(middles);
		const step = 1 << BLOCK_BITS;
		for (const [x, z] of blocks) {
			for (let i = 0; i < 9; i++) this.#around.add(this.#numberOf(x + (i % 3 - 1) * step, z + ((i / 3 | 0) - 1) * step));
		}
		for (const number of this.#around) this.#place(number);
		this.#letGo();
	}

	#letGo() {
		if (this.#places.size <= KEPT) return;
		const idle = [...this.#places.values()].filter(({ number, bytes, users }) => bytes && !users && !this.#around.has(number));
		idle.sort((a, b) => b.used - a.used);
		for (const { number } of idle.slice(KEPT)) this.#places.delete(number);
	}

	/**
	 * Calls `use` once `at` knows all of these blocks: right away when it does already, and otherwise later. Returns
	 * whether it did so right away.
	 *
	 * @param blocks x and z of each
	 */
	when(blocks, use) {
		const places = [...new Set(blocks.map(([x, z]) => this.#numberOf(x, z)))].map(number => this.#place(number));
		for (const place of places) place.users++;
		const finish = async () => {
			try {
				await use(this);
			} finally {
				for (const place of places) place.users--;
				this.#letGo();
			}
		};
		const missing = places.filter(({ bytes }) => !bytes);
		if (missing.length) Promise.all(missing.map(({ promise }) => promise)).then(finish);
		else finish();
		return !missing.length;
	}
}
