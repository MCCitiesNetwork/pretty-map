// A map that is wrapped around a ball runs together in one point at each pole. A round patch covers that, in the colour that
// most of the land and sea around it has. Only planets load this.
import { load } from './file.js';
import { COARSEST, widthOf } from './levels.js';
import { SIZE, WIDE, readGround } from './piece.js';

/** Which part of the way from the equator to a pole gives the colour: it lies just outside the patch. */
const FROM = .84, TO = .92;
/** Colours that differ less than this count as the same. */
const ALIKE = 40;

/** Returns the colours around the north and the south pole, from 0 to 1. Null for one without any land or water. */
export async function coloursAtPoles(city) {
	const { middle, half } = city.about, long = half[1], cell = widthOf(COARSEST) / SIZE;
	const bands = [[middle[1] - long * TO, middle[1] - long * FROM], [middle[1] + long * FROM, middle[1] + long * TO]];
	const found = [[], []], files = new Map();
	for (const [x, z] of city.places(COARSEST)) {
		const top = z * cell * SIZE;
		if (!bands.some(([from, to]) => top < to && top + cell * SIZE > from)) continue;
		const name = `${x >> 1}_${z >> 1}`;
		if (!files.has(name)) files.set(name, city.address(COARSEST, x >> 1, z >> 1));
	}
	await Promise.all(Array.from(files, async ([name, url]) => {
		const { bytes } = await load(url), [x, z] = name.split('_').map(Number), lengths = new Uint32Array(bytes.slice(0, 16).buffer);
		for (let i = 0, from = 16; i < 4; from += lengths[i++]) {
			if (lengths[i]) gather(bytes.subarray(from, from + lengths[i]), x * 2 + (i & 1), z * 2 + (i >> 1));
		}
	}));
	return found.map(mostCommon);

	function gather(bytes, pieceX, pieceZ) {
		const { heights, red, green, blue } = readGround(bytes);
		for (let z = 0; z < SIZE; z++) {
			const at = (pieceZ * SIZE + z + .5) * cell, pole = bands.findIndex(([from, to]) => at >= from && at <= to);
			if (pole < 0) continue;
			for (let x = 0; x < SIZE; x++) {
				const i = (z + 1) * WIDE + x + 1;
				if (heights[i] && Math.abs((pieceX * SIZE + x + .5) * cell - middle[0]) < half[0]) found[pole].push([red[i], green[i], blue[i]]);
			}
		}
	}
}

/** The mean of the largest group of similar colours. The mean of all would be a mud that is nowhere on the map. */
export function mostCommon(colours) {
	const groups = new Map();
	for (const colour of colours) {
		const name = colour.map(value => value >> 5).join();
		if (!groups.has(name)) groups.set(name, []);
		groups.get(name).push(colour);
	}
	if (!groups.size) return null;
	const [largest] = [...groups.values()].sort((a, b) => b.length - a.length), about = mean(largest);
	return mean(colours.filter(colour => Math.hypot(...colour.map((value, i) => value - about[i])) < ALIKE)).map(value => value / 255);
}

const mean = colours => [0, 1, 2].map(i => colours.reduce((sum, colour) => sum + colour[i], 0) / colours.length);
