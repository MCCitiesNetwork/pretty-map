// What the graphics chip does with markers. Places are counted from the middle of the world.
import { PLACE } from './city-depth.js';
import { BEND, ONLY_BEND } from './shaders.js';

const START = `#version 300 es
precision highp float;
uniform mat4 matrix;
uniform vec3 at;       // the middle of the world, relative to the eye
uniform float lens;    // turns distances from the eye into those people think in, also when seen from straight above
uniform float pull;    // how far markers stand before walls and roofs they touch, for each block of distance
uniform vec2 picture;  // its size in pixels
${BEND}
uniform float around;  // so many blocks lead once around a planet, or 0

/** Where a place is, on that side of a planet that is nearer to the eye. All corners of one thing give the same key. */
vec3 put(vec3 place, vec3 key) {
	place += at;
	if (around > 0.) place.x -= round((key.x + at.x) / around) * around;
	return bend(place);
}
/** How well a place on the ball can be seen, as in globe.js. */
float visibility(vec3 place) {
	return curve == 0. ? 1. : smoothstep(.03, .2, dot(normalize(place - centre), normalize(-place)));
}
`;

const REACH = `
layout(location = 5) in vec4 reach;    // the ball around the marker: middle and radius
layout(location = 6) in vec2 limits;   // the nearest and farthest it is shown from

bool isShown() {
	float far = max(0., length(put(reach.xyz, reach.xyz)) - reach.w) * lens;
	return far >= limits.x && far <= limits.y;
}
`;

const NOWHERE = 'gl_Position = vec4(0, 0, 2, 1);';

export const FILLS = {
	vertex: START + REACH + `
layout(location = 0) in vec3 place;
layout(location = 1) in vec4 colour;
out vec4 shade;

void main() {
	shade = vec4(colour.rgb, colour.a * visibility(put(place, reach.xyz)));
	gl_Position = matrix * vec4(put(place, reach.xyz), 1);
	gl_Position.z += matrix[3].z * pull;
	if (!isShown()) ${NOWHERE}
}`,
	fragment: `#version 300 es
precision highp float;
in vec4 shade;
out vec4 result;

void main() {
	result = shade;
}`,
};

export const LINES = {
	vertex: START + REACH + `
layout(location = 0) in vec3 from;
layout(location = 1) in vec3 to;
layout(location = 2) in vec4 colour;
layout(location = 3) in float width;
uniform float density;   // pixels for each point of the screen
uniform float wider;
uniform float scale;     // pixels for a block at a distance of one block
uniform float strength;
uniform float looksAt;   // how far away that is what one looks at
flat out vec2 start;
flat out vec2 end;
flat out float half_;
flat out float large;    // whether it is much larger than what one looks at, as the border of the world mostly is
flat out vec4 shade;

const float NEAR = .3;

void main() {
	vec3 first = put(from, (from + to) / 2.), last = put(to, (from + to) / 2.);
	vec4 a = matrix * vec4(first, 1), b = matrix * vec4(last, 1);
	if (!isShown() || a.w < NEAR && b.w < NEAR) {
		${NOWHERE}
		return;
	}
	if (a.w < NEAR) a = mix(a, b, (NEAR - a.w) / (b.w - a.w));
	if (b.w < NEAR) b = mix(b, a, (NEAR - b.w) / (a.w - b.w));
	start = (a.xy / a.w * .5 + .5) * picture;
	end = (b.xy / b.w * .5 + .5) * picture;
	// Small areas far away would be all outline
	float middle = max(NEAR, (matrix * vec4(put(reach.xyz, reach.xyz), 1)).w);
	float most = max(1., reach.w * scale / middle * .3);
	half_ = (min(width * density, most) + wider * density) / 2.;
	large = smoothstep(.5, 1.5, reach.w / looksAt);
	shade = vec4(colour.rgb, strength * visibility((first + last) / 2.));

	vec2 along = end - start;
	along = length(along) > .001 ? normalize(along) : vec2(1, 0);
	vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2. - 1.;
	vec4 near = corner.x < 0. ? a : b;
	vec2 shift = (along * corner.x + vec2(-along.y, along.x) * corner.y) * (half_ + 1.);
	gl_Position = near;
	gl_Position.xy += shift / picture * 2. * near.w;
	gl_Position.z += matrix[3].z * pull;
}`,
	fragment: `#version 300 es
precision highp float;
flat in vec2 start;
flat in vec2 end;
flat in float half_;
flat in float large;
flat in vec4 shade;
uniform float lens;
uniform float looksAt;
uniform float until;   // from how far away on it fades, and at twice that it is gone
out vec4 result;

void main() {
	vec2 along = end - start, here = gl_FragCoord.xy - start;
	float share = clamp(dot(here, along) / max(dot(along, along), 1e-6), 0., 1.);
	float far = lens / gl_FragCoord.w;
	// Otherwise it would be a thick line across the whole horizon
	float rest = 1. - large * smoothstep(1., 3., far / looksAt);
	float cover = clamp(max(half_ * mix(.4, 1., rest), .5) + .5 - length(here - along * share), 0., 1.) * mix(.25, 1., rest);
	if (cover == 0.) discard;
	result = vec4(shade.rgb, shade.a * cover * (1. - smoothstep(until, until * 2., far)));
}`,
};

/** Pictures and labels of points. They always face the eye, and stand as far away as their point. */
export const SIGNS = {
	vertex: START + `
layout(location = 0) in vec3 point;
layout(location = 1) in vec4 box;     // its left lower corner from the point, and its size, in pixels
layout(location = 2) in vec4 from;    // the same in the sheet, from the top
layout(location = 3) in float visible;
uniform highp sampler2D sheet;
out vec2 uv;
flat out float alpha;

void main() {
	vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1);
	uv = (from.xy + vec2(corner.x, 1. - corner.y) * from.zw) / vec2(textureSize(sheet, 0));
	alpha = visible;
	gl_Position = matrix * vec4(put(point, point), 1);
	// On whole pixels, so that text is sharp
	vec2 pixel = round((gl_Position.xy / gl_Position.w * .5 + .5) * picture) + box.xy + corner * box.zw;
	gl_Position.xy = (pixel / picture * 2. - 1.) * gl_Position.w;
}`,
	fragment: `#version 300 es
precision highp float;
uniform highp sampler2D sheet;
in vec2 uv;
flat in float alpha;
out vec4 result;

void main() {
	result = texture(sheet, uv) * alpha;
	if (result.a == 0.) discard;
}`,
};

/**
 * What lies on the ground is painted onto whatever one sees there, as nobody knows exactly how high the land is. So a part is
 * an upright box that holds it, as high as all that stands there, and each pixel looks whether the place it shows lies inside.
 * Only the far sides of the box are drawn: that is one look for each pixel, also when the eye is in the box.
 */
const BOX = `${START}
${REACH}
layout(location = 1) in vec2 heights;
uniform float pixel;     // how wide a pixel is, one block away
flat out float middleX;

/** Puts a corner of the box around a rectangle: west, north, east, south. It is wider by so many pixels, as those look beside their middle. */
void box(vec4 around_, float wider) {
	vec3 corner = vec3(0x287a >> gl_VertexID & 1, 0x02af >> gl_VertexID & 1, 0x31e3 >> gl_VertexID & 1);
	vec3 low = vec3(around_.x, heights.x, around_.y), high = vec3(around_.z, heights.y, around_.w);
	vec3 key = vec3((low.x + high.x) / 2., 0, 0), place = mix(low, high, corner);
	middleX = key.x;
	place += (corner * 2. - 1.) * max(.05, length(put(place, key)) * pixel * (wider + 1.5));
	gl_Position = matrix * vec4(put(place, key), 1);
	// However far away: the depth of the city is looked up, and nothing may be cut off at the end of the picture
	gl_Position.z = 0.;
	if (!isShown()) gl_Position = vec4(0, 0, 2, 1);
}
`;

/** Finds the place that a pixel shows. */
const FIND = `${PLACE}
uniform float around;
flat in float middleX;
out vec4 result;

/** Its x and z from the middle of the world, and its height from the bottom of it. Nothing in the sky. */
bool find(out vec3 found, out vec2 at, out float far) {
	float depth = texelFetch(depths, ivec2(gl_FragCoord.xy), 0).x;
	if (depth == 1.) return false;
	at = floor(gl_FragCoord.xy) + spot;
	vec2 lens = at * lookAt.xy + lookAt.zw;
	vec3 ray = right * lens.x + up * lens.y - back;
	bool isOpen = isOpenSea(depth, at);
	if (isOpen && !hasSea) return false;
	far = isOpen && curve == 0. ? (sea - eye.y) / min(ray.y, -.0001) : distanceOf(depth);
	// Walls often stand right on a border. They belong to the block behind them
	vec2 onMap = eye.xz + unbend(ray * far) + normalize(ray).xz * .02;
	if (around > 0.) onMap.x -= round((onMap.x - middleX) / around) * around;
	found = vec3(onMap.x, heightOf(depth, at), onMap.y);
	return true;
}
`;

/** Parts of areas, with four corners each. */
export const AREAS = {
	vertex: `${BOX}
layout(location = 0) in vec4 first;
layout(location = 2) in vec4 second;
layout(location = 3) in vec4 colour;
flat out vec4 one;
flat out vec4 two;
flat out vec4 shade;

void main() {
	one = first;
	two = second;
	shade = colour;
	box(vec4(min(min(first.xy, first.zw), min(second.xy, second.zw)), max(max(first.xy, first.zw), max(second.xy, second.zw))), 0.);
}`,
	fragment: `${FIND}
flat in vec4 one;
flat in vec4 two;
flat in vec4 shade;

/** Works out the same for the same side of two parts, so that each place on it belongs to exactly one of them. */
bool isInside(vec2 from, vec2 to, vec2 place) {
	bool isTurned = from.x > to.x || from.x == to.x && from.y > to.y;
	vec2 start = isTurned ? to : from, way = (isTurned ? from : to) - start, there = place - start;
	float side = way.x * there.y - way.y * there.x;
	return isTurned ? side < 0. : side >= 0.;
}

void main() {
	vec3 found;
	vec2 at;
	float far;
	if (!find(found, at, far)) discard;
	vec2 place = found.xz;
	if (!isInside(one.xy, one.zw, place) || !isInside(one.zw, two.xy, place) || !isInside(two.xy, two.zw, place) || !isInside(two.zw, one.xy, place)) discard;
	result = shade;
}`,
};

/** Pieces of their outlines, equally wide on the screen wherever they run. */
export const EDGES = {
	vertex: `${BOX}
layout(location = 0) in vec4 ends;
layout(location = 2) in vec4 colour;
layout(location = 3) in float width;
uniform float density;
uniform float wider;
uniform float scale;
uniform float looksAt;
flat out vec4 line;
flat out vec4 shade;
flat out float half_;
flat out float large;

void main() {
	line = ends;
	shade = colour;
	// Small areas far away would be all outline
	float middle = max(.3, (matrix * vec4(put(reach.xyz, reach.xyz), 1)).w);
	half_ = (min(width * density, max(1., reach.w * scale / middle * .3)) + wider * density) / 2.;
	large = smoothstep(.5, 1.5, reach.w / looksAt);
	box(vec4(min(ends.xy, ends.zw), max(ends.xy, ends.zw)), half_ + 1.);
}`,
	fragment: `${FIND}
${ONLY_BEND}
uniform float lens;
uniform float looksAt;
flat in vec4 line;
flat in vec4 shade;
flat in float half_;
flat in float large;

/** Where a place on the map is in the picture, in pixels. */
vec2 toPicture(vec2 place, float height) {
	vec3 there = bend(vec3(place.x - eye.x, height - eye.y, place.y - eye.z));
	return (vec2(dot(right, there), dot(up, there)) / -dot(back, there) - lookAt.zw) / lookAt.xy;
}

/** How many blocks across the line the picture moves on from here to the next pixel, on that side where the land goes on more evenly. */
float acrossTo(ivec2 way, vec3 there, vec2 across) {
	float least = 1e9, change = 0.;
	for (int side = -1; side < 2; side += 2) {
		ivec2 next = clamp(ivec2(gl_FragCoord.xy) + way * side, ivec2(0), textureSize(depths, 0) - 1);
		vec2 lens = (vec2(next) + spot) * lookAt.xy + lookAt.zw;
		vec3 place = (right * lens.x + up * lens.y - back) * distanceOf(texelFetch(depths, next, 0).x);
		float apart = distance(place, there);
		if (apart > 0. && apart < least) {
			least = apart;
			change = dot(unbend(place) - unbend(there), across);
		}
	}
	return change;
}

void main() {
	vec3 found;
	vec2 at;
	float far;
	if (!find(found, at, far)) discard;
	vec2 way = line.zw - line.xy;
	float blocks = length(way), along = dot(found.xz - line.xy, way /= blocks), near = clamp(along, 0., blocks);
	vec2 closest = line.xy + way * near, there = toPicture(closest, found.y);
	float inPixel = lookAt.x * far;
	vec2 off = at - there, run = toPicture(closest + way * inPixel * 4., found.y) - there;
	float away = near == along ? abs(off.x * run.y - off.y * run.x) / max(length(run), 1e-6) : length(off);

	float distant = lens * far;
	// Otherwise it would be a thick line across the whole horizon
	float rest = 1. - large * smoothstep(1., 3., distant / looksAt);
	float cover = clamp(max(half_ * mix(.4, 1., rest), .5) + .5 - away, 0., 1.) * mix(.25, 1., rest);
	if (cover == 0.) discard;

	// All of a wall that stands on the line lies on it. There the place does not change across the line
	vec2 across = vec2(-way.y, way.x), lensAt = at * lookAt.xy + lookAt.zw;
	vec3 here = (right * lensAt.x + up * lensAt.y - back) * far;
	float change = length(vec2(acrossTo(ivec2(1, 0), here, across), acrossTo(ivec2(0, 1), here, across)));
	float level = length(toPicture(closest + across * inPixel * 4., found.y) - there) / (inPixel * 4.);
	cover *= smoothstep(.05, .15, change * level);
	if (cover == 0.) discard;
	result = vec4(shade.rgb, cover);
}`,
};
