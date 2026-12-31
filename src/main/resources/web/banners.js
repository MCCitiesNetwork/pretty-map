// The cloths of banners with their patterns, for own-looks.js. props.js loads this once it is needed.
import { cornersOfSide, makeOwnLooks } from './own-looks.js';

/** A cloth in dots, to each side, and how many lie beside and above each other on the sheet. */
const SIZE = 48, ACROSS = 24;

export function makeBanners(gl) {
	return makeOwnLooks(gl, { corners: cornersOfCloth(), wide: SIZE, high: SIZE, across: ACROSS, down: ACROSS,
		address: (names, version) => `data/banners/${names.join()}.gz?v=${version}` });
}

/**
 * The corners of a cloth that looks south, around its middle and in blocks, six for each side. In the picture it lies unfolded: its
 * narrow west, its front, its narrow east and its back beside each other, and above them its upper and its lower end.
 */
export function cornersOfCloth() {
	// A dot of it is two thirds of a dot of a block wide. A hair larger than the block that it covers
	const [x, y, z] = [20, 40, 1].map(dots => dots / 48 + .001), up = [0, -1, 0];
	return new Float32Array([
		cornersOfSide([-1, 0, 0], [0, 0, 1], up, [-x, 0, 0], [z, y], [.5, 21], [.48, 19.98]),
		cornersOfSide([0, 0, 1], [1, 0, 0], up, [0, 0, z], [x, y], [11, 21], [9.98, 19.98]),
		cornersOfSide([1, 0, 0], [0, 0, -1], up, [x, 0, 0], [z, y], [21.5, 21], [.48, 19.98]),
		cornersOfSide([0, 0, -1], [-1, 0, 0], up, [0, 0, -z], [x, y], [32, 21], [9.98, 19.98]),
		cornersOfSide([0, 1, 0], [1, 0, 0], [0, 0, 1], [0, y, 0], [x, z], [11, .5], [9.98, .48]),
		cornersOfSide([0, -1, 0], [1, 0, 0], [0, 0, 1], [0, -y, 0], [x, z], [31, .5], [9.98, .48]),
	].flat(2));
}
