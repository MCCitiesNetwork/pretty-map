// The boxes a player is made of, as the game has them, and a plain skin for who has none. Sizes are in dots of the skin:
// a player is 32 high, stands on 0 and looks towards positive z.

/** The numbers of a corner: place 3, which way is out 3, normal 3, place in the skin 2, part 1. */
export const CORNER = 12;
/** Skins are this wide and high. */
export const SIZE = 64;
export const HEIGHT = 32;
/** Which boxes move together. The shader in figure-painter.js knows these numbers. */
const BODY = 0, RIGHT_ARM = 1, LEFT_ARM = 2, RIGHT_LEG = 3, LEFT_LEG = 4, HEAD = 5, RIGHT_WING = 6, LEFT_WING = 7;
/** Colours of neighbours must not get in at the edges. */
const INSET = .02;
/** What is worn over the skin stands off this far, hats a little more. */
const WORN = .25, HAT = .5;

/** Each as part, corner, size, where it lies in the skin, where what is worn over it lies, and how far that stands off. */
const boxesFor = arm => [
	[HEAD, [-4, 24, -4], [8, 8, 8], [0, 0], [32, 0], HAT],
	[BODY, [-4, 12, -2], [8, 12, 4], [16, 16], [16, 32], WORN],
	[RIGHT_ARM, [-4 - arm, 12, -2], [arm, 12, 4], [40, 16], [40, 32], WORN],
	[LEFT_ARM, [4, 12, -2], [arm, 12, 4], [32, 48], [48, 48], WORN],
	[RIGHT_LEG, [-4, 0, -2], [4, 12, 4], [0, 16], [0, 32], WORN],
	[LEFT_LEG, [0, 0, -2], [4, 12, 4], [16, 48], [0, 48], WORN],
];

/** The left wing as the game has it: its joint is at WING_JOINT, and it is a little larger than its picture. */
const WING = [[-5, 4, -4], [10, 20, 2], [22, 0], 1];
export const WING_JOINT = [5, 24, -2];
/** The numbers of corners of both wings. They come last and have a picture of their own. */
export const WING_CORNERS = 2 * 36;

/** Returns the corners of all triangles. Slim arms are three dots wide. */
export function makeModel(isSlim) {
	const numbers = [];
	for (const [part, corner, size, skin, worn, off] of boxesFor(isSlim ? 3 : 4)) {
		addBox(numbers, part, corner, size, skin, 0);
		addBox(numbers, part, corner, size, worn, off);
	}
	const [corner, size, skin, off] = WING, wing = [];
	addBox(wing, LEFT_WING, corner, size, skin, off);
	numbers.push(...wing);
	// The right one is its mirror picture
	for (let i = 0; i < wing.length; i += CORNER) {
		const [x, y, z, outX, outY, outZ, normalX, ...rest] = wing.slice(i, i + CORNER);
		numbers.push(-x, y, z, -outX, outY, outZ, -normalX, ...rest.slice(0, -1), RIGHT_WING);
	}
	return new Float32Array(numbers);
}

function addBox(numbers, part, corner, [w, h, d], [u, v], off) {
	// The normal, the left upper corner of the picture, where its right and its lower edge go, and its place and size
	const sides = [
		[[-1, 0, 0], [-1, 1, -1], [0, 0, 1], [0, -1, 0], u, v + d, d, h],
		[[0, 0, 1], [-1, 1, 1], [1, 0, 0], [0, -1, 0], u + d, v + d, w, h],
		[[1, 0, 0], [1, 1, 1], [0, 0, -1], [0, -1, 0], u + d + w, v + d, d, h],
		[[0, 0, -1], [1, 1, -1], [-1, 0, 0], [0, -1, 0], u + d + w + d, v + d, w, h],
		[[0, 1, 0], [-1, 1, -1], [1, 0, 0], [0, 0, 1], u + d, v, w, d],
		[[0, -1, 0], [-1, -1, -1], [1, 0, 0], [0, 0, 1], u + d + w, v, w, d],
	];
	for (const [normal, start, right, down, left, top, width, height] of sides) {
		for (const [x, y] of [[0, 0], [0, 1], [1, 0], [1, 0], [0, 1], [1, 1]]) {
			const out = start.map((value, i) => value + 2 * (right[i] * x + down[i] * y));
			const place = corner.map((value, i) => value + (out[i] > 0 ? [w, h, d][i] : 0) + out[i] * off);
			numbers.push(...place, ...out, ...normal, (left + (x ? width - INSET : INSET)) / SIZE,
				(top + (y ? height - INSET : INSET)) / SIZE, part);
		}
	}
}

/** Grey like no-face.svg, with the same face. */
export function plainSkin() {
	// Worked out by hand, as reading a canvas back holds up the page
	const skin = new ImageData(SIZE, SIZE), pixels = new DataView(skin.data.buffer);
	const paint = (colour, ...areas) => {
		const pixel = (parseInt(colour.slice(1), 16) << 8 | 255) >>> 0;
		for (const [left, top, width, height] of areas) {
			for (let y = top; y < top + height; y++) for (let x = left; x < left + width; x++) pixels.setUint32((y * SIZE + x) * 4, pixel);
		}
	};
	paint('#98a1ae', [0, 0, 32, 16], [40, 16, 16, 16], [32, 48, 16, 16]);
	paint('#6b7482', [8, 0, 8, 8], [0, 8, 32, 2], [0, 10, 9, 1], [15, 10, 17, 1], [24, 11, 8, 3]);
	paint('#333a45', [9, 12, 2, 1], [13, 12, 2, 1]);
	paint('#7d8694', [11, 14, 2, 1]);
	paint('#5d6675', [16, 16, 24, 16], [40, 16, 16, 9], [32, 48, 16, 9]);
	paint('#3f4753', [0, 16, 16, 16], [16, 48, 16, 16]);
	paint('#2b313b', [0, 30, 16, 2], [16, 62, 16, 2]);
	return skin;
}
