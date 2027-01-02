// Finds out for each pixel of the finished picture which place of the world it shows, from the depth on film.js. So whoever
// paints over the city, as relief-painter.js and night-painter.js do, need not draw it again.
import { findSpot } from './depth-spot.js';
import { setBall } from './globe.js';
import { BOTTOM } from './heights.js';
import { seaBelow } from './painter.js';
import { UNBEND } from './shaders.js';

/** Textures 0 to 5 belong to others. film.js has its copies at 6 as well, but never at the same time. */
const DEPTH_UNIT = 6;

/** One triangle that covers all of the picture. */
export const WHOLE = `#version 300 es
void main() {
	gl_Position = vec4(vec2(gl_VertexID & 1, gl_VertexID >> 1) * 4. - 1., 0, 1);
}`;

/** How the shader for the pixels begins. The depth of the sky is 1. */
export const PLACE = `#version 300 es
precision highp float;
precision highp int;
precision highp sampler2D;
${UNBEND}
uniform sampler2D depths;
uniform vec4 lookAt;     // turns a place in the picture into its direction: xy times it, zw added
uniform vec2 spot;       // the place in a pixel that its depth belongs to
uniform vec3 right, up, back;
uniform vec3 eye;        // x and z from the middle of the world, y from its bottom
uniform vec2 ends;       // the nearest and the farthest the picture reaches
uniform vec3 middle;     // how far away the middle of the picture is, its depth, and its height
uniform vec3 top;        // of the ball, where the camera looks: x and z from the eye, y from the bottom of the world
uniform float below;     // so much farther away than it looks lies the open sea of the ball, as in painter.js
uniform float dip;       // so many blocks too low is the sea of the ball, as its faces are flat
uniform float fogFrom;
uniform float pixel;     // how wide a pixel of the page is, one block away
uniform float sea;
uniform bool hasSea;

/** How far away something of this depth is. Close to 1, where most of it lies, 1 - depth is exact. */
float distanceOf(float depth) {
	return ends.x * ends.y / ((1. - depth) * ends.y + depth * ends.x);
}

/**
 * Whether it is the sea that painter.js draws where there are no pieces. Its depth does not say how high it is: on the flat
 * map it lies behind everything, and on the ball it belongs to the middle of the pixel, which near the edge is far off.
 */
bool isOpenSea(float depth, vec2 place) {
	if (curve == 0.) return depth > .999999;
	vec2 lens = (floor(place) + .5) * lookAt.xy + lookAt.zw;
	vec3 ray = right * lens.x + up * lens.y - back, way = normalize(ray);
	float along = dot(way, centre), past = length(centre - way * along), radius = 1. / curve;
	float far = along - sqrt(max(0., (radius - past) * (radius + past))) + below;
	return abs(distanceOf(depth) * length(ray) - far) < 1.;
}

/**
 * From far above, the eye and the ground are both a hundred thousand blocks away, and their difference would be rough.
 * So this counts from the middle of the picture, which lies as deep as most of the rest.
 */
float heightOf(float depth, vec2 place) {
	if (isOpenSea(depth, place)) return sea;
	float far = distanceOf(depth), beyond = far * middle.x * (depth - middle.y) * (ends.y - ends.x) / (ends.x * ends.y);
	vec2 lens = place * lookAt.xy + lookAt.zw;
	float height = middle.z - back.y * beyond + up.y * lens.y * far;
	if (curve == 0.) return height;
	// How far it is from the middle of the ball, less its radius, but without ever working out two numbers of that size
	vec3 from = (right * lens.x + up * lens.y - back) * far - top;
	from.y = height - top.y;
	height = top.y + (2. * from.y + curve * dot(from, from)) / (1. + length(vec3(0, 1, 0) + curve * from)) / relief;
	return hasSea && height < sea ? min(sea, height + dip) : height;
}
`;

/** Where in a pixel its depth comes from, by how many points it has. */
const spots = [];

/** Copies how far away everything in the picture is. Water and glass hide nothing on the film. Here they count, as the land does. */
export function copyDepth(gl, camera, film, city, needsBehind) {
	const { width, height } = gl.canvas, spot = spots[film.points] ??= findSpot(gl, film.points, DEPTH_UNIT);
	return { spot, behind: needsBehind ? film.copyDepthBehind() : null, texture: film.copyDepth(() => city.drawClearDepth(moved(camera, spot, width, height))) };
}

/** Tells a program that begins with `PLACE` what it needs for that. `at` is where its settings are. */
export function setPlace(gl, at, camera, about, { spot, texture }) {
	const { eye, near, far, reach, back, right, up, ball } = camera, lens = 1 / camera.zoom, { width, height } = gl.canvas;
	const pixel = 2 * lens / height;
	gl.activeTexture(gl.TEXTURE0 + DEPTH_UNIT);
	gl.bindTexture(gl.TEXTURE_2D, texture);
	gl.uniform1i(at.depths, DEPTH_UNIT);
	gl.uniform4f(at.lookAt, pixel, pixel, -width / height * lens, -(1 + camera.lift) * lens);
	gl.uniform2fv(at.spot, spot);
	gl.uniform3fv(at.right, right);
	gl.uniform3fv(at.up, up);
	gl.uniform3fv(at.back, back);
	gl.uniform3f(at.eye, eye[0] - about.middle[0], eye[1], eye[2] - about.middle[1]);
	gl.uniform2f(at.ends, near, far);
	gl.uniform3f(at.middle, reach, (far - near * far / reach) / (far - near), eye[1] - back[1] * reach);
	setBall(gl, at, ball);
	gl.uniform3f(at.top, camera.x - eye[0], about.sea - BOTTOM - 3, camera.z - eye[2]);
	gl.uniform1f(at.below, ball ? seaBelow(camera) : 0);
	gl.uniform1f(at.dip, ball ? seaBelow(camera) * 2 / ball.relief : 0);
	gl.uniform1f(at.fogFrom, camera.fogFrom);
	gl.uniform1f(at.pixel, pixel * width / gl.canvas.clientWidth);
	gl.uniform1f(at.sea, about.sea - BOTTOM);
	gl.uniform1i(at.hasSea, about.kind !== 'floating');
}

/** Paints with the program in use over all of the picture. The two say how its colours and those below come together. */
export function paintOver(gl, own, below) {
	gl.bindVertexArray(null);
	gl.disable(gl.DEPTH_TEST);
	gl.disable(gl.CULL_FACE);
	gl.enable(gl.BLEND);
	gl.blendFunc(own, below);
	gl.drawArrays(gl.TRIANGLES, 0, 3);
	gl.disable(gl.BLEND);
	gl.enable(gl.CULL_FACE);
	gl.enable(gl.DEPTH_TEST);
}

/** The same camera, but the middle of each pixel shows what lies at that spot of it. */
function moved(camera, spot, width, height) {
	const matrix = [...camera.matrix], [x, y] = [(spot[0] * 2 - 1) / width, (spot[1] * 2 - 1) / height];
	for (let i = 0; i < 16; i += 4) {
		matrix[i] -= x * matrix[i + 3];
		matrix[i + 1] -= y * matrix[i + 3];
	}
	return Object.create(camera, { matrix: { value: matrix }, westOf: { value: (...place) => camera.westOf(...place) } });
}
