// The heads of players in their own skins, for own-looks.js. props.js loads this once it is needed.
import { bringNumbered, cornersOfSide, makeOwnLooks } from './own-looks.js';
import { parts } from './parts.js';

/** The part of a skin that a head wears, in dots, and how many lie beside and above each other on the sheet. */
const WIDE = 64, HIGH = 16, ACROSS = 16, DOWN = 64;

export async function makeHeads(gl) {
	const bring = bringNumbered('heads', WIDE * HIGH * 4), looks = await makeOwnLooks(gl, { corners: cornersOfHead(), wide: WIDE, high: HIGH,
		across: ACROSS, down: DOWN, async bring(names) {
			const { pictures, all } = await bring(names);
			// The server has not got the skin of one without any dot, and says when it has
			return { pictures: pictures.map(picture => picture.some(part => part) ? picture : null), all };
		} });
	parts.on(':skins', { hear: numbers => looks.hear(numbers), forget() {} });
	return looks;
}

/**
 * The corners of a head that looks north, around its middle and in blocks, six for each side: the head itself, and the hat around it,
 * which lies to the right of it in the skin.
 */
export function cornersOfHead() {
	const all = [];
	// A hair larger than the block that it covers
	for (const [half, right] of [[4.01 / 16, 0], [4.26 / 16, 32]]) {
		const sides = [
			// The normal, how the skin goes to the right and down on it, and where its part of the skin begins
			[[1, 0, 0], [0, 0, -1], [0, 8]],
			[[-1, 0, 0], [0, 0, 1], [16, 8]],
			[[0, 0, -1], [-1, 0, 0], [8, 8]],
			[[0, 0, 1], [1, 0, 0], [24, 8]],
		].map(([normal, along, from]) => [normal, along, [0, -1, 0], from]);
		sides.push([[0, 1, 0], [-1, 0, 0], [0, 0, -1], [8, 0]], [[0, -1, 0], [-1, 0, 0], [0, 0, -1], [16, 0]]);
		for (const [normal, along, down, [u, v]] of sides) {
			all.push(...cornersOfSide(normal, along, down, normal.map(n => n * half), [half, half], [right + u + 4, v + 4], [3.98, 3.98]));
		}
	}
	return new Float32Array(all.flat());
}
