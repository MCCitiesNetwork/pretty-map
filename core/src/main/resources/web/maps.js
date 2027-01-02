// What maps in item frames show, for own-looks.js. props.js loads this once it is needed. A map fills its whole block, so several beside
// each other make one large picture, and no seam may show between them.
import { load } from './aside.js';
import { cornersOfSide, makeOwnLooks } from './own-looks.js';
import { BEND, FRAGMENT_START, LIGHT } from './shaders.js';

/** A map in dots, to each side, and how many lie beside each other on the sheet. */
const SIZE = 128, ACROSS = 32;
/** So many rows the sheet has at first, and at most. One row takes 2.7 MB of the graphics chip. */
const ROWS = 2, MOST_ROWS = 32;
/** A map can be halved until it is one dot, as only whole maps lie beside each other. */
const HALVINGS = 7;
/** MapColours.java writes so many colours before the maps. */
const COLOURS = 256;

const SHADERS = {
	vertex: `#version 300 es
precision highp float;
precision highp int;
uniform mat4 matrix;
uniform vec3 at;   // the point all places are relative to, relative to the eye
uniform vec3 size;   // how wide and high a picture is, and how many lie beside each other
layout(location = 0) in vec3 corner;
layout(location = 2) in vec2 place;
layout(location = 3) in vec4 stand;
layout(location = 4) in vec4 look;   // where its east and its up go, whether it glows, the place of its picture, how much of it is shown
out vec2 dots;
flat out vec2 from;
flat out vec3 kind;   // the light of the sky, whether it glows, and how much is shown
${BEND}

/** 0 to 5 for east, west, up, down, south and north, as Prop.java says it. */
vec3 along(int axis) {
	vec3 way = vec3(axis / 2 == 0, axis / 2 == 1, axis / 2 == 2);
	return (axis & 1) == 1 ? -way : way;
}

void main() {
	int ways = int(look.x + .5);
	gl_Position = matrix * vec4(bend(along(ways % 6) * corner.x + along(ways / 6) * corner.y + stand.xyz + at), 1);
	gl_Position.z -= gl_Position.w * 3e-6;   // just before the wall, as shaders.js does with overlays
	kind = vec3(stand.w, look.y, look.w);
	dots = place;
	from = vec2(mod(look.z, size.z), floor(look.z / size.z)) * size.xy;
}`,
	fragment: FRAGMENT_START + LIGHT + `
uniform sampler2D sheet;
uniform vec2 whole;   // how wide and high the sheet is
in vec2 dots;
flat in vec2 from;
flat in vec3 kind;

float grain() {
	return fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(.06711056, .00583715))));
}

void main() {
	if (grain() >= kind.z) discard;
	vec2 right = dFdx(dots), down = dFdy(dots);
	// Dots with edges that are one pixel of the screen wide
	vec2 seam = floor(dots + .5), spot = seam + clamp((dots - seam) / max(fwidth(dots), vec2(1e-5)), -.5, .5);
	// Never so close to the edge that the map beside it on the sheet shows
	float reach = .5 * exp2(clamp(ceil(log2(max(length(right), length(down)))), 0., ${HALVINGS}.));
	vec4 colour = textureGrad(sheet, (from + clamp(spot, reach, ${SIZE}. - reach)) / whole, right / whole, down / whole);
	if (colour.a < .02) discard;
	// What is clear is black on the sheet
	colour.rgb /= colour.a;
	result = vec4(fog(kind.y > .5 ? colour.rgb : colour.rgb * lightFrom(1., 1., kind.x)), colour.a);
}`,
};

export function makeMaps(gl) {
	const corners = cornersOfSide([0, 0, 1], [1, 0, 0], [0, -1, 0], [0, 0, 0], [.5, .5], [SIZE / 2, SIZE / 2], [SIZE / 2, SIZE / 2]);
	return makeOwnLooks(gl, { corners: new Float32Array(corners.flat()), wide: SIZE, high: SIZE, across: ACROSS, down: ROWS, mostDown: MOST_ROWS, halvings: HALVINGS,
		isSmooth: true, shaders: SHADERS, bring, lookOf });
}

/** What the shader gets instead of a turn. @param at where the numbers of a map begin, as Prop.java writes them */
export function lookOf(numbers, at) {
	return [numbers[at + 3] + 6 * numbers[at + 4], numbers[at + 5]];
}

/** @param file as MapPictures.java writes it. Returns the dots of each map in there, with four bytes for each */
export function readMaps(file) {
	const colours = new Uint32Array(file.slice(0, COLOURS * 4).buffer), maps = [];
	for (let from = COLOURS * 4; from < file.length; from += SIZE * SIZE) {
		const dots = new Uint32Array(SIZE * SIZE);
		for (let i = 0; i < dots.length; i++) dots[i] = colours[file[from + i]];
		maps.push(new Uint8Array(dots.buffer));
	}
	return maps;
}

async function bring(names) {
	const { bytes } = await load(new URL(`data/maps/${names.join()}.gz`, location).href), pictures = readMaps(bytes);
	return { pictures, all: [bytes, ...pictures] };
}
