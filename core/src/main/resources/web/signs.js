// What stands on signs, for props.js, which loads this once somebody is close to one. The server paints the letters, so nothing that a
// player wrote is ever text here. A whole town is full of signs, so only those near the eye have a picture.
import { load } from './aside.js';
import { cornersOfSide, makeOwnLooks } from './own-looks.js';
import { BEND, FRAGMENT_START, LIGHT } from './shaders.js';

/** One side in dots, and how many signs lie beside and above each other on the sheet: the front of each above its back. */
const WIDE = 96, HIGH = 48, ACROSS = 16;
/** So many signs come in one file. SignFiles.java says the same. */
const AT_ONCE = 32;
/** Farther away, in blocks, nobody could read them. They fade out before that. */
export const REACH = 48;
const FADES_FROM = 32;
/** The signs around the eye are looked for again after so many blocks. Those that come into reach until then have a picture already. */
const STRIDE = 3;
/** Where not all of them have room, those in the picture come first: then again after one block, and after a turn by about a tenth of a right angle. */
const TURNS = 6;
/** So much more than the window counts as in the picture, as the camera may turn a little before that. */
const AROUND = 1.4;
/** In dots, and how many there are for each block: signs that hang have larger letters. */
const DOT = 1 / 96, LARGER = 1.35;
/** Just before the board, in blocks. */
const BEFORE = .0475;
/** For each sign, as props.js has them for things that stand somewhere. */
const NUMBERS = 14;
/** Browsers know numbers up to this exactly. */
const MOST = 2 ** 52;
/** What {@link placeOfSign} says, by how a sign stands. */
const PLACES = [];

const SHADERS = {
	vertex: `#version 300 es
precision highp float;
precision highp int;
uniform mat4 matrix;
uniform vec3 at;   // the point all places are relative to, relative to the eye
uniform vec3 size;   // how wide and high a picture is, and how many lie beside each other
uniform vec2 whole;   // how wide and high the sheet is
layout(location = 0) in vec3 corner;
layout(location = 1) in vec3 normal;
layout(location = 2) in vec2 place;
layout(location = 3) in vec4 stand;
layout(location = 4) in vec4 look;
out vec2 uv;
out float far;
flat out vec3 kind;   // the light on this side, that of the sky, and whether it glows
${BEND}
${LIGHT}

void main() {
	vec3 turned = vec3(look.x * corner.x - look.y * corner.z, length(look.xy) * corner.y, look.y * corner.x + look.x * corner.z);
	vec3 seen = turned + stand.xyz + at;
	gl_Position = matrix * vec4(bend(seen), 1);
	gl_Position.z -= gl_Position.w * 3e-6;   // just before the block, as shaders.js does with overlays
	vec2 n = normalize(vec2(-look.y, look.x) * normal.z);
	int light = int(stand.w + .5);
	kind = vec3(dot(n * n, vec2(n.x < 0. ? .66 : .78, n.y < 0. ? .72 : .9)), float(light & 7) / 6., (light & (normal.z > 0. ? 8 : 16)) != 0 ? 1. : 0.);
	far = length(seen);
	uv = (place + vec2(mod(look.z, size.z), floor(look.z / size.z)) * size.xy) / whole;
}`,
	fragment: FRAGMENT_START + LIGHT + `
uniform sampler2D sheet;
uniform vec2 whole;
in vec2 uv;
in float far;
flat in vec3 kind;

void main() {
	// Dots with sharp edges that are one pixel of the screen wide, or some lines of a letter would be twice as thick as others
	vec2 spot = uv * whole, seam = floor(spot + .5);
	spot = seam + clamp((spot - seam) / max(fwidth(spot), vec2(1e-5)), -.5, .5);
	vec4 colour = textureGrad(sheet, spot / whole, dFdx(uv), dFdy(uv));
	float amount = colour.a * (1. - smoothstep(${FADES_FROM}., ${REACH}., far));
	if (amount < .01) discard;
	result = vec4(fog(kind.z > 0. ? colour.rgb : colour.rgb * lightFrom(kind.x, 1., kind.y)), amount);
}`,
};

/** Takes a moment, in which the page goes on drawing. */
export async function makeSigns(gl) {
	return new Signs(await makeOwnLooks(gl, { corners: cornersOfSign(), wide: WIDE, high: 2 * HIGH, across: ACROSS, down: ACROSS, shaders: SHADERS,
		isLaidOver: true, bring }));
}

/** The corners of the front and the back of a sign that looks south, around the middle of what stands on it and in blocks. */
export function cornersOfSign() {
	const half = [WIDE * DOT / 2, HIGH * DOT / 2], down = [0, -1, 0], dots = [WIDE / 2, HIGH / 2];
	return new Float32Array([
		cornersOfSide([0, 0, 1], [1, 0, 0], down, [0, 0, BEFORE], half, [WIDE / 2, HIGH / 2], dots),
		cornersOfSide([0, 0, -1], [-1, 0, 0], down, [0, 0, -BEFORE], half, [WIDE / 2, HIGH * 3 / 2], dots),
	].flat(2));
}

/**
 * Where the middle of what stands on a sign is from the corner of its block, and where its east goes, as x, y, z, east and south.
 *
 * @param stand as SeenSigns.java says it
 */
export function placeOfSign(stand) {
	const isHanging = stand >= 20, way = isHanging ? stand - 20 : stand, isOnWall = way >= 16;
	const turn = (isOnWall ? (way - 16) * 4 : way) * Math.PI / 8, back = isOnWall && !isHanging ? 7 / 16 : 0, size = isHanging ? LARGER : 1;
	return [.5 + Math.sin(turn) * back, isHanging ? .305 : isOnWall ? .5 - 5 / 16 + 1 / 3 : .5 + 1 / 3, .5 - Math.cos(turn) * back,
		Math.cos(turn) * size, Math.sin(turn) * size];
}

/**
 * The signs of a piece of level 7, which stand behind its props.
 *
 * @param piece its bytes from there on. SeenSigns.java writes them
 */
export function readSigns(piece) {
	const view = new DataView(piece.buffer, piece.byteOffset, piece.length), [outside, inside, low, high] = [0, 4, 8, 12].map(at => view.getUint32(at, true));
	const count = outside + inside, column = i => piece.subarray(16 + i * count, 16 + (i + 1) * count);
	const [x, z, low8, high8, stand, light] = [0, 1, 2, 3, 4, 5].map(column);
	return { count, outside, texts: high * 2 ** 32 + low, x, z, y: Array.from(low8, (y, i) => y + high8[i] * 256), stand, light };
}

/**
 * The signs around the eye, as many as have room: first those in the picture, and of these the nearest.
 *
 * @param parts  { x, z, areRoomsSeen, signs, folder }: where the piece is, what {@link readSigns} says of it, and where its map lies
 * @param isSeen whether something is in the picture that is so many blocks from the eye: x, y and z
 */
export function nearest(parts, eye, version, isSeen = () => true, most = ACROSS * ACROSS) {
	const all = [], far = REACH + STRIDE + 1, reach = (REACH + STRIDE) ** 2;
	for (const part of parts) {
		const { x, z, areRoomsSeen, signs } = part, count = areRoomsSeen ? signs.count : signs.outside;
		const east = x * 64 - eye[0], south = z * 64 - eye[2];
		if (east > far || east < -far - 64 || south > far || south < -far - 64) continue;
		for (let i = 0; i < count; i++) {
			// Most of a town is too far away, and this happens in each picture while somebody moves
			const a = signs.x[i] + east, c = signs.z[i] + south;
			if (a > far || a < -far || c > far || c < -far) continue;
			const place = PLACES[signs.stand[i]] ??= placeOfSign(signs.stand[i]), dx = a + place[0], dy = signs.y[i] - eye[1] + place[1], dz = c + place[2];
			const square = dx * dx + dy * dy + dz * dz;
			// Those in the picture come before all others
			if (square < reach) all.push({ part, i, place, order: isSeen(dx, dy, dz) ? square : square + reach });
		}
	}
	return all.sort((a, b) => a.order - b.order).slice(0, most).map(({ part, i, place }) => {
		const { x, z, signs } = part;
		return { at: [x * 64 + signs.x[i] + place[0], signs.y[i] + place[1], z * 64 + signs.z[i] + place[2]], place, light: signs.light[i], name: nameOf(part, i, version) };
	});
}

/** By the signs of a piece: { version, all }. A browser finds the same text much quicker than another one with the same letters. */
const names = new WeakMap();

function nameOf({ x, z, signs, folder }, i, version) {
	let known = names.get(signs);
	if (known?.version !== version) names.set(signs, known = { version, all: [] });
	return known.all[i] ??= `${folder}signs/${x}_${z},${Math.floor(i / AT_ONCE)}.gz?v=${(signs.texts + version) % MOST}#${i % AT_ONCE}`;
}

/** @param matrix of the camera, from places relative to the eye to the window */
export function inPicture(matrix) {
	const onto = (row, x, y, z) => matrix[row] * x + matrix[row + 4] * y + matrix[row + 8] * z + matrix[row + 12];
	return (x, y, z) => {
		const ahead = onto(3, x, y, z);
		return ahead > 0 && Math.abs(onto(0, x, y, z)) < AROUND * ahead && Math.abs(onto(1, x, y, z)) < AROUND * ahead;
	};
}

/** @param names addresses of files, and behind a # which of the signs in there */
async function bring(names) {
	const files = new Map();
	for (const name of names) files.set(name.split('#')[0], null);
	await Promise.all([...files.keys()].map(async url => files.set(url, (await load(url)).bytes)));
	const size = WIDE * HIGH * 2 * 4;
	return { pictures: names.map(name => {
		const [url, i] = name.split('#');
		return files.get(url).subarray(i * size, (Number(i) + 1) * size);
	}), all: [...files.values()] };
}

/** Another text after a block, and after a turn. */
function viewOf({ eye, back, right }) {
	return `${eye.map(Math.round)} ${[...back, ...right].map(part => Math.round(part * TURNS))}`;
}

/** How often signs were looked for. Each time has its number, as own-looks.js compares those. */
let picks = 0;

class Signs {
	#looks;
	#key;
	#part;
	/** Where the eye was when the signs around it were looked for. */
	#eye = [];
	/** What tells whether others have a picture once not all have room. */
	#view;
	/** Of all that have a picture. Used again, as whoever flies needs others in each picture. */
	#numbers = new Float64Array(ACROSS * ACROSS * NUMBERS);
	/** What was read out of the bytes of each piece. */
	#read = new WeakMap();

	constructor(looks) {
		this.#looks = looks;
	}

	/** Files on their way. */
	get coming() {
		return this.#looks.coming;
	}

	/** @param parts as {@link nearest} takes them, but with bytes for `signs`, and with an id each. The others are as in own-looks.js */
	draw(parts, camera, use, origin, version) {
		const { eye, matrix } = camera, key = `${version} ${parts.map(part => part.id).join()}`, isFull = this.#part?.own.length === ACROSS * ACROSS;
		const view = isFull ? viewOf(camera) : this.#view;
		if (key !== this.#key || view !== this.#view || (eye[0] - this.#eye[0]) ** 2 + (eye[1] - this.#eye[1]) ** 2 + (eye[2] - this.#eye[2]) ** 2 > STRIDE ** 2) {
			this.#key = key;
			this.#eye = [...eye];
			// The place 3, the way its east goes, and light. The others stay 0
			const numbers = this.#numbers, all = parts.map(part => ({ ...part, signs: this.#signsOf(part.signs) }));
			const own = nearest(all, eye, version, inPicture(matrix)).map(({ at, place, light, name }, i) => {
				const from = i * NUMBERS;
				numbers.set(at, from);
				numbers[from + 3] = place[3];
				numbers[from + 5] = place[4];
				numbers[from + 13] = light;
				return { at: from, name };
			});
			this.#part = { id: picks++, x: 0, z: 0, amount: 1, numbers, own, end: numbers.length };
			this.#view = own.length === ACROSS * ACROSS ? viewOf(camera) : null;
		}
		return this.#looks.draw([this.#part], camera, use, origin);
	}

	#signsOf(bytes) {
		if (!this.#read.has(bytes)) this.#read.set(bytes, readSigns(bytes));
		return this.#read.get(bytes);
	}
}
