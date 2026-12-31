// Draws the heads of players in their own skins, over the usual head that stands there as a block. props.js loads this once it is
// needed. All heads have the same shape, so one call draws them all, however many skins there are.
import { load } from './file.js';
import { free } from './free.js';
import { makeProgramAside } from './graphics.js';
import { Slots } from './head-slots.js';
import { touch } from './redraw.js';
import { BEND, FADE, FRAGMENT_START, LIGHT } from './shaders.js';

/** The part of a skin that a head wears, in dots, and how many lie beside and above each other on the sheet. */
const WIDE = 64, HIGH = 16, ACROSS = 16, DOWN = 64, BYTES = WIDE * HIGH * 4;
/** The sheet can be halved so often before the sides of a head mix. */
const HALVINGS = 3;
/** Numbers on the graphics chip for each: place 3, light, the way its east goes 2, the place of its skin, how much of it is shown. */
const NUMBERS = 8;
/** Of one corner: place 3, which way its side looks 3, place in the skin 2. */
const PER_CORNER = 8;
/** Texture 3 is in use for the pictures of furniture as well. */
const SHEET_UNIT = 3;

const SHADERS = {
	vertex: `#version 300 es
precision highp float;
precision highp int;
uniform mat4 matrix;
uniform vec3 at;   // the point all places are relative to, relative to the eye
layout(location = 0) in vec3 corner;
layout(location = 1) in vec3 normal;
layout(location = 2) in vec2 place;
layout(location = 3) in vec4 stand;
layout(location = 4) in vec4 look;
out vec2 uv;
flat out vec3 kind;   // the light on this side, that of the sky, and how much of the head is shown
${BEND}
${LIGHT}

vec3 turned(vec3 v) {
	return vec3(look.x * v.x - look.y * v.z, v.y, look.y * v.x + look.x * v.z);
}

void main() {
	gl_Position = matrix * vec4(bend(turned(corner) + stand.xyz + at), 1);
	gl_Position.z -= gl_Position.w * 3e-6;   // just before the block, as shaders.js does with overlays
	vec3 n = turned(normal);
	kind = vec3(dot(n * n, vec3(n.x < 0. ? .66 : .78, n.y < 0. ? .55 : 1., n.z < 0. ? .72 : .9)), stand.w, look.w);
	float slot = look.z;
	uv = (place + vec2(mod(slot, ${ACROSS}.) * ${WIDE}., floor(slot / ${ACROSS}.) * ${HIGH}.)) / vec2(${ACROSS * WIDE}., ${DOWN * HIGH}.);
}`,
	fragment: FRAGMENT_START + FADE.replace('uniform float amount;', '') + LIGHT + `
uniform sampler2D sheet;
in vec2 uv;
flat in vec3 kind;

void main() {
	if (grain() >= kind.z) discard;
	vec4 colour = texture(sheet, uv);
	colour.a = clamp((colour.a - .4) / max(fwidth(colour.a), .001) + .5, 0., 1.);
	if (colour.a <= 0.) discard;
	result = vec4(fog(colour.rgb * lightFrom(kind.x, 1., kind.y)), colour.a);
}`,
};

/** Takes a moment, in which the page goes on drawing. */
export async function makeHeads(gl) {
	return new Heads(gl, await makeProgramAside(gl, SHADERS));
}

/**
 * The corners of a head that looks north, around its middle and in blocks, six for each side: the head itself, and the hat around it,
 * which lies to the right of it in the skin.
 */
export function cornersOfHead() {
	const all = [];
	// A hair larger than the block that it covers
	for (const [half, right] of [[4.01, 0], [4.26, 32]]) {
		const sides = [
			// The normal, how the skin goes to the right and down on it, and where its part of the skin begins
			[[1, 0, 0], [0, 0, -1], [0, 8]],
			[[-1, 0, 0], [0, 0, 1], [16, 8]],
			[[0, 0, -1], [-1, 0, 0], [8, 8]],
			[[0, 0, 1], [1, 0, 0], [24, 8]],
		].map(([normal, along, from]) => [normal, along, [0, -1, 0], from]);
		sides.push([[0, 1, 0], [-1, 0, 0], [0, 0, -1], [8, 0]], [[0, -1, 0], [-1, 0, 0], [0, 0, -1], [16, 0]]);
		for (const [normal, along, down, [u, v]] of sides) {
			const corner = (x, y) => [...normal.map((n, i) => (n + along[i] * x + down[i] * y) * half / 16), ...normal,
				right + u + 4 + 3.98 * x, v + 4 + 3.98 * y];
			const [a, b, c, d] = [corner(-1, -1), corner(-1, 1), corner(1, 1), corner(1, -1)];
			// Whichever way round looks outwards
			const cross = [0, 1, 2].map(i => along[(i + 1) % 3] * down[(i + 2) % 3] - along[(i + 2) % 3] * down[(i + 1) % 3]);
			const isRight = cross.reduce((sum, part, i) => sum + part * normal[i], 0) < 0;
			all.push(...isRight ? [a, b, c, a, c, d] : [a, c, b, a, d, c]);
		}
	}
	return new Float32Array(all.flat());
}

class Heads {
	#gl;
	#program;
	#corners;
	#places;
	#sheet;
	#count = 0;
	#shown = '';
	#total = 0;
	#slots = new Slots(ACROSS * DOWN, names => this.#fetch(names));
	#frame = 0;
	#isSheetOld = false;

	constructor(gl, program) {
		this.#gl = gl;
		this.#program = program;
		const all = cornersOfHead();
		this.#count = all.length / PER_CORNER;
		this.#corners = gl.createVertexArray();
		gl.bindVertexArray(this.#corners);
		gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
		gl.bufferData(gl.ARRAY_BUFFER, all, gl.STATIC_DRAW);
		this.#point([3, 3, 2], 0, PER_CORNER);
		this.#places = gl.createBuffer();
		gl.bindBuffer(gl.ARRAY_BUFFER, this.#places);
		this.#point([4, 4], 3, NUMBERS);
		gl.vertexAttribDivisor(3, 1);
		gl.vertexAttribDivisor(4, 1);
		gl.bindVertexArray(null);
	}

	#point(sizes, first, all) {
		let from = 0;
		sizes.forEach((size, i) => {
			this.#gl.enableVertexAttribArray(first + i);
			this.#gl.vertexAttribPointer(first + i, size, this.#gl.FLOAT, false, all * 4, from * 4);
			from += size;
		});
	}

	/** Skins on their way. */
	get coming() {
		return this.#slots.coming;
	}

	/**
	 * @param parts  what stands in the picture, the nearest first, as props.js has it
	 * @param origin the point near the eye that places are relative to, as x and z
	 * @returns how many faces were drawn
	 */
	draw(parts, camera, use, origin) {
		this.#frame++;
		this.#place(parts, origin);
		if (!this.#total) return 0;
		const gl = this.#gl, at = use(this.#program);
		gl.uniform3f(at.at, origin[0] - camera.eye[0], -camera.eye[1], origin[1] - camera.eye[2]);
		gl.uniform1i(at.sheet, SHEET_UNIT);
		gl.activeTexture(gl.TEXTURE0 + SHEET_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, this.#sheet);
		if (this.#isSheetOld) gl.generateMipmap(gl.TEXTURE_2D);
		this.#isSheetOld = false;
		gl.bindVertexArray(this.#corners);
		gl.enable(gl.SAMPLE_ALPHA_TO_COVERAGE);
		gl.drawArraysInstanced(gl.TRIANGLES, 0, this.#count, this.#total);
		gl.disable(gl.SAMPLE_ALPHA_TO_COVERAGE);
		return this.#count / 6 * this.#total;
	}

	/** Hands over where heads stand whose skins are here, when that is not the same as in the last picture. */
	#place(parts, origin) {
		for (const { heads, end } of parts) {
			for (const { at, name } of heads) if (at < end) this.#slots.want(name, this.#frame);
		}
		this.#slots.send(this.#frame);
		const shown = `${origin} ${this.#slots.version} ${parts.map(part => `${part.id} ${part.amount}`).join()}`;
		if (shown === this.#shown) return;
		this.#shown = shown;
		const all = [];
		for (const { heads, end, numbers, x, z, amount } of parts) {
			for (const { at, name } of heads) {
				const slot = at < end ? this.#slots.at(name) : undefined;
				if (slot === undefined) continue;
				all.push(numbers[at] + x * 64 - origin[0], numbers[at + 1], numbers[at + 2] + z * 64 - origin[1], numbers[at + 13],
					numbers[at + 3], numbers[at + 5], slot, amount);
			}
		}
		this.#total = all.length / NUMBERS;
		const gl = this.#gl;
		gl.bindBuffer(gl.ARRAY_BUFFER, this.#places);
		gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(all), gl.DYNAMIC_DRAW);
	}

	async #fetch(names) {
		const { bytes } = await load(new URL(`data/heads/${names.join()}.gz`, location).href);
		return () => {
			const gl = this.#gl;
			gl.activeTexture(gl.TEXTURE0 + SHEET_UNIT);
			if (!this.#sheet) this.#makeSheet();
			gl.bindTexture(gl.TEXTURE_2D, this.#sheet);
			names.forEach((name, i) => {
				const slot = this.#slots.at(name);
				if (slot === undefined) return;
				gl.texSubImage2D(gl.TEXTURE_2D, 0, slot % ACROSS * WIDE, Math.floor(slot / ACROSS) * HIGH, WIDE, HIGH, gl.RGBA, gl.UNSIGNED_BYTE,
					bytes.subarray(i * BYTES, (i + 1) * BYTES));
			});
			this.#isSheetOld = true;
			free(bytes);
			touch();
		};
	}

	#makeSheet() {
		const gl = this.#gl;
		this.#sheet = gl.createTexture();
		gl.bindTexture(gl.TEXTURE_2D, this.#sheet);
		gl.texStorage2D(gl.TEXTURE_2D, HALVINGS + 1, gl.RGBA8, ACROSS * WIDE, DOWN * HIGH);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST_MIPMAP_LINEAR);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
	}
}
