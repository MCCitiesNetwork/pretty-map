// The levels of the map, from real blocks to the whole city. docs/map-format.md describes them.

/** Real blocks. Their files are those of level 0, where cells would be as large as blocks. */
export const BLOCKS = -1;
/** Levels up to this one are made of cells, coarser ones of columns. */
export const LAST_CELLS = 2;
/** The rough city: loaded first everywhere, it stands in for finer levels until they are here. */
export const ROUGH = 3;
export const COARSEST = 6;
/** Not a level: the files of what stands on the real blocks lie beside those of the levels. */
export const PROPS = 7;
/** Neither are these: what level 2 and 3 wear on top. The next ones are for level 4 to 6. */
export const PICTURES = 8, LAST_PICTURES = 11;
/** Nothing in the world is higher than this many blocks. */
export const TALLEST = 384;

/** How many cells or columns wide a piece is. */
export const SIZE_OF_PIECE = 64;
/** How many blocks wide a piece is. */
export const widthOf = level => SIZE_OF_PIECE * 2 ** Math.max(level, 0);
/** The level of the four pieces that cover one of this level. */
export const finerThan = level => level === 1 ? BLOCKS : level - 1;
export const nameOf = (level, x, z) => `${level}/${x}_${z}`;

/** Small whole numbers are what a Map finds fastest. Pieces that share one would lie two million blocks apart. */
export const placeOf = (x, z) => (x & 0x7fff) << 15 | z & 0x7fff;

/** Something for pieces of all levels, by level, x and z. A name for each of them in each picture would be a lot of garbage. */
export class ByPlace {
	#levels = Array.from({ length: COARSEST - BLOCKS + 1 }, () => new Map());

	get(level, x, z) {
		return this.#levels[level - BLOCKS].get(placeOf(x, z));
	}

	set(level, x, z, value) {
		this.#levels[level - BLOCKS].set(placeOf(x, z), value);
	}

	delete(level, x, z) {
		this.#levels[level - BLOCKS].delete(placeOf(x, z));
	}

	clear() {
		for (const places of this.#levels) places.clear();
	}

	get size() {
		return this.#levels.reduce((sum, { size }) => sum + size, 0);
	}

	/** All there are, as a list. */
	get all() {
		return this.#levels.flatMap(places => [...places.values()]);
	}
}

/** All coarser pieces that cover this one, as level, x and z. */
export function placesAbove(level, x, z) {
	const places = [], finest = Math.max(level, 0);
	for (let coarser = finest + 1; coarser <= COARSEST; coarser++) {
		places.push([coarser, x >> coarser - finest, z >> coarser - finest]);
	}
	return places;
}

/** And their names. */
export const namesAbove = (level, x, z) => placesAbove(level, x, z).map(place => nameOf(...place));
