// The table of quads for the graphics chip: five pixels each, 400 quads in a row. shaders.js reads it the same way.
export const QUADS_IN_ROW = 400, PIXELS = 5;

/** Takes the columns of shapes.json.gz. block-shapes.js says what they are. */
export function tableOf(quads) {
	const [x, y, z, ax, ay, az, bx, by, bz, u, v, au, av, bu, bv, picture, tint, side, bits] = quads;
	const count = x.length, isOverlay = bits.map(b => b & 1), isGlass = bits.map(b => b >> 1 & 1);
	// Five pixels of four numbers each
	const order = [x, y, z, u, ax, ay, az, v, bx, by, bz, au, av, bu, bv, picture, tint, side, isOverlay, isGlass];
	const table = new Float32Array(QUADS_IN_ROW * order.length * Math.ceil(count / QUADS_IN_ROW));
	order.forEach((column, k) => {
		for (let i = 0; i < count; i++) table[i * order.length + k] = column[i];
	});
	return table;
}
