// The boxes that mounts are made of, as the game has them. Sizes are in dots of their pictures, 16 to a block. As in the game, y points
// down, and what looks at you has negative z. rides.js says how the parts move, and mount-painter.js draws them.

/** The numbers of a corner: place 3, normal 3, place in the picture 2, part 1. */
export const CORNER = 9;
/** Colours of neighbours must not get in at the edges. */
const INSET = .02;
/** The ground lies this far below 0 for animals, and for what only lies there. */
const ANIMAL = 24.016;

/** [part, where in the picture, corner, size, and what is not as usual: how far it stands off] */
const cube = (part, uv, corner, size, more = {}) => ({ part, uv, corner, size, ...more });

/** A ghast that wears a harness is a little smaller, or it would look out of it. */
const SQUEEZED = .9375;
/** x, z and how long they are. */
const TENTACLES = [[-3.75, -5, 5], [1.25, -5, 7], [6.25, -5, 4], [-6.25, 0, 5], [-1.25, 0, 5], [3.75, 0, 7], [-3.75, 5, 8], [1.25, 5, 8], [6.25, 5, 5]];

/**
 * By kind: how large it is, where the ground is, and its parts by name, each with the place of its joint, how it is turned there while
 * nothing moves, and how large it is.
 */
export const BODIES = {
	'happy-ghast': {
		scale: 4, ground: ANIMAL,
		parts: {
			body: { at: [0, 16, 0], scale: SQUEEZED },
			...Object.fromEntries(TENTACLES.map(([x, z], i) => [`tentacle${i}`, { at: [x * SQUEEZED, 16 + 7 * SQUEEZED, z * SQUEEZED], scale: SQUEEZED }])),
			harness: { at: [0, 24, 0] },
			goggles: { at: [0, 14, -5.5] },
		},
	},
};

/** By the first word of a look: how large the picture is that the places in it count on, and the boxes that wear it. */
export const WEARS = {
	ghast: {
		size: [64, 64],
		cubes: [cube('body', [0, 0], [-8, -8, -8], [16, 16, 16]),
			...TENTACLES.map(([, , long], i) => cube(`tentacle${i}`, [0, 0], [-1, 0, -1], [2, long, 2]))],
	},
	harness: {
		size: [64, 64],
		cubes: [cube('harness', [0, 0], [-8, -16, -8], [16, 16, 16]), cube('goggles', [0, 32], [-8, -2.5, -2.5], [16, 5, 5], { off: .15 })],
	},
};

/** The first word of a name, which says which boxes wear it. */
export const wordOf = name => name.split(/[-#]/, 1)[0];

/** Returns the corners of all triangles of one look, for a body with these parts. */
export function makeMount({ parts }, { size: [wide, high], cubes }) {
	const numbers = [], names = Object.keys(parts);
	for (const { part, uv: [u, v], corner, size: [w, h, d], off = 0 } of cubes) {
		const [x0, y0, z0] = corner.map(value => value - off);
		const [x1, y1, z1] = [w, h, d].map((value, i) => corner[i] + value + off);
		// The normal, the corners, and where the picture of the side begins and ends, as the first corner has the end of its u
		const sides = [
			[[0, -1, 0], [[x1, y0, z1], [x0, y0, z1], [x0, y0, z0], [x1, y0, z0]], u + d, v, u + d + w, v + d],
			[[0, 1, 0], [[x1, y1, z0], [x0, y1, z0], [x0, y1, z1], [x1, y1, z1]], u + d + w, v + d, u + d + 2 * w, v],
			[[-1, 0, 0], [[x0, y0, z0], [x0, y0, z1], [x0, y1, z1], [x0, y1, z0]], u, v + d, u + d, v + d + h],
			[[0, 0, -1], [[x1, y0, z0], [x0, y0, z0], [x0, y1, z0], [x1, y1, z0]], u + d, v + d, u + d + w, v + d + h],
			[[1, 0, 0], [[x1, y0, z1], [x1, y0, z0], [x1, y1, z0], [x1, y1, z1]], u + d + w, v + d, u + 2 * d + w, v + d + h],
			[[0, 0, 1], [[x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1]], u + 2 * d + w, v + d, u + 2 * (d + w), v + d + h],
		];
		for (const [normal, corners, left, top, right, bottom] of sides) {
			if (left === right || top === bottom) continue;
			const inU = Math.sign(right - left) * INSET, inV = Math.sign(bottom - top) * INSET;
			const places = [[right - inU, top + inV], [left + inU, top + inV], [left + inU, bottom - inV], [right - inU, bottom - inV]];
			for (const i of [0, 1, 2, 0, 2, 3]) numbers.push(...corners[i], ...normal, places[i][0] / wide, places[i][1] / high, names.indexOf(part));
		}
	}
	return new Float32Array(numbers);
}

/**
 * How each part lies in the world, as numbers for the graphics chip: 16 for each, in blocks from the feet, looking towards positive z.
 *
 * @param turns how parts are turned that do not just hang there, by name, as [x, y, z] in radians
 */
export function placesOf({ scale, ground, parts }, turns = {}) {
	const all = [];
	for (const [name, { at: [x, y, z], turn = [0, 0, 0], scale: own = 1 }] of Object.entries(parts)) {
		const [a, b, c] = turns[name] ?? turn, k = scale * own / 16, dot = scale / 16;
		const [sa, ca, sb, cb, sc, cc] = [Math.sin(a), Math.cos(a), Math.sin(b), Math.cos(b), Math.sin(c), Math.cos(c)];
		// First around x, then y, then z. The world has y and z the other way round
		all.push(k * cb * cc, -k * cb * sc, k * sb, 0,
			k * (sa * sb * cc - ca * sc), -k * (sa * sb * sc + ca * cc), -k * sa * cb, 0,
			k * (ca * sb * cc + sa * sc), -k * (ca * sb * sc - sa * cc), -k * ca * cb, 0,
			x * dot, (ground - y) * dot, -z * dot, 1);
	}
	return new Float32Array(all);
}
