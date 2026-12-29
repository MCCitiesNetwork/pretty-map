// Paints how high things are, and grids, over the finished picture of the city. Its depth says where each pixel lies, so the city
// itself knows nothing of this. relief.js loads it once somebody wants to see it.
import { paintOver, PLACE, setPlace, WHOLE } from './city-depth.js';
import { makeProgramAside } from './graphics.js';
import { wayAround } from './globe.js';
import { CHUNK, firstLine, MAP, SCALES } from './grids.js';
import { BOTTOM } from './heights.js';

/** The open sea of painter.js begins so far inside the edge of the world. */
const SEA_INSIDE = 20;
/** Where colours begin between islands, which have no sea. */
const ISLANDS = 48;
/** From low to high. They also get lighter, so that they can be told apart without seeing all colours. */
const COLOURS = [[.33, .24, .56], [.23, .32, .55], [.13, .57, .55], [.44, .8, .35], [.99, .91, .15]];
/** Lines of maps lie at least so many pixels apart, or every other one fades. Those of chunks are gone when they come so close. */
const LEAST_CELL = 24, LEAST_CHUNK = 9;
/** Road markings and roofs are white, so the borders of maps are not. */
const YELLOW = '1., .86, .18';

const SHADERS = {
	vertex: WHOLE,
	fragment: `${PLACE}
uniform float width;     // of a line, in pixels
uniform float land, bottom;
uniform vec2 half_;      // of a map with corners
uniform float base;      // where the colours begin
uniform bool colours, lines;
uniform float level;     // of the water, or 0
uniform bool maps, chunks;
uniform vec2 firstLines; // of the grids, from the middle of the world
uniform float around;    // a whole planet, or 0
uniform vec3 ramp[${COLOURS.length}];
out vec4 result;

/** A layer of colour over what is there. */
void lay(vec3 colour, float much) {
	result = vec4(colour * much, much) + result * (1. - much);
}

/** The height as it counts for lines. The sea is all of one height, also where rough cells have it a block higher or lower. */
float evened(float height) {
	return (hasSea && height > sea - 3.5 && height < sea + 1. ? sea + 1. : height) - bottom + .44;
}

/** How much of a line runs between here and the next pixel. Whole and half blocks are never right on it. */
float lineTo(ivec2 way, float height, float steps) {
	ivec2 at = clamp(ivec2(gl_FragCoord.xy) + way, ivec2(0), textureSize(depths, 0) - 1);
	float depth = texelFetch(depths, at, 0).x;
	if (depth == 1.) return 0.;
	float other = evened(heightOf(depth, vec2(at) + spot)), here = evened(height);
	float line = floor(max(here, other) / steps) * steps;
	if (line <= min(here, other)) return 0.;
	return clamp(width / 2. + .5 - (line - here) / (other - here), 0., 1.);
}

float linesOf(float height, float steps) {
	return max(max(lineTo(ivec2(1, 0), height, steps), lineTo(ivec2(-1, 0), height, steps)),
		max(lineTo(ivec2(0, 1), height, steps), lineTo(ivec2(0, -1), height, steps)));
}

/** The place that a direction meets on level ground at the height of another one. */
vec2 levelWith(vec3 there, vec3 above, vec2 at) {
	vec2 lens = at * lookAt.xy + lookAt.zw;
	vec3 ray = right * lens.x + up * lens.y - back;
	return unbend(ray * dot(there, above) / dot(ray, above));
}

/** How the place on the map changes from here to the next pixel, on that side where the land goes on more evenly. */
vec2 changeTo(ivec2 way, vec3 there, vec2 onMap) {
	vec2 change = vec2(0);
	float least = 1e9;
	for (int side = -1; side < 2; side += 2) {
		ivec2 at = clamp(ivec2(gl_FragCoord.xy) + way * side, ivec2(0), textureSize(depths, 0) - 1);
		float depth = texelFetch(depths, at, 0).x;
		vec2 lens = (vec2(at) + spot) * lookAt.xy + lookAt.zw;
		vec3 place = (right * lens.x + up * lens.y - back) * distanceOf(depth);
		float apart = distance(place, there);
		if (apart > 0. && apart < least) {
			least = apart;
			change = unbend(place) - onMap;
		}
	}
	return change;
}

/** How many pixels away the nearest line is, of those that go one way and those that go the other. */
vec2 toLines(vec2 place, float steps, vec2 blocksInPixel) {
	return abs(fract(place / steps + .5) - .5) * steps / blocksInPixel;
}

/** Light lines with a dark edge, so that they show on any ground, by day and by night. */
void layGrid(vec3 colour, float wide, vec2 away, vec2 isLevel, float much) {
	vec2 edges = clamp(wide / 2. + width + .5 - away, 0., 1.) * isLevel, lights = clamp(wide / 2. + .5 - away, 0., 1.) * isLevel;
	lay(vec3(.04, .05, .08), .55 * much * max(edges.x, edges.y));
	lay(colour, .95 * much * max(lights.x, lights.y));
}

void drawGrids(vec3 there, vec2 at) {
	vec3 above = curve == 0. ? vec3(0, 1, 0) : normalize(there - centre);
	vec2 onMap = unbend(there), place = eye.xz + onMap;
	// Level ground tells how close together lines are. The land itself is too rough for that
	vec2 toRight = levelWith(there, above, at + vec2(1, 0)) - onMap, toTop = levelWith(there, above, at + vec2(0, 1)) - onMap;
	vec2 blocksInPixel = max(vec2(length(vec2(toRight.x, toTop.x)), length(vec2(toRight.y, toTop.y))), 1e-6);
	// Beyond the edge of a planet it begins anew on the other side
	if (around > 0.) place.x -= round(place.x / around) * around;
	place -= firstLines;
	float widest = max(blocksInPixel.x, blocksInPixel.y) * width;
	// The farther away, the larger the maps: every other line fades, and those that stay are borders of maps twice as wide
	float finer = max(0., log2(widest * ${LEAST_CELL.toFixed(1)} / ${MAP.toFixed(1)}));
	float steps = ${MAP.toFixed(1)} * exp2(min(floor(finer), ${SCALES.toFixed(1)}));
	float fine = finer < ${SCALES.toFixed(1)} ? 1. - fract(finer) : max(0., ${(SCALES + 1).toFixed(1)} - finer);
	float chunky = smoothstep(${LEAST_CHUNK.toFixed(1)}, ${(LEAST_CHUNK * 2).toFixed(1)}, ${CHUNK.toFixed(1)} / widest);
	vec2 away = toLines(place, chunks && chunky > 0. ? ${CHUNK.toFixed(1)} : steps, blocksInPixel);
	// Up close there is more to tell the lines from
	float wide = width * mix(2., 1., smoothstep(.3, 2., widest));
	if (min(away.x, away.y) > wide / 2. + width + .5) return;

	// On a slope or a wall the place changes less from pixel to pixel, so the line would get wider. Walls often stand right on a
	// line. There it does not change at all, and all of the wall would be the line
	vec2 x = changeTo(ivec2(1, 0), there, onMap), y = changeTo(ivec2(0, 1), there, onMap);
	vec2 share = vec2(length(vec2(x.x, y.x)), length(vec2(x.y, y.y))) / blocksInPixel, isLevel = smoothstep(.05, .15, share);
	blocksInPixel *= clamp(share, .1, 1.);
	if (chunks) layGrid(vec3(1), width, toLines(place, ${CHUNK.toFixed(1)}, blocksInPixel), isLevel, .6 * chunky);
	if (maps) {
		layGrid(vec3(${YELLOW}), wide, toLines(place, steps, blocksInPixel), isLevel, fine);
		if (finer < ${SCALES.toFixed(1)}) layGrid(vec3(${YELLOW}), wide, toLines(place, steps * 2., blocksInPixel), isLevel, 1.);
	}
}

void main() {
	float depth = texelFetch(depths, ivec2(gl_FragCoord.xy), 0).x;
	if (depth == 1.) discard;   // the sky
	vec2 place = floor(gl_FragCoord.xy) + spot, lens = place * lookAt.xy + lookAt.zw;
	vec3 ray = right * lens.x + up * lens.y - back;
	bool isOpen = isOpenSea(depth, place);
	if (isOpen && !hasSea) discard;
	float far = isOpen && curve == 0. ? (sea - eye.y) / min(ray.y, -.0001) : distanceOf(depth);
	float height = heightOf(depth, place), blocks = length(ray) * far;
	vec2 onMap = eye.xz + unbend(ray * far);
	bool isInside = isOpen && curve == 0. || half_.x > 0. ? all(lessThan(abs(onMap), half_)) : length(onMap) < land;
	if (hasSea && !isInside && height < sea + (curve > 0. ? 1. : -1.5)) discard;   // the sea around the world
	result = vec4(0);

	if (colours) {
		float high = sqrt(clamp((height - base) / 180., 0., 1.)) * ${(COLOURS.length - 1).toFixed(1)};
		int one = min(int(high), ${COLOURS.length - 2});
		float much = hasSea ? smoothstep(0., 1.5, max(height - sea - 1.1, sea - 2. - height)) : 1.;
		lay(mix(ramp[one], ramp[one + 1], high - float(one)), .62 * much);
	}
	if (lines) {
		// Farther away, and where the land is seen from the side, every other line fades until only twice the step is left
		float finer = max(0., log2(pixel * far * 6. / max(.2, -ray.y / length(ray)) / 5.));
		float steps = 5. * exp2(floor(finer));
		float much = max(linesOf(height, steps) * (1. - fract(finer)), linesOf(height, steps * 2.));
		lay(vec3(.1, .06, .03), .75 * much);
	}
	if (level > 0.) {
		// The surface of water lies a little below the top of its block. Rough cells may have the sea a block higher, so it
		// keeps its own colour until it has risen by two. The land beside it shows the first block already.
		// From afar both are of the same height
		float under = level - .11 - height, deep = 1. - exp(-under / 14.);
		bool isSea = level < sea + 1.5 && height > sea - 1.5 && height < sea + (pixel * far > 2. ? .05 : -.05);
		if (under > .05 && !isSea) lay(mix(vec3(.3, .72, .98), vec3(.02, .1, .42), deep), mix(.6, .88, deep));
	}
	if (maps || chunks) drawGrids(ray * far, place);
	result *= 1. - .85 * clamp((blocks - fogFrom) / fogFrom, 0., 1.);
	if (result.a == 0.) discard;
}`,
};

/** Takes a moment, in which the page goes on drawing. */
export async function makeReliefPainter(gl) {
	return new ReliefPainter(gl, await makeProgramAside(gl, SHADERS));
}

class ReliefPainter {
	#gl;
	#program;

	constructor(gl, program) {
		this.#gl = gl;
		this.#program = program;
	}

	/** `sea` is the height that the sea rises to, or null. */
	draw(camera, about, depths, { colours, lines, sea, maps, chunks }) {
		const gl = this.#gl, { program, at } = this.#program, density = gl.canvas.width / gl.canvas.clientWidth;
		gl.useProgram(program);
		setPlace(gl, at, camera, about, depths);
		gl.uniform1f(at.width, Math.max(1, density));
		gl.uniform1f(at.bottom, -BOTTOM);
		gl.uniform1f(at.land, about.radius - SEA_INSIDE);
		// A planet has no end to the west and east
		gl.uniform2f(at.half_, about.half ? camera.isPlanet ? 1e9 : about.half[0] - SEA_INSIDE : 0, about.half ? about.half[1] - SEA_INSIDE : 0);
		gl.uniform1f(at.base, (about.kind === 'floating' ? ISLANDS : about.sea) - BOTTOM);
		gl.uniform1i(at.colours, colours);
		gl.uniform1i(at.lines, lines);
		gl.uniform1f(at.level, sea === null ? 0 : sea - BOTTOM);
		gl.uniform1i(at.maps, maps);
		gl.uniform1i(at.chunks, chunks);
		gl.uniform2fv(at.firstLines, about.middle.map(firstLine));
		gl.uniform1f(at.around, wayAround(about));
		gl.uniform3fv(at['ramp[0]'], COLOURS.flat());
		paintOver(gl, gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
	}
}
