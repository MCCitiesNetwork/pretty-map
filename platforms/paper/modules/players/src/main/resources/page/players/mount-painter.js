// Draws what players ride into the picture of the city. rides.js starts this once one is near enough.
import { makeProgramAside } from '../graphics.js';
import { lookOf, partsOf } from '../worlds.js';
import { CITY_UNIT, HIDE, LIGHT, SKIN_UNIT } from './figure-painter.js';
import { BODIES, CORNER, makeMount, placesOf, WEARS, wordOf } from './mount-models.js';

/** What did not come is asked for again after so many milliseconds. A version of the game may not have it at all. */
const TRY_AGAIN = 60000, DAY = 86400000;
const PARTS = [[0, 3, 0], [1, 3, 3], [2, 2, 6], [3, 1, 8]];
/** The shader has room for so many. */
const MOST_PARTS = Math.max(...Object.values(BODIES).map(({ parts }) => Object.keys(parts).length));
const WHITE = [1, 1, 1];

const MOUNT = {
	vertex: `#version 300 es
precision highp float;
uniform mat4 matrix;
uniform mat4 parts[${MOST_PARTS}];
uniform vec3 at;       // the feet, relative to the eye
uniform vec2 pose;     // the sine and cosine of the way it looks
uniform float scale;
layout(location = 0) in vec3 place;
layout(location = 1) in vec3 normal;
layout(location = 2) in vec2 inPicture;
layout(location = 3) in float part;
out vec2 uv;
out float light;

vec3 turned(vec3 v) {
	return vec3(v.x * pose.y + v.z * pose.x, v.y, v.z * pose.y - v.x * pose.x);
}

${LIGHT}
void main() {
	mat4 move = parts[int(part)];
	gl_Position = matrix * vec4(turned((move * vec4(place, 1)).xyz) * scale + at, 1);
	light = lightOf(turned(normalize(mat3(move) * normal)));
	uv = inPicture;
}`,
	fragment: `#version 300 es
precision highp float;
uniform sampler2D picture;
uniform vec3 daylight;
uniform vec3 tint;
in vec2 uv;
in float light;
out vec4 result;

${HIDE}
void main() {
	hide();
	vec4 colour = texture(picture, uv);
	if (colour.a < .1) discard;
	result = vec4(colour.rgb * tint * light * daylight, colour.a);
}`,
};

/** @param tell is called when a picture came */
export async function makeMountPainter(gl, tell) {
	return new MountPainter(gl, await makeProgramAside(gl, MOUNT), tell);
}

class MountPainter {
	#gl;
	#program;
	#tell;
	/** By the kind and the first word of a look. */
	#models = new Map();
	/** By their names: `texture` is null while it is on its way for the first time, and false when there is none. */
	#pictures = new Map();

	constructor(gl, program, tell) {
		this.#gl = gl;
		this.#program = program;
		this.#tell = tell;
	}

	/** Without its first picture nothing is drawn of it, and of the others only those that exist. */
	isReady({ mount: { look } }) {
		const names = look.split(' '), pictures = names.map(name => this.#pictureOf(name));
		return !!pictures[0] && !pictures.includes(null);
	}

	#pictureOf(name) {
		const [key] = name.split('#');
		if (!WEARS[wordOf(name)]) return false;
		if (!this.#pictures.has(key)) this.#pictures.set(key, { texture: null, askedAt: -Infinity });
		const picture = this.#pictures.get(key);
		if (!picture.texture && performance.now() - picture.askedAt > TRY_AGAIN) this.#load(key, picture);
		return picture.texture;
	}

	async #load(key, entry) {
		entry.askedAt = performance.now();
		try {
			const picture = new Image();
			picture.src = `data/parts/players/mount-${key}-${Math.floor(Date.now() / DAY)}.png`;
			await picture.decode();
			entry.texture = this.#upload(picture);
		} catch {
			entry.texture = false;
		}
		this.#tell();
	}

	#upload(picture) {
		const gl = this.#gl, texture = gl.createTexture();
		gl.activeTexture(gl.TEXTURE0 + SKIN_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, texture);
		gl.texStorage2D(gl.TEXTURE_2D, 1, gl.RGBA8, picture.width, picture.height);
		gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, 0, picture.width, picture.height, gl.RGBA, gl.UNSIGNED_BYTE, picture);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
		return texture;
	}

	#modelOf(kind, word) {
		const key = `${kind} ${word}`;
		if (!this.#models.has(key)) this.#models.set(key, this.#model(makeMount(BODIES[kind], WEARS[word])));
		return this.#models.get(key);
	}

	#model(numbers) {
		const gl = this.#gl, layout = gl.createVertexArray();
		gl.bindVertexArray(layout);
		gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
		gl.bufferData(gl.ARRAY_BUFFER, numbers, gl.STATIC_DRAW);
		for (const [location, count, offset] of PARTS) {
			gl.enableVertexAttribArray(location);
			gl.vertexAttribPointer(location, count, gl.FLOAT, false, CORNER * 4, offset * 4);
		}
		return { layout, count: numbers.length / CORNER };
	}

	/** @param depth how far away the city is, or null while it is still on the film */
	draw(rides, camera, depth) {
		if (!rides.length) return;
		const gl = this.#gl, { program, at } = this.#program;
		gl.enable(gl.DEPTH_TEST);
		// What is worn has the same place as what is below
		gl.depthFunc(gl.LEQUAL);
		gl.enable(gl.CULL_FACE);
		gl.enable(gl.BLEND);
		gl.blendFuncSeparate(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA, gl.ZERO, gl.ONE);
		gl.activeTexture(gl.TEXTURE0 + CITY_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, depth);
		gl.useProgram(program);
		gl.uniformMatrix4fv(at.matrix, false, new Float32Array(camera.matrix));
		gl.uniform1i(at.city, CITY_UNIT);
		gl.uniform1i(at.hasCity, depth ? 1 : 0);
		gl.uniform1i(at.picture, SKIN_UNIT);
		gl.uniform3fv(at.daylight, lookOf(view.about).light);
		gl.activeTexture(gl.TEXTURE0 + SKIN_UNIT);
		for (const ride of rides) this.#drawOne(ride, camera, at);
		gl.disable(gl.BLEND);
		gl.bindVertexArray(null);
		gl.activeTexture(gl.TEXTURE0 + CITY_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, null);
	}

	#drawOne(ride, camera, at) {
		const gl = this.#gl, { kind, look } = ride.mount;
		const feet = camera.from(...ride.at), closer = ride.closer(camera);
		gl.uniform3fv(at.at, feet.map(value => value * closer));
		gl.uniform2f(at.pose, Math.sin(ride.turn), Math.cos(ride.turn));
		gl.uniform1f(at.scale, ride.scale * closer);
		gl.uniformMatrix4fv(at['parts[0]'], false, placesOf(BODIES[kind], ride.turns, ride.tilt));
		for (const name of look.split(' ')) {
			const picture = this.#pictureOf(name);
			if (!picture) continue;
			const { layout, count } = this.#modelOf(kind, wordOf(name));
			gl.bindTexture(gl.TEXTURE_2D, picture);
			gl.bindVertexArray(layout);
			gl.uniform3fv(at.tint, tintOf(name));
			gl.drawArrays(gl.TRIANGLES, 0, count);
		}
	}
}

/** The colour at the end of a name, such as armor-leather#a06540. */
const tintOf = name => name.includes('#') ? partsOf(name.slice(name.indexOf('#'))) : WHITE;
