// What displays of text say, for props.js, which loads this once there are any. The server paints the letters, as with signs, so nothing
// that a player wrote is ever text here. Each has a picture of its own size, so each is a call of its own: only the nearest are drawn.
import { load } from './aside.js';
import { free } from './free.js';
import { makeProgramAside } from './graphics.js';
import { touch } from './redraw.js';
import { BEND, FRAGMENT_START, LIGHT } from './shaders.js';
import { Slots } from './slots.js';

/** So many have a picture at the same time. */
export const MOST = 128;
/** Nobody can read letters farther away than this, in blocks, when they have their usual size. They fade out before that. */
export const REACH = 96;
const FADES_FROM = .7;
/** How large a dot is, in blocks. */
const DOT = .025;
/** The nearest are looked for again after so many blocks. */
const STRIDE = 1;
/** Before the dots of each picture. DisplayFiles.java writes it. */
const HEAD = 32;
/** How a display turns towards the eye, in the order of DisplayText.java. */
const FIXED = 0, VERTICAL = 1, HORIZONTAL = 2;
/** Texture 3 is in use for the pictures of furniture as well. */
const SHEET_UNIT = 3;

const SHADERS = {
	vertex: `#version 300 es
precision highp float;
precision highp int;
uniform mat4 matrix;
uniform vec3 corner;   // the lower left one, relative to the eye
uniform vec3 across;
uniform vec3 up;
out vec2 uv;
out float far;
${BEND}

void main() {
	vec2 place = vec2(gl_VertexID & 1, gl_VertexID >> 1);
	vec3 seen = corner + across * place.x + up * place.y;
	gl_Position = matrix * vec4(bend(seen), 1);
	gl_Position.z -= gl_Position.w * 3e-6;   // just before a block that it lies on, as shaders.js does with overlays
	far = length(seen);
	uv = vec2(place.x, 1. - place.y);
}`,
	fragment: FRAGMENT_START + LIGHT + `
uniform sampler2D sheet;
uniform vec2 whole;   // how wide and high the picture is
uniform vec3 kind;   // the light of the sky, how much is shown, and how far away nobody can read it any more
in vec2 uv;
in float far;

void main() {
	// Dots with sharp edges that are one pixel of the screen wide, as signs.js has them
	vec2 spot = uv * whole, seam = floor(spot + .5);
	spot = seam + clamp((spot - seam) / max(fwidth(spot), vec2(1e-5)), -.5, .5);
	vec4 colour = textureGrad(sheet, spot / whole, dFdx(uv), dFdy(uv));
	float amount = kind.y * (1. - smoothstep(${FADES_FROM} * kind.z, kind.z, far));
	if (colour.a * amount < .01) discard;
	result = vec4(fog(colour.rgb / colour.a * lightFrom(1., 1., kind.x)) * colour.a, colour.a) * amount;
}`,
};

/** Takes a moment, in which the page goes on drawing. */
export async function makeDisplayTexts(gl) {
	return new DisplayTexts(gl, await makeProgramAside(gl, SHADERS));
}

const times = (turn, [x, y, z]) => [0, 1, 2].map(i => turn[i] * x + turn[i + 3] * y + turn[i + 6] * z);
const cross = (a, b) => [0, 1, 2].map(i => a[(i + 1) % 3] * b[(i + 2) % 3] - a[(i + 2) % 3] * b[(i + 1) % 3]);
const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
const radians = degrees => degrees * Math.PI / 180;

/** How a display that turns stands for this camera, as nine numbers like those in files. */
function turnedTo({ right, back }, { turns, yaw, pitch }) {
	if (turns === FIXED) return [1, 0, 0, 0, 1, 0, 0, 0, 1];
	if (turns !== VERTICAL && turns !== HORIZONTAL) return [...right, ...cross(back, right), ...back];
	// Around the way up either as the camera or as it was put, and up and down the other way round
	const side = turns === VERTICAL ? right : [Math.cos(radians(yaw)), 0, Math.sin(radians(yaw))];
	const lean = turns === VERTICAL ? radians(pitch) : -Math.asin(Math.max(-1, Math.min(1, back[1])));
	const level = cross(side, [0, 1, 0]), [c, s] = [Math.cos(lean), Math.sin(lean)];
	return [...side, ...[0, 1, 2].map(i => (i === 1 ? c : 0) + level[i] * s), ...[0, 1, 2].map(i => level[i] * c - (i === 1 ? s : 0))];
}

/**
 * Where the picture of a text is, from the place of its display: its lower left corner, and how far it goes across and up.
 *
 * @param look { wide, high, turns, yaw, pitch, move } as {@link readTexts} has it
 * @param turn nine numbers of level 7
 */
export function sheetOf(look, turn, camera) {
	const all = turnedTo(camera, look), east = times(all, turn.slice(0, 3)), top = times(all, turn.slice(3, 6));
	// Its middle is above the place, and its last line stands on it. The picture reaches a dot beyond that
	const from = times(all, look.move).map((part, i) => part - east[i] * (look.wide - 2) / 2 * DOT - top[i] * DOT);
	return { from, across: east.map(part => part * look.wide * DOT), up: top.map(part => part * look.high * DOT) };
}

/** The game shows them from the front alone. @param corner relative to the eye */
export const isFront = (corner, across, up) => dot(cross(across, up), corner) < 0;

/** The pictures in a file, as { wide, high, turns, yaw, pitch, move, dots }. */
export function readTexts(bytes) {
	const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.length), all = [];
	for (let at = 0; at < bytes.length;) {
		const [wide, high, turns] = [0, 4, 8].map(i => view.getUint32(at + i, true));
		const [yaw, pitch, ...move] = [12, 16, 20, 24, 28].map(i => view.getFloat32(at + i, true));
		const end = at + HEAD + wide * high * 4;
		all.push({ wide, high, turns, yaw, pitch, move, dots: bytes.subarray(at + HEAD, end) });
		at = end;
	}
	return all;
}

/**
 * The texts that somebody could read, those that look largest first.
 *
 * @param parts as props.js has them
 * @param zoom how much nearer all looks than it is, as the camera goes far away and zooms in when it looks from above
 */
export function nearest(parts, eye, zoom = 1) {
	const all = [];
	for (const { x, z, folder, own, numbers, end, amount } of parts) {
		for (const { at, name } of own) {
			if (at >= end) continue;
			const place = [numbers[at] + x * 64, numbers[at + 1], numbers[at + 2] + z * 64], turn = Array.from(numbers.subarray(at + 3, at + 12));
			const size = Math.hypot(...turn.slice(3, 6)), far = Math.hypot(...place.map((part, i) => part - eye[i])) / Math.max(size, 1e-6) / zoom;
			if (far < REACH + STRIDE) all.push({ place, turn, reach: size * REACH * zoom, far, light: numbers[at + 13], amount, name: `${folder}texts/${x}_${z},${name}` });
		}
	}
	return all.sort((a, b) => a.far - b.far).slice(0, MOST);
}

/** @param names each with the address of its piece and its number. Those of a piece come in one file */
async function bring(names, version) {
	const files = new Map(), found = new Map();
	for (const name of names) {
		const cut = name.lastIndexOf(','), piece = name.slice(0, cut);
		files.set(piece, [...files.get(piece) ?? [], name.slice(cut + 1)]);
	}
	const all = await Promise.all([...files].map(async ([piece, numbers]) => {
		const { bytes } = await load(`${piece},${numbers.join()}.gz?v=${version}`);
		readTexts(bytes).forEach((look, i) => found.set(`${piece},${numbers[i]}`, look));
		return bytes;
	}));
	return { found, all };
}

class DisplayTexts {
	#gl;
	#program;
	#corners;
	#slots;
	#version;
	#frame = 0;
	#key;
	#near = [];
	/** By their slot: a look without its dots, and with a `sheet` when there is anything to see. */
	#looks = [];

	constructor(gl, program) {
		this.#gl = gl;
		this.#program = program;
		this.#corners = gl.createVertexArray();
	}

	/** Files on their way. */
	get coming() {
		return this.#slots?.coming ?? 0;
	}

	/** Parameters as in own-looks.js. */
	draw(parts, camera, use, origin, version) {
		if (version !== this.#version) this.#begin(version);
		const { eye } = camera, zoom = camera.reach / camera.d;
		const key = `${eye.map(at => Math.round(at / STRIDE))} ${Math.round(Math.log2(zoom) * 8)} ${parts.map(({ id, amount }) => `${id} ${amount}`).join()}`;
		if (key !== this.#key || !this.#slots.isSettled) {
			if (key !== this.#key) this.#near = nearest(parts, eye, zoom);
			this.#key = key;
			this.#frame++;
			for (const { name } of this.#near) this.#slots.want(name, this.#frame);
			this.#slots.send(this.#frame);
		}
		const seen = [];
		for (const one of this.#near) {
			const look = this.#looks[this.#slots.at(one.name)];
			if (!look?.sheet) continue;
			const { from, across, up } = sheetOf(look, one.turn, camera), corner = from.map((part, i) => part + one.place[i] - eye[i]);
			if (isFront(corner, across, up)) seen.push({ ...one, look, corner, across, up });
		}
		// What is behind another one has to be there first
		if (seen.length) this.#drawAll(seen.sort((a, b) => b.far * b.reach - a.far * a.reach), use);
		return seen.length;
	}

	#begin(version) {
		this.#version = version;
		this.#key = undefined;
		for (const look of this.#looks) this.#gl.deleteTexture(look?.sheet ?? null);
		this.#looks = [];
		const slots = this.#slots = new Slots(MOST, async names => {
			const { found, all } = await bring(names, version);
			return { show: () => {
				// Meanwhile letters may look different
				if (slots === this.#slots) for (const name of names) this.#show(slots.at(name), found.get(name));
				all.forEach(free);
				touch();
			} };
		});
	}

	#show(slot, { dots, ...look }) {
		if (slot === undefined) return;
		const gl = this.#gl;
		gl.deleteTexture(this.#looks[slot]?.sheet ?? null);
		this.#looks[slot] = look;
		if (!look.wide) return;
		look.sheet = gl.createTexture();
		gl.activeTexture(gl.TEXTURE0 + SHEET_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, look.sheet);
		gl.texStorage2D(gl.TEXTURE_2D, 1 + Math.floor(Math.log2(Math.max(look.wide, look.high))), gl.RGBA8, look.wide, look.high);
		gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, 0, look.wide, look.high, gl.RGBA, gl.UNSIGNED_BYTE, dots);
		gl.generateMipmap(gl.TEXTURE_2D);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
	}

	#drawAll(seen, use) {
		const gl = this.#gl, at = use(this.#program);
		gl.uniform1i(at.sheet, SHEET_UNIT);
		gl.activeTexture(gl.TEXTURE0 + SHEET_UNIT);
		gl.bindVertexArray(this.#corners);
		gl.enable(gl.BLEND);
		// The colours in the pictures are multiplied already
		gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
		gl.depthMask(false);
		for (const { look, corner, across, up, light, amount, reach } of seen) {
			gl.bindTexture(gl.TEXTURE_2D, look.sheet);
			gl.uniform3f(at.corner, ...corner);
			gl.uniform3f(at.across, ...across);
			gl.uniform3f(at.up, ...up);
			gl.uniform2f(at.whole, look.wide, look.high);
			gl.uniform3f(at.kind, light, amount, reach);
			gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
		}
		gl.depthMask(true);
		gl.disable(gl.BLEND);
	}
}
