// The boxes that mounts are made of, as the game has them. Sizes are in dots of their pictures, 16 to a block. As in the game, y points
// down, and what looks at you has negative z. rides.js says how the parts move, and mount-painter.js draws them.

/** The numbers of a corner: place 3, normal 3, place in the picture 2, part 1. */
export const CORNER = 9;
/** Colours of neighbours must not get in at the edges. */
const INSET = .02;
/** How far the ground lies below 0. */
const ANIMAL = 24.016, AFLOAT = 6, CUSHION = 4;
const QUARTER = Math.PI / 2;
/** What tilts does so around this height, in blocks. */
const TILTING = .375;

/** What is not as usual: how far it stands off, and whether it is the mirror picture of what it wears. */
const cube = (part, uv, corner, size, more = {}) => ({ part, uv, corner, size, ...more });

/** Of a strider: where they stand on its right and left, where they lie in its picture, and how far they hang. */
const BRISTLES = [['top', -5, -6, [16, 33], .8727], ['middle', -1, -2, [16, 49], 1.1345], ['bottom', 4, 3, [16, 65], 1.2217]];

/** A ghast that wears a harness is a little smaller, or it would look out of it. */
const SQUEEZED = .9375;
/** x, z and how long they are. */
const TENTACLES = [[-3.75, -5, 5], [1.25, -5, 7], [6.25, -5, 4], [-6.25, 0, 5], [-1.25, 0, 5], [3.75, 0, 7], [-3.75, 5, 8], [1.25, 5, 8], [6.25, 5, 5]];

const LEGS = ['right_front_leg', 'left_front_leg', 'right_hind_leg', 'left_hind_leg'];
const legsAt = (...places) => Object.fromEntries(LEGS.map((name, i) => [name, { at: places[i] }]));

/** Donkeys and mules have long ears, which lean outwards on the leaning head, and chests. */
const horse = scale => ({
	scale, ground: ANIMAL,
	parts: {
		...legsAt([-4, 14, -10], [4, 14, -10], [-4, 14, 7], [4, 14, 7]),
		body: { at: [0, 11, 5] },
		head: { at: [0, 4, -12], turn: [.5236, 0, 0] },
		tail: { at: [0, 6, 7], turn: [.5236, 0, 0] },
		reins: { at: [0, 4, -12] },
		right_ear: { at: [-1.25, -6.6603, -13.5359], turn: [.7705, .1298, -.228] },
		left_ear: { at: [1.25, -6.6603, -13.5359], turn: [.7705, -.1298, .228] },
		right_chest: { at: [-6, 3, 5], turn: [0, QUARTER, 0] },
		left_chest: { at: [6, 3, 5], turn: [0, -QUARTER, 0] },
	},
});

/** @param y how much lower everything but the legs is */
const camel = (y, legs, tail) => ({
	scale: 1, ground: ANIMAL,
	parts: {
		...legs,
		body: { at: [0, 4 + y, 9.5] },
		head: { at: [0, 1 + y, -10] },
		hump: { at: [0, -8 + y, -.5] },
		tail: { at: [0, -5 + y, 13], turn: [tail, 0, 0] },
		right_ear: { at: [-2.5, -20 + y, -19.5] },
		left_ear: { at: [2.5, -20 + y, -19.5] },
	},
});

/** The chest of boats and rafts, whose lower half stands at this height. */
const chest = y => ({
	chest: { at: [-2, y, -6], turn: [0, -QUARTER, 0] },
	lid: { at: [-2, y - 4, -6], turn: [0, -QUARTER, 0] },
	lock: { at: [-1, y - 1, -1], turn: [0, -QUARTER, 0] },
});
const paddles = y => ({
	left_paddle: { at: [3, y, 9], turn: [0, 0, .1963] },
	right_paddle: { at: [3, y, -9], turn: [0, Math.PI, .1963] },
});

/**
 * By kind: how large it is, where the ground is, and its parts by name, each with the place of its joint, how it is turned there while
 * nothing moves, and how large it is. Boats, carts and cushions do not look ahead in the game's numbers, so `ahead` is how far they are turned.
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
	boat: {
		scale: 1, ground: AFLOAT, ahead: QUARTER,
		parts: {
			bottom: { at: [0, 3, 1], turn: [QUARTER, 0, 0] },
			left: { at: [0, 4, 9] },
			right: { at: [0, 4, -9], turn: [0, Math.PI, 0] },
			front: { at: [15, 4, 0], turn: [0, QUARTER, 0] },
			back: { at: [-15, 4, 4], turn: [0, 3 * QUARTER, 0] },
			...paddles(-5),
			...chest(-5),
		},
	},
	raft: {
		scale: 1, ground: AFLOAT, ahead: QUARTER,
		parts: { bottom: { at: [0, -2.1, 1], turn: [QUARTER, 0, 0] }, ...paddles(-4), ...chest(-10.1) },
	},
	minecart: {
		scale: 1, ground: AFLOAT,
		parts: {
			bottom: { at: [0, 4, 0], turn: [QUARTER, 0, 0] },
			left: { at: [0, 4, -7], turn: [0, Math.PI, 0] },
			right: { at: [0, 4, 7] },
			back: { at: [9, 4, 0], turn: [0, QUARTER, 0] },
			front: { at: [-9, 4, 0], turn: [0, 3 * QUARTER, 0] },
		},
	},
	cushion: { scale: 1, ground: CUSHION, ahead: Math.PI, parts: { cushion: { at: [0, 0, 0] } } },
	pig: {
		scale: 1, ground: ANIMAL,
		parts: { ...legsAt([-3, 18, -5], [3, 18, -5], [-3, 18, 7], [3, 18, 7]), head: { at: [0, 12, -6] }, body: { at: [0, 11, 2], turn: [QUARTER, 0, 0] } },
	},
	strider: {
		scale: 1, ground: ANIMAL,
		parts: {
			left_leg: { at: [4, 8, 0] },
			right_leg: { at: [-4, 8, 0] },
			body: { at: [0, 2, 0] },
			...Object.fromEntries(BRISTLES.flatMap(([row, right, left, , lean]) => [
				[`right_${row}`, { at: [-8, 2 + right, -8], turn: [0, 0, -lean] }],
				[`left_${row}`, { at: [8, 2 + left, -8], turn: [0, 0, lean] }],
			])),
		},
	},
	llama: {
		scale: 1, ground: ANIMAL,
		parts: {
			...legsAt([-3.5, 10, -5], [3.5, 10, -5], [-3.5, 10, 6], [3.5, 10, 6]),
			head: { at: [0, 7, -6] },
			body: { at: [0, 5, 2], turn: [QUARTER, 0, 0] },
			right_chest: { at: [-8.5, 3, 3], turn: [0, QUARTER, 0] },
			left_chest: { at: [5.5, 3, 3], turn: [0, QUARTER, 0] },
		},
	},
	horse: horse(1.1),
	donkey: horse(.87),
	mule: horse(.92),
	'skeleton-horse': horse(1),
	'zombie-horse': horse(1),
	camel: camel(0, legsAt([-4.9, 1, -10.5], [4.9, 1, -10.5], [-4.9, 1, 9.5], [4.9, 1, 9.5]), 0),
	'sitting-camel': camel(19.9, {
		right_front_leg: { at: [-4.9, 21.6, 1.5], turn: [-QUARTER, .1745, 0] },
		left_front_leg: { at: [4.9, 21.6, 1.5], turn: [-QUARTER, -.1745, 0] },
		right_hind_leg: { at: [-5.9, 21.5, 14.5], turn: [-QUARTER, .2618, 0] },
		left_hind_leg: { at: [5.9, 21.5, 14.5], turn: [-QUARTER, -.2618, 0] },
	}, .8727),
};

const boat = [
	cube('bottom', [0, 0], [-14, -9, -3], [28, 16, 3]),
	cube('left', [0, 43], [-14, -7, -1], [28, 6, 2]),
	cube('right', [0, 35], [-14, -7, -1], [28, 6, 2]),
	cube('front', [0, 27], [-8, -7, -1], [16, 6, 2]),
	cube('back', [0, 19], [-13, -7, -1], [18, 6, 2]),
	...rowing([62, 0], [62, 20]),
];
const raft = [
	cube('bottom', [0, 0], [-14, -11, -4], [28, 20, 4]),
	cube('bottom', [0, 0], [-14, -9, -8], [28, 16, 4]),
	...rowing([0, 24], [40, 24]),
];
const boatChest = [
	cube('chest', [0, 76], [0, 0, 0], [12, 8, 12]),
	cube('lid', [0, 59], [0, 0, 0], [12, 4, 12]),
	cube('lock', [0, 59], [0, 0, 0], [2, 4, 1]),
];

function rowing(left, right) {
	return [
		cube('left_paddle', left, [-1, 0, -5], [2, 2, 18]),
		cube('left_paddle', left, [-1.001, -3, 8], [1, 6, 7]),
		cube('right_paddle', right, [-1, 0, -5], [2, 2, 18]),
		cube('right_paddle', right, [.001, -3, 8], [1, 6, 7]),
	];
}

const llamaHead = [cube('head', [0, 14], [-4, -16, -6], [8, 18, 6])], llamaBody = [cube('body', [29, 0], [-6, -10, -7], [12, 18, 10])];
const pigBody = cube('body', [28, 8], [-5, -10, -7], [10, 16, 8]);
const striderBody = cube('body', [0, 0], [-8, -6, -8], [16, 14, 16]);
const standingOff = (off, cubes) => cubes.map(one => ({ ...one, off }));

/** All horses, without the ears. */
const horseBody = [
	cube('body', [0, 32], [-5, -8, -17], [10, 10, 22], { off: .05 }),
	cube('tail', [42, 36], [-1.5, 0, 0], [3, 14, 4]),
	cube('head', [0, 35], [-2.05, -6, -2], [4, 12, 7]),
	cube('head', [0, 13], [-3, -11, -2], [6, 5, 7]),
	cube('head', [56, 36], [-1, -11, 5.01], [2, 16, 2]),
	cube('head', [0, 25], [-2, -11, -7], [4, 5, 5]),
	cube('right_front_leg', [48, 21], [-1, -1.01, -1.9], [4, 11, 4]),
	cube('left_front_leg', [48, 21], [-3, -1.01, -1.9], [4, 11, 4], { isMirrored: true }),
	cube('right_hind_leg', [48, 21], [-1, -1.01, -1], [4, 11, 4]),
	cube('left_hind_leg', [48, 21], [-3, -1.01, -1], [4, 11, 4], { isMirrored: true }),
];
const horseEars = [cube('head', [19, 16], [-2.55, -13, 4], [2, 3, 1], { off: -.001 }), cube('head', [19, 16], [.55, -13, 4], [2, 3, 1], { off: -.001 })];

/** Of llamas and pigs only the legs are the same on both sides. */
const four = (uv, corner, size, isMirrored = false) => LEGS.map((name, i) => cube(name, uv, corner, size, { isMirrored: isMirrored && i % 2 === 1 }));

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
	boat: { size: [128, 64], cubes: boat },
	chestboat: { size: [128, 128], cubes: [...boat, ...boatChest] },
	raft: { size: [128, 64], cubes: raft },
	chestraft: { size: [128, 128], cubes: [...raft, ...boatChest] },
	minecart: {
		size: [64, 32],
		cubes: [cube('bottom', [0, 10], [-10, -8, -1], [20, 16, 2]), ...['left', 'right', 'front', 'back'].map(side => cube(side, [0, 0], [-8, -9, -1], [16, 8, 2]))],
	},
	cushion: { size: [64, 64], cubes: [cube('cushion', [0, 0], [-8, 0, -8], [16, 4, 16], { off: -.005 })] },
	pig: {
		size: [64, 64],
		cubes: [pigBody, cube('head', [0, 0], [-4, -4, -8], [8, 8, 8]), cube('head', [16, 16], [-2, 0, -9], [4, 3, 1]),
			...four([0, 16], [-2, 0, -2], [4, 6, 4], true), { ...pigBody, uv: [28, 32], off: .5 }],
	},
	pigsaddle: { size: [64, 64], cubes: standingOff(.5, [pigBody]) },
	strider: {
		size: [64, 128],
		cubes: [striderBody, cube('left_leg', [0, 55], [-2, 0, -2], [4, 16, 4]), cube('right_leg', [0, 32], [-2, 0, -2], [4, 16, 4]),
			...BRISTLES.flatMap(([row, , , uv]) => [cube(`right_${row}`, uv, [-12, 0, 0], [12, 0, 16], { isMirrored: true }), cube(`left_${row}`, uv, [0, 0, 0], [12, 0, 16])])],
	},
	stridersaddle: { size: [64, 128], cubes: [striderBody] },
	llama: {
		size: [128, 64],
		cubes: [...llamaHead, ...llamaBody, cube('head', [0, 0], [-2, -14, -10], [4, 4, 9]), cube('head', [17, 0], [-4, -19, -4], [3, 3, 2]),
			cube('head', [17, 0], [1, -19, -4], [3, 3, 2]), ...four([29, 29], [-2, 0, -2], [4, 14, 4])],
	},
	llamachests: { size: [128, 64], cubes: [cube('right_chest', [45, 28], [-3, 0, 0], [8, 8, 3]), cube('left_chest', [45, 41], [-3, 0, 0], [8, 8, 3])] },
	carpet: { size: [128, 64], cubes: standingOff(.5, [...llamaHead, ...llamaBody]) },
	horse: { size: [64, 64], cubes: [...horseBody, ...horseEars] },
	marks: { size: [64, 64], cubes: [...horseBody, ...horseEars] },
	armor: { size: [64, 64], cubes: horseBody.map(one => ({ ...one, off: (one.off ?? 0) || .1 })) },
	donkey: { size: [64, 64], cubes: [...horseBody, ...['right_ear', 'left_ear'].map(ear => cube(ear, [0, 12], [-1, -7, 0], [2, 7, 1]))] },
	chests: { size: [64, 64], cubes: ['right_chest', 'left_chest'].map(side => cube(side, [26, 21], [-4, 0, -2], [8, 8, 3])) },
	horsesaddle: {
		size: [64, 64],
		cubes: [cube('body', [26, 0], [-5, -8, -9], [10, 9, 9], { off: .5 }), cube('head', [1, 1], [-3, -11, -1.9], [6, 5, 6], { off: .22 }),
			cube('head', [19, 0], [-2, -11, -4], [4, 5, 2], { off: .2 }), cube('head', [29, 5], [2, -9, -6], [1, 2, 2]), cube('head', [29, 5], [-3, -9, -6], [1, 2, 2]),
			cube('reins', [32, 2], [3.1, -6, -8], [0, 3, 16]), cube('reins', [32, 2], [-3.1, -6, -8], [0, 3, 16])],
	},
	camel: {
		size: [128, 128],
		cubes: [
			cube('body', [0, 25], [-7.5, -12, -23.5], [15, 12, 27]),
			cube('hump', [74, 0], [-4.5, -5, -5.5], [9, 5, 11]),
			cube('tail', [122, 0], [-1.5, 0, 0], [3, 14, 0]),
			cube('head', [60, 24], [-3.5, -7, -15], [7, 8, 19]),
			cube('head', [21, 0], [-3.5, -21, -15], [7, 14, 7]),
			cube('head', [50, 0], [-2.5, -21, -21], [5, 5, 6]),
			cube('right_ear', [67, 0], [-2.5, .5, -1], [3, 1, 2]),
			cube('left_ear', [45, 0], [-.5, .5, -1], [3, 1, 2]),
			...[[0, 26], [0, 0], [94, 16], [58, 16]].map((uv, i) => cube(LEGS[i], uv, [-2.5, 2, -2.5], [5, 21, 5])),
		],
	},
	camelsaddle: {
		size: [128, 128],
		cubes: [
			...standingOff(.05, [
				cube('body', [74, 64], [-4.5, -17, -15.5], [9, 5, 11]),
				cube('body', [92, 114], [-3.5, -20, -15.5], [7, 3, 11]),
				cube('body', [0, 89], [-7.5, -12, -23.5], [15, 12, 27]),
				cube('head', [60, 87], [-3.5, -7, -15], [7, 8, 19]),
				cube('head', [21, 64], [-3.5, -21, -15], [7, 14, 7]),
				cube('head', [50, 64], [-2.5, -21, -21], [5, 5, 6]),
			]),
			cube('head', [74, 70], [2.5, -19, -18], [1, 2, 2]),
			cube('head', [74, 70], [-3.5, -19, -18], [1, 2, 2], { isMirrored: true }),
			cube('head', [98, 42], [3.51, -18, -17], [0, 7, 15]),
			cube('head', [84, 57], [-3.5, -18, -2], [7, 7, 0]),
			cube('head', [98, 42], [-3.51, -18, -17], [0, 7, 15]),
		],
	},
};

/** The first word of a name, which says which boxes wear it. */
export const wordOf = name => name.split(/[-#]/, 1)[0];

/** Returns the corners of all triangles of one look, for a body with these parts. */
export function makeMount({ parts }, { size: [wide, high], cubes }) {
	const numbers = [], names = Object.keys(parts);
	for (const { part, uv: [u, v], corner, size: [w, h, d], off = 0, isMirrored = false } of cubes) {
		const [start, y0, z0] = corner.map(value => value - off);
		const [end, y1, z1] = [w, h, d].map((value, i) => corner[i] + value + off);
		const [x0, x1] = isMirrored ? [end, start] : [start, end];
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
			const [out, ...others] = normal;
			for (const i of isMirrored ? [2, 1, 0, 3, 2, 0] : [0, 1, 2, 0, 2, 3]) {
				numbers.push(...corners[i], isMirrored ? -out : out, ...others, places[i][0] / wide, places[i][1] / high, names.indexOf(part));
			}
		}
	}
	return new Float32Array(numbers);
}

/**
 * How each part lies in the world, as numbers for the graphics chip: 16 for each, in blocks from the feet, looking towards positive z.
 *
 * @param tilt how far it points up, towards where its x points, in radians
 * @param turns how parts are turned that do not just hang there, by name, as [x, y, z] in radians
 */
export function placesOf({ scale, ground, ahead = 0, parts }, turns = {}, tilt = 0) {
	const all = [], place = (x, y, z, w) => {
		const [s, c] = [Math.sin(ahead), Math.cos(ahead)], up = y - w * TILTING;
		const [east, high] = tilt ? [x * Math.cos(tilt) - up * Math.sin(tilt), x * Math.sin(tilt) + up * Math.cos(tilt) + w * TILTING] : [x, y];
		all.push(east * c - z * s, high, z * c + east * s, w);
	};
	for (const [name, { at: [x, y, z], turn = [0, 0, 0], scale: own = 1 }] of Object.entries(parts)) {
		const [a, b, c] = turns[name] ?? turn, k = scale * own / 16, dot = scale / 16;
		const [sa, ca, sb, cb, sc, cc] = [Math.sin(a), Math.cos(a), Math.sin(b), Math.cos(b), Math.sin(c), Math.cos(c)];
		// First around x, then y, then z. The world has y and z the other way round
		place(k * cb * cc, -k * cb * sc, k * sb, 0);
		place(k * (sa * sb * cc - ca * sc), -k * (sa * sb * sc + ca * cc), -k * sa * cb, 0);
		place(k * (ca * sb * cc + sa * sc), -k * (ca * sb * sc - sa * cc), -k * ca * cb, 0);
		place(x * dot, (ground - y) * dot, -z * dot, 1);
	}
	return new Float32Array(all);
}
