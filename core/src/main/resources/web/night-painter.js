// Makes the finished picture dark, but not where lamps shine. relief.js loads it once somebody wants to see the night.
import { copyDepth, paintOver, PLACE, setPlace, WHOLE } from './city-depth.js';
import { wayAround } from './globe.js';
import { makeProgramAside } from './graphics.js';
import { ROOMS } from './rooms.js';
import { partsOf } from './worlds.js';
import { cellOf, KEPT_CELLS, Lamps, LEVELS } from './lamps.js';

/** What the colours of the city are multiplied with at night: the land, and the sky. */
const NIGHT = [.27, .33, .50], SKY = [.16, .20, .32];
/** The light of lamps, and of windows. In a colour of the owner both are as strong. */
const LAMP = [1.1, .88, .55], WINDOW = [1, .72, .34];
/** Farther away than so many blocks in a pixel nobody sees into rooms. */
const ROOMS_UNTIL = 1;
const BEHIND_UNIT = 10;
/** Over so many cells a level gives way to the next one. */
const FADE = 128;

const SHADERS = {
	vertex: WHOLE,
	fragment: `${PLACE}
precision highp usampler2DArray;
uniform usampler2DArray lamps;
uniform ivec2 corners[${LEVELS}];   // the first cells that are kept of each level
uniform vec2 world;                 // where the middle of the world is
uniform float around;               // so many blocks lead once around a planet, or 0
uniform float finest;               // the first level there is
uniform highp sampler2D behind;      // the depths without glass
uniform bool hasRooms, isGlow;
uniform vec3 night, sky, lamp, window;
uniform float dark;                 // from 0 for day to 1 for night
${ROOMS}
out vec4 result;

/** The light of the land beside a place, less one for each block that is higher or lower, as in the game. */
float lightAt(ivec2 cell, int level, float height, float slack) {
	ivec2 inside = cell - corners[level];
	if (any(lessThan(inside, ivec2(0))) || any(greaterThanEqual(inside, ivec2(${KEPT_CELLS})))) return 0.;
	uint lamp = texelFetch(lamps, ivec3(cell & ${KEPT_CELLS - 1}, level), 0).x;
	return max(0., float(lamp & 15u) - max(0., abs(height - float(lamp >> 4u) * 2. - 1.) - slack));
}

float lightOf(int level, vec2 onMap, float height) {
	float wide = ${cellOf(0).toFixed(1)} * float(1 << 2 * level);
	vec2 at = onMap / wide - .5, share = fract(at);
	ivec2 cell = ivec2(floor(at));
	return mix(mix(lightAt(cell, level, height, wide), lightAt(cell + ivec2(1, 0), level, height, wide), share.x),
		mix(lightAt(cell + ivec2(0, 1), level, height, wide), lightAt(cell + 1, level, height, wide), share.x), share.y);
}

void main() {
	float depth = texelFetch(depths, ivec2(gl_FragCoord.xy), 0).x;
	bool isSky = depth == 1.;
	vec2 place = floor(gl_FragCoord.xy) + spot, lens = place * lookAt.xy + lookAt.zw;
	vec3 ray = right * lens.x + up * lens.y - back;
	float far = distanceOf(min(depth, .9999999)), height = heightOf(depth, place);
	vec2 onMap = eye.xz + unbend(ray * far);
	// The chip works these out from pixels beside each other, so before anything ends early
	vec3 here = vec3(onMap.x, height, onMap.y), side = cross(dFdx(here), dFdy(here));
	if (isSky) {
		if (isGlow) discard;
		result = vec4(mix(vec3(1), sky, dark), 1);
		return;
	}
	if (around > 0.) onMap.x -= round(onMap.x / around) * around;
	float steep = length(side);
	vec3 way = steep > 0. ? side / steep * (dot(side, ray) > 0. ? -1. : 1.) : vec3(0, 1, 0);   // out of the wall
	vec2 whole = onMap + world;
	float under = 0., inside = 0.;
	if (hasRooms) {
		float wall = smoothstep(.5, .8, length(way.xz));
		bool isGlass = depth < texelFetch(behind, ivec2(gl_FragCoord.xy), 0).x;
		if (isGlow && !isGlass) discard;
		under = roomLight(vec3(whole.x, height, whole.y) + way * vec3(1.2, 2, 1.2));
		// The light in the room behind a window
		if (wall > 0. && isGlass) inside = wall * max(roomLight(vec3(whole.x, height, whole.y) - way * 2.),
			roomLight(vec3(whole.x, height, whole.y) - way * 4.));
	}
	if (isGlow) {
		result = vec4(window * pow(inside / 15., 1.3) * .5 * dark, 1);
		return;
	}
	onMap += way.xz * 1.5;
	float rough = clamp(log2(pixel * far / 1.5) / 2., finest, ${(LEVELS - 1).toFixed(1)});
	// Beyond what is kept of a level the next one goes on, and comes little by little before
	for (int i = int(finest); i < ${LEVELS - 1}; i++) {
		vec2 cell = whole / (${cellOf(0).toFixed(1)} * float(1 << 2 * i)) - vec2(corners[i]), inner = min(cell, ${KEPT_CELLS.toFixed(1)} - cell) - 2.;
		float gone = 1. - clamp(min(inner.x, inner.y) / ${FADE.toFixed(1)}, 0., 1.);
		if (gone > 0.) rough = max(rough, float(i) + gone);
	}
	int level = int(rough);
	float light = isOpenSea(depth, place) ? 0. : lightOf(level, onMap + world, height);
	if (fract(rough) > 0. && level < ${LEVELS - 1} && !isOpenSea(depth, place)) light = mix(light, lightOf(level + 1, onMap + world, height), fract(rough));
	light = max(light, max(under, inside));
	float fog = clamp((length(ray) * far - fogFrom) / fogFrom, 0., 1.);
	vec3 shown = min(vec3(1), mix(night, sky, fog) + lamp * pow(light / 15., 1.1) * (1. - .85 * fog));
	result = vec4(mix(vec3(1), shown, dark), 1);
}`,
};

/** Takes a moment, in which the page goes on drawing. */
export async function makeNightPainter(gl) {
	return new NightPainter(gl, await makeProgramAside(gl, SHADERS));
}

/** @param own the colour that the owner has set, if any. Its strongest part becomes as strong as that of the usual one */
function lampLight(own, usual) {
	if (!own) return usual;
	const strength = Math.max(...usual) / (Math.max(...own) || 1);
	return own.map(part => part * strength);
}

class NightPainter {
	#gl;
	#program;
	/** The lamps of one world. */
	#lamps = null;
	#folder;
	roomsUntil = ROOMS_UNTIL;

	constructor(gl, program) {
		this.#gl = gl;
		this.#program = program;
	}

	draw(camera, about, depths, dark) {
		const gl = this.#gl, { program, at } = this.#program, around = wayAround(about), [middleX, middleZ] = about.middle;
		if (this.#folder !== about.folder) this.rest();
		this.#folder = about.folder;
		this.#lamps ??= new Lamps(gl, about.folder);
		const x = around ? camera.nearest(camera.x, middleX) : camera.x;
		gl.useProgram(program);
		setPlace(gl, at, camera, about, depths);
		gl.uniform1i(at.lamps, this.#lamps.keepAround(camera, x));
		gl.uniform2iv(at['corners[0]'], this.#lamps.corners);
		gl.uniform2f(at.world, middleX, middleZ);
		gl.uniform1f(at.around, around);
		gl.uniform1f(at.finest, this.#lamps.finest);
		const { rooms } = this.#lamps, hasRooms = camera.blocksPerPixel < ROOMS_UNTIL && Boolean(depths.behind);
		gl.uniform1f(at.dark, dark);
		const bright = (about.nightBrightness ?? 100) / 100, lamp = about.lampColour && partsOf(about.lampColour);
		gl.uniform3fv(at.night, NIGHT.map(part => part * bright));
		gl.uniform3fv(at.sky, SKY.map(part => Math.min(1, part * bright)));
		gl.uniform3fv(at.lamp, lampLight(lamp, LAMP));
		gl.uniform3fv(at.window, lampLight(lamp, WINDOW));
		gl.uniform1i(at.hasRooms, hasRooms);
		gl.uniform1i(at.isGlow, false);
		// Samplers of two kinds may never share a unit, also when nobody asks them
		rooms.show(at, camera, x, hasRooms);
		gl.uniform1i(at.behind, BEHIND_UNIT);
		if (hasRooms) {
			gl.activeTexture(gl.TEXTURE0 + BEHIND_UNIT);
			gl.bindTexture(gl.TEXTURE_2D, depths.behind);
		}
		// Colours below times these
		paintOver(gl, gl.ZERO, gl.SRC_COLOR);
		if (!hasRooms) return;
		// A lit window is brighter than its glass by day
		gl.uniform1i(at.isGlow, true);
		paintOver(gl, gl.ONE, gl.ONE);
	}

	/** Gives the memory back until the next picture. */
	rest() {
		this.#lamps?.close();
		this.#lamps = null;
	}
}
