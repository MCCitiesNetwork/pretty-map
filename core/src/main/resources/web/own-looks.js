// Draws the parts of blocks that have a picture of their own, such as the heads of players and the cloths of banners, over the usual
// one that stands there as a block. All of a kind have the same shape, so one call draws them all, however many pictures there are.
import { giveBack, load } from './aside.js';
import { makeProgramAside } from './graphics.js';
import { touch } from './redraw.js';
import { BEND, FADE, FRAGMENT_START, LIGHT } from './shaders.js';
import { Slots } from './slots.js';

/** The sheet can mostly be halved so often before the parts of a picture mix. */
const HALVINGS = 3;
/** Numbers on the graphics chip for each: place 3, light, the way its east goes 2, the place of its picture, how much of it is shown. */
const NUMBERS = 8;
/** Of one corner: place 3, which way its side looks 3, place in the picture 2. */
const PER_CORNER = 8;
/** Texture 3 is in use for the pictures of furniture as well. */
const SHEET_UNIT = 3;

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
flat out vec3 kind;   // the light on this side, that of the sky, and how much is shown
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
	uv = (place + vec2(mod(slot, size.z), floor(slot / size.z)) * size.xy) / whole;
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

/** By their shaders. */
const programs = new Map();

/** Takes a moment, in which the page goes on drawing. Most kinds share one program. @param kind as {@link OwnLooks} wants it */
export async function makeOwnLooks(gl, kind) {
	const shaders = kind.shaders ?? SHADERS;
	if (!programs.has(shaders)) programs.set(shaders, makeProgramAside(gl, shaders));
	try {
		return new OwnLooks(gl, await programs.get(shaders), kind);
	} catch (error) {
		programs.delete(shaders);
		throw error;
	}
}

/** Brings pictures that have numbers for names, all of them in one file. @param size of one, in bytes */
export const bringNumbered = (kind, size) => async (names, version) => {
	const { bytes } = await load(new URL(`data/${kind}/${names.join()}.gz${version ? `?v=${version}` : ''}`, location).href);
	return { pictures: names.map((_, i) => bytes.subarray(i * size, (i + 1) * size)), all: [bytes] };
};

/**
 * The corners of one side of a box, six of them, seen from outside whichever way round it is given.
 *
 * @param normal which way the side looks
 * @param along  where its picture goes to the right, and `down` where it goes down
 * @param middle of the side, in blocks
 * @param half   how far it reaches along and down, in blocks
 * @param from   the middle of its part of the picture, in dots, and `dots` how far that reaches
 */
export function cornersOfSide(normal, along, down, middle, half, from, dots) {
	const corner = (x, y) => [...middle.map((m, i) => m + along[i] * x * half[0] + down[i] * y * half[1]), ...normal,
		from[0] + dots[0] * x, from[1] + dots[1] * y];
	const [a, b, c, d] = [corner(-1, -1), corner(-1, 1), corner(1, 1), corner(1, -1)];
	const cross = [0, 1, 2].map(i => along[(i + 1) % 3] * down[(i + 2) % 3] - along[(i + 2) % 3] * down[(i + 1) % 3]);
	const isRight = cross.reduce((sum, part, i) => sum + part * normal[i], 0) < 0;
	return isRight ? [a, b, c, a, c, d] : [a, c, b, a, d, c];
}

class OwnLooks {
	#gl;
	#program;
	#kind;
	#corners;
	#places;
	#sheet;
	#count = 0;
	#shown = '';
	#numbers = new Float32Array(0);
	#total = 0;
	#slots;
	#version;
	/** Of which parts all pictures were wanted last, and how often there were others. */
	#wanted = '';
	#frame = 0;
	#isSheetOld = false;
	/** How many pictures lie above each other now. */
	#down;

	/**
	 * @param kind `corners`: those of all sides, `wide` and `high`: one picture, in dots, `across` and `down`: how many lie beside and
	 *             above each other on the sheet, `bring`: promises the `pictures` with some names and a version, null for one that is not
	 *             there until {@link hear} is told, and `all` that has to be given back afterwards. `shaders`: its own ones, `isLaidOver`: whether they are half clear, as letters are. `isSmooth`:
	 *             whether dots mix where they are smaller than pixels, `halvings`: how often the sheet can be halved, `mostDown`: `down` grows
	 *             up to this when there are more in the picture, `lookOf`: the two numbers for its shader, instead of the way its east goes
	 */
	constructor(gl, program, kind) {
		this.#gl = gl;
		this.#program = program;
		this.#kind = kind;
		this.#down = kind.down;
		this.#count = kind.corners.length / PER_CORNER;
		this.#corners = gl.createVertexArray();
		gl.bindVertexArray(this.#corners);
		gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
		gl.bufferData(gl.ARRAY_BUFFER, kind.corners, gl.STATIC_DRAW);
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

	/** Files on their way. */
	get coming() {
		return this.#slots?.coming ?? 0;
	}

	/**
	 * @param parts   what stands in the picture, the nearest first: { id, x, z, amount, end, numbers, own }, where `own` lists what is
	 *                of this kind, as props.js has it
	 * @param origin  the point near the eye that places are relative to, as x and z
	 * @param version is another one once the same numbers have other pictures
	 * @returns how many faces were drawn
	 */
	draw(parts, camera, use, origin, version = '') {
		if (version !== this.#version || !this.#slots) {
			this.#version = version;
			const slots = this.#slots = new Slots(this.#kind.across * this.#down, names => this.#fetch(names, slots, version));
			this.#shown = '';
		}
		this.#place(parts, origin);
		if (!this.#total) return 0;
		const gl = this.#gl, at = use(this.#program), { wide, high, across } = this.#kind, down = this.#down;
		gl.uniform3f(at.at, origin[0] - camera.eye[0], -camera.eye[1], origin[1] - camera.eye[2]);
		gl.uniform3f(at.size, wide, high, across);
		gl.uniform2f(at.whole, across * wide, down * high);
		gl.uniform1i(at.sheet, SHEET_UNIT);
		gl.activeTexture(gl.TEXTURE0 + SHEET_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, this.#sheet);
		if (this.#isSheetOld) gl.generateMipmap(gl.TEXTURE_2D);
		this.#isSheetOld = false;
		gl.bindVertexArray(this.#corners);
		const way = this.#kind.isLaidOver ? gl.BLEND : gl.SAMPLE_ALPHA_TO_COVERAGE;
		gl.enable(way);
		if (this.#kind.isLaidOver) {
			gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
			gl.depthMask(false);
		}
		gl.drawArraysInstanced(gl.TRIANGLES, 0, this.#count, this.#total);
		gl.depthMask(true);
		gl.disable(way);
		return this.#count / 6 * this.#total;
	}

	/** Hands over where those stand whose pictures are here, when that is not the same as in the last picture. */
	#place(parts, origin) {
		const wanted = parts.map(part => part.id).join();
		// A town can have thousands of these, and mostly they are the same as in the last picture
		if (wanted !== this.#wanted || !this.#slots.isSettled) {
			this.#wanted = wanted;
			this.#frame++;
			for (const { own, end } of parts) {
				for (const { at, name } of own) if (at < end) this.#slots.want(name, this.#frame);
			}
			this.#slots.send(this.#frame);
			if (this.#slots.isShort) this.#grow();
		}
		const shown = `${origin} ${this.#slots.version} ${parts.map(part => `${part.id} ${part.amount}`).join()}`;
		if (shown === this.#shown) return;
		this.#shown = shown;
		const most = parts.reduce((sum, { own }) => sum + own.length, 0) * NUMBERS, { lookOf } = this.#kind;
		// While somebody flies this is another list in each picture
		if (this.#numbers.length < most) this.#numbers = new Float32Array(most * 2);
		const all = this.#numbers;
		let to = 0;
		for (const { own, end, numbers, x, z, amount } of parts) {
			for (const { at, name } of own) {
				const slot = at < end ? this.#slots.at(name) : undefined;
				if (slot === undefined) continue;
				all[to] = numbers[at] + x * 64 - origin[0];
				all[to + 1] = numbers[at + 1];
				all[to + 2] = numbers[at + 2] + z * 64 - origin[1];
				all[to + 3] = numbers[at + 13];
				if (lookOf) {
					all.set(lookOf(numbers, at), to + 4);
				} else {
					all[to + 4] = numbers[at + 3];
					all[to + 5] = numbers[at + 5];
				}
				all[to + 6] = slot;
				all[to + 7] = amount;
				to += NUMBERS;
			}
		}
		this.#total = to / NUMBERS;
		const gl = this.#gl;
		gl.bindBuffer(gl.ARRAY_BUFFER, this.#places);
		gl.bufferData(gl.ARRAY_BUFFER, all.subarray(0, to), gl.DYNAMIC_DRAW);
	}

	/** Pictures that were not there have come. @param names of those, or null when any may have */
	hear(names) {
		if (this.#slots?.hear(names)) touch();
	}

	async #fetch(names, slots, version) {
		const { pictures, all } = await this.#kind.bring(names, version);
		return { absent: names.filter((_, i) => !pictures[i]), show: () => {
			// Meanwhile they may look different
			if (slots !== this.#slots) return;
			const gl = this.#gl, { wide, high, across } = this.#kind;
			gl.activeTexture(gl.TEXTURE0 + SHEET_UNIT);
			if (!this.#sheet) this.#makeSheet();
			gl.bindTexture(gl.TEXTURE_2D, this.#sheet);
			names.forEach((name, i) => {
				const slot = slots.at(name);
				if (slot === undefined) return;
				gl.texSubImage2D(gl.TEXTURE_2D, 0, slot % across * wide, Math.floor(slot / across) * high, wide, high, gl.RGBA, gl.UNSIGNED_BYTE,
					pictures[i]);
			});
			this.#isSheetOld = true;
			giveBack(...all);
			touch();
		} };
	}

	/** Doubles the sheet, as long as that is allowed, and keeps what is on it. */
	#grow() {
		const gl = this.#gl, { wide, high, across, mostDown = 0 } = this.#kind, before = this.#down, old = this.#sheet;
		if (before * 2 > mostDown || before * 2 * high > gl.getParameter(gl.MAX_TEXTURE_SIZE)) return;
		this.#down = before * 2;
		this.#slots.grow(across * this.#down);
		if (old) {
			gl.activeTexture(gl.TEXTURE0 + SHEET_UNIT);
			this.#makeSheet();
			const last = gl.getParameter(gl.READ_FRAMEBUFFER_BINDING), from = gl.createFramebuffer();
			gl.bindFramebuffer(gl.READ_FRAMEBUFFER, from);
			gl.framebufferTexture2D(gl.READ_FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, old, 0);
			gl.copyTexSubImage2D(gl.TEXTURE_2D, 0, 0, 0, 0, 0, across * wide, before * high);
			gl.bindFramebuffer(gl.READ_FRAMEBUFFER, last);
			gl.deleteFramebuffer(from);
			gl.deleteTexture(old);
			this.#isSheetOld = true;
		}
		touch();
	}

	#makeSheet() {
		const gl = this.#gl, { wide, high, across, halvings = HALVINGS, isSmooth = this.#kind.isLaidOver } = this.#kind, down = this.#down;
		this.#sheet = gl.createTexture();
		gl.bindTexture(gl.TEXTURE_2D, this.#sheet);
		gl.texStorage2D(gl.TEXTURE_2D, halvings + 1, gl.RGBA8, across * wide, down * high);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, isSmooth ? gl.LINEAR_MIPMAP_LINEAR : gl.NEAREST_MIPMAP_LINEAR);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, isSmooth ? gl.LINEAR : gl.NEAREST);
	}
}
