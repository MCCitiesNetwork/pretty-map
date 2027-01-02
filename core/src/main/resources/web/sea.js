// Finds the colour for the open sea around the map: that of the map's own water, so that no edge shows between them.
import { UP } from './mesh-parts.js';
import { COARSEST, SIZE_OF_PIECE, widthOf } from './levels.js';

/** Layers are counted from here. */
const LOWEST = -64;
/** Water ends a little below the top of its block, so its surface may count as one layer lower. */
const TOLERANCE = 1;

/** Of the water in a coarsest piece: how much each colour counts. The farther out, the more, as that is what meets the sea. */
export function watersOf({ x, z }, faces, { sea, middle }) {
	const width = widthOf(COARSEST), cell = width / SIZE_OF_PIECE, surface = sea - LOWEST, found = new Map();
	for (let i = 0; i < faces.length; i += 2) {
		const place = faces[i], top = place >>> 12 & 511, colour = faces[i + 1] & 65535;
		if ((place >>> 21 & 7) !== UP || top > surface || top < surface - TOLERANCE) continue;
		const far = Math.hypot(x * width + (place & 63) * cell - middle[0], z * width + (place >>> 6 & 63) * cell - middle[1]);
		found.set(colour, (found.get(colour) ?? 0) + far);
	}
	return found;
}

/** The colour that counts most in all of them, as red, green and blue from 0 to 1. Undefined when there is no water. */
export function mostOf(waters) {
	const all = new Map();
	for (const water of waters) for (const [colour, much] of water) all.set(colour, (all.get(colour) ?? 0) + much);
	const [best] = [...all].sort((a, b) => b[1] - a[1]);
	// The ground has 6 bits of green and the pictures on it 5, which would show at the edge of the map
	return best && [(best[0] >> 11) / 31, Math.round((best[0] >> 5 & 63) * 31 / 63) / 31, (best[0] & 31) / 31];
}
