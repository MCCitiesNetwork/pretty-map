// Draws what stands in the city without being a block, such as furniture. painter.js loads this once it is needed.
// Every model lies on the graphics chip only once, and is drawn wherever it stands in as few calls as there are models.
import { giveBack, load } from './aside.js';
import { loadChange } from './file.js';
import { cornerOrder, makeProgramAside } from './graphics.js';
import { placeOf, PROPS } from './levels.js';
import { nameOfMap } from './map-names.js';
import { touch } from './redraw.js';
import { FADE, FRAGMENT_START, LIGHT } from './shaders.js';
import { areTextsShown } from './text-layer.js';

const HEAD = 16, PER_MODEL = 12, PER_CORNER = 16;
/** Numbers in a file for each that stands somewhere: place 3, turn 9, model, light. */
const NUMBERS = 14;
/** The same on the graphics chip: place 3, the number of its piece, turn 9, light, and two that make the row even. */
const PIXELS = 4, IN_ROW = 256;
/** The first row holds how much is shown of each piece, as that changes with every picture while pieces fade in. */
const MOST_PIECES = IN_ROW * PIXELS;
/** Rooms and small things are left out beyond these distances, in blocks. painter.js does the same with blocks. */
const ROOMS_UNTIL = 150, SMALL_UNTIL = 220;
/** What reaches less than this from its middle counts as small, in blocks. */
const SMALL = .7;
/** Nobody can read signs in pieces that are farther away than this, in blocks. */
const SIGNS_UNTIL = 48;
/** The places are relative to a point near the eye, which moves on after so many blocks. */
const STRIDE = 512;
const FILES_KEPT = 128;
/** The sheet of pictures can be halved so often before neighbours mix. */
const HALVINGS = 4;
const TRY_AGAIN = 5000;
/** Textures 0 to 2 belong to blocks. */
const SHEET_UNIT = 3, PLACES_UNIT = 4;

const SHADERS = {
	vertex: `#version 300 es
precision highp float;
precision highp int;
precision highp sampler2D;
uniform mat4 matrix;
uniform vec3 at;   // the point all places are relative to, relative to the eye
uniform sampler2D places;
uniform int first;
layout(location = 0) in vec3 corner;
layout(location = 1) in vec3 normal;
layout(location = 2) in vec3 tint;
layout(location = 3) in vec2 place;
centroid out vec2 uv;
flat out vec4 kind;   // the light on it, and how much of it is shown

${LIGHT}

void main() {
	int i = (first + gl_InstanceID) * ${PIXELS};
	ivec2 from = ivec2(i % ${IN_ROW * PIXELS}, 1 + i / ${IN_ROW * PIXELS});
	vec4 a = texelFetch(places, from, 0), b = texelFetch(places, from + ivec2(1, 0), 0);
	vec4 c = texelFetch(places, from + ivec2(2, 0), 0), d = texelFetch(places, from + ivec2(3, 0), 0);
	mat3 turn = mat3(b.xyz, vec3(b.w, c.xy), vec3(c.zw, d.x));
	gl_Position = matrix * vec4(turn * corner * 7.99976 + a.xyz + at, 1);

	// Right however a display is stretched, slanted or mirrored
	mat3 sides = mat3(cross(turn[1], turn[2]), cross(turn[2], turn[0]), cross(turn[0], turn[1]));
	vec3 n = normalize(sides * normal) * (dot(turn[0], sides[0]) < 0. ? -1. : 1.);
	float direction = dot(n * n, vec3(n.x < 0. ? .66 : .78, n.y < 0. ? .55 : 1., n.z < 0. ? .72 : .9));
	kind = vec4(tint * lightFrom(direction, 1., d.y), texelFetch(places, ivec2(int(a.w), 0), 0).x);
	uv = place;
}`,
	fragment: FRAGMENT_START + FADE.replace('uniform float amount;', '') + `
uniform sampler2D sheet;
centroid in vec2 uv;   // never beyond an edge, where another picture begins on the sheet
flat in vec4 kind;

void main() {
	if (grain() >= kind.w) discard;
	vec4 colour = texture(sheet, uv);
	// What is empty stays so next to a full dot, or a thin dotted line would run around every item
	float full = clamp((colour.a - .4) / max(fwidth(colour.a), .001) + .5, 0., 1.);
	if (colour.a * full <= 0.) discard;
	colour.a = full;
	result = vec4(fog(colour.rgb * kind.rgb), colour.a);
}`,
};

/** Takes a moment, in which the page goes on drawing. */
export async function makeProps(gl, city) {
	return new Props(gl, city, await makeProgramAside(gl, SHADERS));
}

const originFor = ({ eye }) => [Math.round(eye[0] / STRIDE) * STRIDE, Math.round(eye[2] / STRIDE) * STRIDE];

/**
 * What has a picture of its own. Such things have the number of that where others have the number of a model, from `from` on.
 * `version` says when the same numbers have other pictures. Without one there is nothing to draw yet. `isShown` is asked where visitors can switch it.
 * `name` finds the name of a picture when it is longer than such a number.
 */
const OWN_LOOKS = [
	{ from: 2 ** 31, load: async gl => (await import('./heads.js')).makeHeads(gl), version: () => '' },
	{ from: 3 * 2 ** 29, load: async gl => (await import('./maps.js')).makeMaps(gl), version: () => '', name: nameOfMap },
	{ from: 2 ** 30, load: async gl => (await import('./banners.js')).makeBanners(gl), version: about => about.banners },
	{ from: 2 ** 29, load: async gl => (await import('./display-text.js')).makeDisplayTexts(gl), version: about => about.displayTexts, isShown: areTextsShown },
	// What stands on signs has no numbers of its own: SeenSigns.java says how files list them
	{ from: Infinity, load: async gl => (await import('./signs.js')).makeSigns(gl), version: about => about.signs },
];

/** For each kind of {@link OWN_LOOKS} those in a file: where their numbers begin, and which picture they have. */
function ownIn(models, numbers) {
	const all = OWN_LOOKS.map(() => []);
	for (let at = 0; at < models.length; at += NUMBERS) {
		const model = models[at + 12], kind = OWN_LOOKS.findIndex(({ from }) => model >= from);
		if (kind < 0) continue;
		const { from, name = number => number } = OWN_LOOKS[kind];
		all[kind].push({ at, name: name(model - from, numbers, at) });
	}
	return all;
}

/** How much larger than its model something stands there, or 1 when it is smaller. `at` is where its nine numbers of turn begin. */
function growthOf(numbers, at) {
	let most = 1;
	for (let i = at; i < at + 9; i += 3) most = Math.max(most, Math.hypot(numbers[i], numbers[i + 1], numbers[i + 2]));
	return most;
}

/** Pieces with signs that somebody could read, once those are there as a whole. */
function closeSigns(parts) {
	return parts.filter(part => part.signs.length && part.distance < SIGNS_UNTIL && part.amount > .99)
		.map(part => ({ ...part, areRoomsSeen: part.reach === 2 }));
}

/** The next number for what stands in a piece and how much of it shows. Short, as all of them together are compared in each picture. */
let ids = 0;

class Props {
	#gl;
	#city;
	#program;
	#order;
	/** The models: { version, firsts, counts, reaches, corners, vertices, sheet }. */
	#models;
	#isLoading = false;
	#places;
	#rows = 0;
	/** What is drawn now, as [model, first, count], and out of what that was made. */
	#calls = [];
	#madeOf;
	#amounts = new Float32Array(MOST_PIECES * 4);
	#shown = '';
	#origin = [0, 0];
	/** By their place: { home, version, parts, used }. While `version` is not the newest, a newer one is on its way. */
	#files = new Map();
	#frame = 0;
	#comingFiles = 0;
	/** What draws each kind of {@link OWN_LOOKS}, once there are any. Null while it is on its way. */
	#own = OWN_LOOKS.map(() => undefined);

	constructor(gl, city, program) {
		this.#gl = gl;
		this.#city = city;
		this.#program = program;
		this.#order = cornerOrder(gl);
	}

	/** Files on their way. */
	get coming() {
		return this.#comingFiles + this.#own.reduce((sum, one) => sum + (one === null ? 1 : one?.coming ?? 0), 0);
	}

	/**
	 * @param items pieces with real blocks, as painter.js draws them
	 * @param use   makes a program the one that draws, and returns where its settings are
	 * @returns how many faces were drawn
	 */
	draw(items, camera, use) {
		this.#frame++;
		this.#refreshModels();
		const parts = items.map(item => this.#partOf(item)).filter(Boolean).slice(0, MOST_PIECES);
		return this.#drawModels(parts, camera, use) + OWN_LOOKS.reduce((faces, { from, version, isShown }, kind) => {
			const now = version(this.#city.about), own = now === 0 || now === undefined ? [] : from === Infinity ? closeSigns(parts)
				: parts.filter(part => part.owns[kind].length).map(part => ({ ...part, own: part.owns[kind] }));
			if (isShown && !isShown(this.#city.about, own.length > 0) || !own.length) return faces;
			if (this.#own[kind] === undefined) this.#loadOwn(kind);
			return faces + (this.#own[kind]?.draw(own, camera, use, originFor(camera), now) ?? 0);
		}, 0);
	}

	async #loadOwn(kind) {
		this.#own[kind] = null;
		try {
			this.#own[kind] = await OWN_LOOKS[kind].load(this.#gl);
		} catch (error) {
			console.warn(error);
			await new Promise(done => setTimeout(done, TRY_AGAIN));
			this.#own[kind] = undefined;
		}
		touch();
	}

	#drawModels(parts, camera, use) {
		if (!this.#models || !parts.length) return 0;
		this.#place(parts, camera);
		if (!this.#calls.length) return 0;
		const gl = this.#gl, at = use(this.#program), { firsts, counts } = this.#models;
		gl.uniform3f(at.at, this.#origin[0] - camera.eye[0], -camera.eye[1], this.#origin[1] - camera.eye[2]);
		gl.uniform1i(at.sheet, SHEET_UNIT);
		gl.uniform1i(at.places, PLACES_UNIT);
		gl.activeTexture(gl.TEXTURE0 + SHEET_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, this.#models.sheet);
		gl.activeTexture(gl.TEXTURE0 + PLACES_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, this.#places);
		this.#fade(parts);
		gl.bindVertexArray(this.#models.corners);
		gl.enable(gl.SAMPLE_ALPHA_TO_COVERAGE);
		let faces = 0;
		for (const [model, first, count] of this.#calls) {
			gl.uniform1i(at.first, first);
			gl.drawElementsInstanced(gl.TRIANGLES, counts[model] * 6, gl.UNSIGNED_INT, firsts[model] * 24, count);
			faces += counts[model] * count;
		}
		gl.disable(gl.SAMPLE_ALPHA_TO_COVERAGE);
		return faces;
	}

	/** What stands in a piece, as { id, folder, x, z, distance, amount, reach, end, numbers, models, outside, owns, signs }. Those in rooms come last in the list. */
	#partOf({ piece: { x, z }, distance, amount }) {
		if (!this.#city.has(PROPS, x, z)) return null;
		const fileX = x >> 1, fileZ = z >> 1, place = placeOf(fileX, fileZ), { home } = this.#city, version = this.#city.versionOf(PROPS, fileX, fileZ);
		let file = this.#files.get(place);
		// Each world has its own home
		if (file?.home !== home) this.#files.set(place, file = { home, version: null, parts: [] });
		file.used = this.#frame;
		if (file.version !== version && !file.isComing) this.#fetch(file, version, this.#city.address(PROPS, fileX, fileZ));
		const numbers = file.parts[x & 1 | (z & 1) << 1];
		const reach = distance < ROOMS_UNTIL ? 2 : distance < SMALL_UNTIL ? 1 : 0;
		return numbers && { id: numbers.ids[reach], folder: home, x, z, distance, amount, reach, ...numbers,
			end: reach === 2 ? numbers.numbers.length : numbers.outside * NUMBERS };
	}

	async #fetch(file, version, url) {
		file.isComing = true;
		this.#comingFiles++;
		try {
			const base = this.#city.firstAddress(url), { bytes } = await (base ? loadChange(url, base) : load(url));
			// The numbers lie at multiples of four, which an array over a part of the file may not
			const whole = bytes.slice().buffer, lengths = new Uint32Array(whole, 0, 4);
			let from = 16;
			file.parts = [...lengths].map(length => {
				const start = from;
				from += length;
				if (!length) return null;
				const [outside, inside] = new Uint32Array(whole, start, 2), count = (outside + inside) * NUMBERS;
				const models = new Uint32Array(whole, start + 8, count), numbers = new Float32Array(whole, start + 8, count);
				return { ids: [0, 1, 2].map(() => ids++), outside, numbers, models, owns: ownIn(models, numbers),
					signs: new Uint8Array(whole, start + 8 + count * 4, length - 8 - count * 4) };
			});
			file.version = version;
			file.isComing = false;
		} catch (error) {
			console.warn(error);
			setTimeout(() => {
				file.isComing = false;
				touch();
			}, TRY_AGAIN);
		}
		this.#comingFiles--;
		this.#tidy();
		touch();
	}

	#tidy() {
		if (this.#files.size <= FILES_KEPT) return;
		const old = [...this.#files].filter(([, file]) => !file.isComing && file.used < this.#frame - 60);
		old.sort(([, a], [, b]) => a.used - b.used);
		for (const [place] of old.slice(0, this.#files.size - FILES_KEPT)) this.#files.delete(place);
	}

	async #refreshModels() {
		const version = this.#city.about.props;
		if (this.#isLoading || !version || this.#models?.version === version) return;
		this.#isLoading = true;
		this.#comingFiles++;
		try {
			const url = new URL(`data/props.gz?v=${version}`, location).href, base = this.#city.firstAddress(url);
			const { bytes } = await (base ? loadChange(url, base) : load(url));
			this.#showModels(version, bytes);
			this.#isLoading = false;
		} catch (error) {
			console.warn(error);
			setTimeout(() => {
				this.#isLoading = false;
				touch();
			}, TRY_AGAIN);
		}
		this.#comingFiles--;
		touch();
	}

	/** Hands the models and their pictures to the graphics chip. */
	#showModels(version, bytes) {
		const gl = this.#gl, view = new DataView(bytes.buffer, bytes.byteOffset), old = this.#models;
		const [count, faces, wide, high] = [0, 4, 8, 12].map(i => view.getUint32(i, true));
		const read = (offset, get) => Array.from({ length: count }, (_, i) => view[get](HEAD + i * PER_MODEL + offset, true));
		const from = HEAD + (count * PER_MODEL + 15 & ~15), size = faces * 4 * PER_CORNER;
		const corners = gl.createVertexArray(), vertices = gl.createBuffer(), sheet = gl.createTexture();
		gl.bindVertexArray(corners);
		gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, this.#order(faces));
		gl.bindBuffer(gl.ARRAY_BUFFER, vertices);
		gl.bufferData(gl.ARRAY_BUFFER, bytes.subarray(from, from + size), gl.STATIC_DRAW);
		[[3, gl.SHORT, 0], [3, gl.BYTE, 6], [3, gl.UNSIGNED_BYTE, 9], [2, gl.UNSIGNED_SHORT, 12]].forEach(([parts, kind, offset], i) => {
			gl.enableVertexAttribArray(i);
			gl.vertexAttribPointer(i, parts, kind, true, PER_CORNER, offset);
		});
		gl.bindVertexArray(null);
		gl.activeTexture(gl.TEXTURE0 + SHEET_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, sheet);
		gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, wide, high, 0, gl.RGBA, gl.UNSIGNED_BYTE, bytes.subarray(from + size));
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAX_LEVEL, HALVINGS);
		gl.generateMipmap(gl.TEXTURE_2D);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST_MIPMAP_LINEAR);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
		this.#models = { version, corners, vertices, sheet, firsts: read(0, 'getUint32'), counts: read(4, 'getUint32'),
			reaches: read(8, 'getFloat32') };
		this.#madeOf = null;
		if (!old) return;
		gl.deleteVertexArray(old.corners);
		gl.deleteBuffer(old.vertices);
		gl.deleteTexture(old.sheet);
	}

	/** Sorts what is in the picture by model, when that is not the same as in the last picture. */
	#place(parts, camera) {
		const origin = originFor(camera);
		const madeOf = `${origin} ${parts.map(part => part.id).join()}`;
		if (madeOf === this.#madeOf) return;
		this.#madeOf = madeOf;
		this.#origin = origin;
		const { counts, reaches } = this.#models, tally = new Map();
		const each = visit => {
			for (const [piece, part] of parts.entries()) {
				for (let i = 0; i < part.end; i += NUMBERS) {
					const model = part.models[i + 12];
					// One that is not known yet comes with the next models
					if (counts[model] && (part.reach || reaches[model] * growthOf(part.numbers, i + 3) >= SMALL)) visit(model, part, i, piece);
				}
			}
		};
		each(model => tally.set(model, (tally.get(model) ?? 0) + 1));
		let total = 0;
		this.#calls = [...tally].map(([model, count]) => [model, (total += count) - count, count]);
		const next = new Map(this.#calls.map(([model, first]) => [model, first]));
		const rows = Math.ceil(total / IN_ROW), all = new Float32Array(rows * IN_ROW * PIXELS * 4);
		each((model, { x, z, numbers }, i, piece) => {
			const to = next.get(model) * PIXELS * 4;
			next.set(model, next.get(model) + 1);
			all[to] = numbers[i] + x * 64 - origin[0];
			all[to + 1] = numbers[i + 1];
			all[to + 2] = numbers[i + 2] + z * 64 - origin[1];
			all[to + 3] = piece;
			for (let k = 0; k < 9; k++) all[to + 4 + k] = numbers[i + 3 + k];
			all[to + 13] = numbers[i + 13];
		});
		if (total) this.#sendPlaces(all, rows);
		giveBack(all);
	}

	/** Notes how much is shown of each piece. Its texture is the active one. */
	#fade(parts) {
		const shown = parts.map(part => part.amount).join();
		if (shown === this.#shown) return;
		this.#shown = shown;
		parts.forEach(({ amount }, i) => this.#amounts[i * 4] = amount);
		this.#gl.texSubImage2D(this.#gl.TEXTURE_2D, 0, 0, 0, parts.length, 1, this.#gl.RGBA, this.#gl.FLOAT, this.#amounts);
	}

	#sendPlaces(all, rows) {
		const gl = this.#gl, kind = gl.TEXTURE_2D;
		gl.activeTexture(gl.TEXTURE0 + PLACES_UNIT);
		if (!this.#places || rows > this.#rows) {
			gl.deleteTexture(this.#places);
			this.#places = gl.createTexture();
			this.#rows = Math.ceil(rows * 1.5);
			this.#shown = '';
			gl.bindTexture(kind, this.#places);
			gl.texStorage2D(kind, 1, gl.RGBA32F, IN_ROW * PIXELS, this.#rows + 1);
			gl.texParameteri(kind, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
			gl.texParameteri(kind, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
		}
		gl.bindTexture(kind, this.#places);
		gl.texSubImage2D(kind, 0, 0, 1, IN_ROW * PIXELS, rows, gl.RGBA, gl.FLOAT, all);
	}
}
