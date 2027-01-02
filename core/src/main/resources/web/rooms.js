// The light of lamps under roofs, bridges and behind windows, on the graphics chip, for what lies close to the middle of the
// picture. It comes in boxes of 2 x 2 blocks and 4 of height, and only bricks of 8 x 8 x 8 boxes with any light are there.
import { Wishes } from './wishes.js';

/** The world in bricks: a file has so many to each side, so many lie on top of each other, and so many files are kept to each side. */
const WIDE = 32, HIGH = 12, KEPT = 4, FILE = 512;
const SIZE = 8, BOXES = SIZE ** 3, BRICK = BOXES / 2, THERE = WIDE * WIDE * HIGH / 8;
/** Bricks lie in rows of so many, so many rows in a layer. */
const IN_ROW = 32, LAYERS = 24, ROWS = IN_ROW * LAYERS;
const INDEX_UNIT = 8, BRICKS_UNIT = 9, AT_ONCE = 2;
const LEVEL = 3;
const modulo = value => (value % KEPT + KEPT) % KEPT;

export const ROOMS = `
precision highp usampler3D;
precision highp sampler3D;
uniform usampler3D roomIndex;   // where the brick of a place lies, or 0
uniform sampler3D roomBricks;
uniform ivec2 roomCorner;       // the first brick that is kept

float boxLight(ivec3 box) {
	ivec2 brick = box.xz >> 3, from = brick - roomCorner;
	if (any(lessThan(from, ivec2(0))) || any(greaterThanEqual(from, ivec2(${WIDE * KEPT}))) || box.y < 0 || box.y >= ${HIGH * SIZE}) return 0.;
	int at = int(texelFetch(roomIndex, ivec3(brick & ${WIDE * KEPT - 1}, box.y >> 3), 0).x) - 1;
	if (at < 0) return 0.;
	return texelFetch(roomBricks, ivec3(at & 31, at >> 5 & 31, at >> 10) * 8 + (box.xzy & 7), 0).x * 15.;
}

/** Smooth between boxes. Those without light are mostly walls, so they count less. */
float roomLight(vec3 place) {
	vec3 at = place / vec3(2, 4, 2) - .5, share = fract(at);
	ivec3 box = ivec3(floor(at));
	float light = 0., all = 0.;
	for (int i = 0; i < 8; i++) {
		ivec3 way = ivec3(i & 1, i >> 1 & 1, i >> 2);
		vec3 much = mix(1. - share, share, vec3(way));
		float here = boxLight(box + way), weight = much.x * much.y * much.z * (here > 0. ? 1. : .35);
		light += here * weight;
		all += weight;
	}
	return light / all;
}
`;

export class Rooms {
	#gl;
	#versionOf;
	#index = null;
	#bricks = null;
	#places = Array.from({ length: KEPT * KEPT }, () => ({ name: null, version: null, rows: [] }));
	#free = Array.from({ length: ROWS }, (_, i) => ROWS - 1 - i);
	#wishes;

	constructor(gl, folder, versionOf) {
		this.#gl = gl;
		this.#wishes = new Wishes(folder, AT_ONCE, ({ place, corner }, bytes) => {
			this.#bind();
			this.#clear(place, corner);
			this.#write(place, corner, bytes);
		});
		this.#versionOf = versionOf;
	}

	#make(unit, format, ...size) {
		const gl = this.#gl, texture = gl.createTexture();
		gl.activeTexture(gl.TEXTURE0 + unit);
		gl.bindTexture(gl.TEXTURE_3D, texture);
		gl.texStorage3D(gl.TEXTURE_3D, 1, format, ...size);
		for (const kind of [gl.TEXTURE_MIN_FILTER, gl.TEXTURE_MAG_FILTER]) gl.texParameteri(gl.TEXTURE_3D, kind, gl.NEAREST);
		return texture;
	}

	#bind() {
		const gl = this.#gl;
		this.#index ??= this.#make(INDEX_UNIT, gl.R16UI, WIDE * KEPT, WIDE * KEPT, HIGH);
		this.#bricks ??= this.#make(BRICKS_UNIT, gl.R8, IN_ROW * SIZE, IN_ROW * SIZE, LAYERS * SIZE);
		gl.activeTexture(gl.TEXTURE0 + INDEX_UNIT);
		gl.bindTexture(gl.TEXTURE_3D, this.#index);
		gl.activeTexture(gl.TEXTURE0 + BRICKS_UNIT);
		gl.bindTexture(gl.TEXTURE_3D, this.#bricks);
	}

	/** Binds what there is, and sends for what lies around the camera. */
	show(at, camera, x, isWanted) {
		const gl = this.#gl, { z } = camera;
		gl.uniform1i(at.roomIndex, INDEX_UNIT);
		gl.uniform1i(at.roomBricks, BRICKS_UNIT);
		if (!isWanted) return;
		this.#bind();
		const west = Math.round(x / FILE) - KEPT / 2, north = Math.round(z / FILE) - KEPT / 2, wanted = [];
		gl.uniform2i(at.roomCorner, west * WIDE, north * WIDE);
		for (let i = 0; i < KEPT * KEPT; i++) {
			const column = west + i % KEPT, row = north + (i / KEPT | 0), name = `${LEVEL}/${column}_${row}`;
			const corner = [modulo(column), modulo(row)], place = this.#places[corner[1] * KEPT + corner[0]], version = this.#versionOf(name);
			if (place.name !== name || version === null) {
				this.#clear(place, corner);
				place.name = name;
			}
			const square = [column * FILE, row * FILE, FILE];
			if (place.version === version || !camera.isSquareBeside(...square)) continue;
			const far = Math.hypot((column + .5) * FILE - x, (row + .5) * FILE - z);
			wanted.push({ name, version, place, corner, far, isAhead: !camera.seesSquare(...square) });
		}
		this.#wishes.set(wanted.sort((a, b) => a.isAhead - b.isAhead || a.far - b.far));
	}

	#clear(place, corner) {
		if (place.version === null) return;
		this.#free.push(...place.rows.splice(0));
		place.version = null;
		this.#writeIndex(corner, new Uint16Array(WIDE * WIDE * HIGH));
	}

	#writeIndex([column, row], index) {
		const gl = this.#gl;
		gl.activeTexture(gl.TEXTURE0 + INDEX_UNIT);
		gl.texSubImage3D(gl.TEXTURE_3D, 0, column * WIDE, row * WIDE, 0, WIDE, WIDE, HIGH, gl.RED_INTEGER, gl.UNSIGNED_SHORT, index);
	}

	#write(place, corner, bytes) {
		const gl = this.#gl, index = new Uint16Array(WIDE * WIDE * HIGH), count = (bytes.length - THERE) / BRICK;
		// More than fits is left dark. That takes several files with twice the light of any in the city
		while (place.rows.length * IN_ROW < count && this.#free.length) place.rows.push(this.#free.pop());
		let next = 0;
		for (let i = 0; i < index.length; i++) {
			if (!(bytes[i >> 3] >> (i & 7) & 1)) continue;
			const row = place.rows[next / IN_ROW | 0], chunk = i / HIGH | 0;
			if (row !== undefined) index[i % HIGH * WIDE * WIDE + chunk] = row * IN_ROW + next % IN_ROW + 1;
			next++;
		}
		const all = new Uint8Array(IN_ROW * BOXES);
		gl.activeTexture(gl.TEXTURE0 + BRICKS_UNIT);
		gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1);
		place.rows.forEach((row, number) => {
			all.fill(0);
			for (let i = 0; i < IN_ROW && number * IN_ROW + i < count; i++) {
				const from = THERE + (number * IN_ROW + i) * BRICK;
				for (let box = 0; box < BOXES; box++) {
					const light = bytes[from + (box >> 1)] >> (box & 1) * 4 & 15;
					all[(box >> 3) * IN_ROW * SIZE + i * SIZE + (box & 7)] = light * 17;
				}
			}
			gl.texSubImage3D(gl.TEXTURE_3D, 0, 0, row % IN_ROW * SIZE, (row / IN_ROW | 0) * SIZE, IN_ROW * SIZE, SIZE, SIZE, gl.RED, gl.UNSIGNED_BYTE, all);
		});
		gl.pixelStorei(gl.UNPACK_ALIGNMENT, 4);
		this.#writeIndex(corner, index);
	}

	close() {
		this.#wishes.close();
		this.#gl.deleteTexture(this.#index);
		this.#gl.deleteTexture(this.#bricks);
	}
}
