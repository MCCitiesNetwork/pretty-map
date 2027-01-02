// A smoothed picture knows several depths for each pixel, and a copy of it keeps only one. Which one, each graphics chip
// decides for itself, and no browser tells. Seen from the side and from far away, half a pixel is several blocks of
// height, so this draws a slope and looks where in the pixel its depth comes from.
import { makePrograms } from './graphics.js';

/** The slope lies on a square of so many pixels. A power of two, so that nothing is rounded. */
const SIZE = 4;
const SLOPE = {
	vertex: `#version 300 es
uniform vec2 way;
void main() {
	vec2 at = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2.;
	gl_Position = vec4(at * 2. - 1., dot(at, way) * 2. - 1., 1);
}`,
	fragment: `#version 300 es
precision highp float;
precision highp sampler2D;
uniform sampler2D depths;
out vec4 result;

void main() {
	result = vec4(fract(texelFetch(depths, ivec2(1), 0).x * ${SIZE}.));
}`,
};

/** Returns x and y from 0 to 1, counted from the lower left corner of a pixel. `unit` is a texture that may be used. */
export function findSpot(gl, points, unit) {
	const [{ program, at }] = makePrograms(gl, SLOPE), before = gl.getParameter(gl.FRAMEBUFFER_BINDING);
	const smoothed = frameWith(gl, gl.DEPTH_ATTACHMENT, points, gl.DEPTH_COMPONENT24);
	const answer = frameWith(gl, gl.COLOR_ATTACHMENT0, 0, gl.RGBA8);
	const copy = gl.createFramebuffer(), depths = gl.createTexture(), pixel = new Uint8Array(4);
	gl.activeTexture(gl.TEXTURE0 + unit);
	gl.bindTexture(gl.TEXTURE_2D, depths);
	gl.texStorage2D(gl.TEXTURE_2D, 1, gl.DEPTH_COMPONENT24, SIZE, SIZE);
	gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
	gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
	gl.bindFramebuffer(gl.FRAMEBUFFER, copy);
	gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.DEPTH_ATTACHMENT, gl.TEXTURE_2D, depths, 0);
	gl.viewport(0, 0, SIZE, SIZE);
	gl.useProgram(program);
	gl.uniform1i(at.depths, unit);
	gl.bindVertexArray(null);
	gl.disable(gl.CULL_FACE);
	gl.disable(gl.BLEND);
	gl.enable(gl.DEPTH_TEST);
	gl.depthMask(true);
	gl.depthFunc(gl.ALWAYS);
	gl.colorMask(true, true, true, true);
	const spot = [[1, 0], [0, 1]].map(way => {
		gl.uniform2fv(at.way, way);
		// Nothing may be read from what is drawn on
		gl.bindTexture(gl.TEXTURE_2D, null);
		gl.bindFramebuffer(gl.FRAMEBUFFER, smoothed.frame);
		gl.drawArrays(gl.TRIANGLES, 0, 3);
		gl.bindFramebuffer(gl.DRAW_FRAMEBUFFER, copy);
		gl.blitFramebuffer(0, 0, SIZE, SIZE, 0, 0, SIZE, SIZE, gl.DEPTH_BUFFER_BIT, gl.NEAREST);
		gl.bindFramebuffer(gl.FRAMEBUFFER, answer.frame);
		gl.bindTexture(gl.TEXTURE_2D, depths);
		gl.drawArrays(gl.TRIANGLES, 0, 3);
		gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, pixel);
		return pixel[0] / 255;
	});
	for (const { frame, buffer } of [smoothed, answer]) {
		gl.deleteFramebuffer(frame);
		gl.deleteRenderbuffer(buffer);
	}
	gl.deleteFramebuffer(copy);
	gl.deleteTexture(depths);
	gl.deleteProgram(program);
	gl.depthFunc(gl.LEQUAL);
	gl.colorMask(true, true, true, false);
	gl.viewport(0, 0, gl.canvas.width, gl.canvas.height);
	gl.bindFramebuffer(gl.FRAMEBUFFER, before);
	return spot;
}

function frameWith(gl, place, points, format) {
	const frame = gl.createFramebuffer(), buffer = gl.createRenderbuffer();
	gl.bindFramebuffer(gl.FRAMEBUFFER, frame);
	gl.bindRenderbuffer(gl.RENDERBUFFER, buffer);
	gl.renderbufferStorageMultisample(gl.RENDERBUFFER, points, format, SIZE, SIZE);
	gl.framebufferRenderbuffer(gl.FRAMEBUFFER, place, gl.RENDERBUFFER, buffer);
	return { frame, buffer };
}
