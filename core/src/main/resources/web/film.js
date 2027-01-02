// What a picture is drawn on before the canvas shows it. A canvas can smooth edges by itself, but then the browser
// takes more memory for the depth of each point than it needs, and keeps it while nothing is drawn.
import { makePrograms } from './graphics.js';

/**
 * Chrome and its relatives empty the canvas before the first thing that is drawn after it was shown. In the middle of the
 * film that makes the chip put all of the film away and fetch it again: a seventh of the time of a picture on an M4.
 * So the page does it first. Safari does not need that, and would lose a little.
 */
const EMPTIES_LATE = 'chrome' in window;

/** Puts a kept picture back onto the film. */
const KEPT = {
	vertex: `#version 300 es
void main() {
	gl_Position = vec4(vec2(gl_VertexID & 1, gl_VertexID >> 1) * 4. - 1., 0, 1);
}`,
	fragment: `#version 300 es
precision highp float;
uniform sampler2D colours;
out vec4 result;

void main() {
	result = vec4(texelFetch(colours, ivec2(gl_FragCoord.xy), 0).rgb, 1);
}`,
};
/** Textures 0 to 5 belong to others. */
const KEPT_UNIT = 6;

export class Film {
	#gl;
	#frame = null;
	#buffers = [];
	#width = 0;
	#height = 0;
	#points = 0;
	/** A copy of the picture, so that something can move in front of it: { frame, colours, depth }. */
	#kept = null;
	/** How far away everything is behind glass and water: { frame, depth }. */
	#behind = null;
	#isKept = false;
	#showing;

	constructor(gl) {
		this.#gl = gl;
	}

	/** From here on everything is drawn on the film. So many `points` make one pixel, up to 4: that smooths the edges. */
	begin(points) {
		const gl = this.#gl, { width, height } = gl.canvas;
		if (EMPTIES_LATE) this.#emptyCanvas();
		if (!this.#frame || width !== this.#width || height !== this.#height || points !== this.#points) this.#make(width, height, points);
		gl.bindFramebuffer(gl.FRAMEBUFFER, this.#frame);
		this.#isKept = false;
	}

	/** So many points make a pixel. */
	get points() {
		return this.#points;
	}

	/**
	 * Copies only how far away everything is, and returns the texture. `more` may draw into that copy, and the film stays as
	 * it is.
	 */
	copyDepth(more) {
		const gl = this.#gl, area = [0, 0, this.#width, this.#height];
		this.#kept ??= this.#makeCopy();
		gl.bindFramebuffer(gl.DRAW_FRAMEBUFFER, this.#kept.frame);
		gl.blitFramebuffer(...area, ...area, gl.DEPTH_BUFFER_BIT, gl.NEAREST);
		gl.bindFramebuffer(gl.FRAMEBUFFER, this.#kept.frame);
		more();
		gl.bindFramebuffer(gl.FRAMEBUFFER, this.#frame);
		return this.#kept.depth;
	}

	/** Copies only how far away everything is on the film, where glass and water do not count. Returns the texture. */
	copyDepthBehind() {
		const gl = this.#gl, area = [0, 0, this.#width, this.#height];
		this.#behind ??= this.#makeCopy();
		gl.bindFramebuffer(gl.DRAW_FRAMEBUFFER, this.#behind.frame);
		gl.blitFramebuffer(...area, ...area, gl.DEPTH_BUFFER_BIT, gl.NEAREST);
		gl.bindFramebuffer(gl.FRAMEBUFFER, this.#frame);
		return this.#behind.depth;
	}

	/** Copies what is on the film so far. That takes memory, so it is only done while something moves. */
	keep() {
		const gl = this.#gl, area = [0, 0, this.#width, this.#height];
		this.#kept ??= this.#makeCopy();
		gl.bindFramebuffer(gl.DRAW_FRAMEBUFFER, this.#kept.frame);
		this.#kept.colours ??= this.#makeTexture(gl.RGBA8, gl.COLOR_ATTACHMENT0);
		gl.blitFramebuffer(...area, ...area, gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT, gl.NEAREST);
		gl.bindFramebuffer(gl.FRAMEBUFFER, this.#frame);
		this.#isKept = true;
	}

	/** Begins with the kept picture. Returns the texture that says how far away everything in it is, or null without one. */
	beginAgain() {
		if (!this.#isKept) return null;
		const gl = this.#gl, { colours, depth } = this.#kept;
		if (EMPTIES_LATE) this.#emptyCanvas();
		gl.bindFramebuffer(gl.FRAMEBUFFER, this.#frame);
		gl.viewport(0, 0, this.#width, this.#height);
		gl.depthMask(true);
		gl.clear(gl.DEPTH_BUFFER_BIT);
		this.#showing ??= makePrograms(gl, KEPT)[0];
		gl.useProgram(this.#showing.program);
		gl.uniform1i(this.#showing.at.colours, KEPT_UNIT);
		gl.activeTexture(gl.TEXTURE0 + KEPT_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, colours);
		gl.bindVertexArray(null);
		gl.disable(gl.DEPTH_TEST);
		gl.disable(gl.BLEND);
		gl.disable(gl.CULL_FACE);
		gl.colorMask(true, true, true, true);
		gl.drawArrays(gl.TRIANGLES, 0, 3);
		gl.colorMask(true, true, true, false);
		gl.enable(gl.DEPTH_TEST);
		return depth;
	}

	/** The colours come with the first picture that is kept. */
	#makeCopy() {
		const gl = this.#gl, frame = gl.createFramebuffer();
		gl.bindFramebuffer(gl.DRAW_FRAMEBUFFER, frame);
		return { frame, colours: null, depth: this.#makeTexture(gl.DEPTH_COMPONENT24, gl.DEPTH_ATTACHMENT) };
	}

	/** A part of the frame that is bound for drawing. */
	#makeTexture(format, place) {
		const gl = this.#gl, texture = gl.createTexture();
		gl.activeTexture(gl.TEXTURE0 + KEPT_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, texture);
		gl.texStorage2D(gl.TEXTURE_2D, 1, format, this.#width, this.#height);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
		gl.framebufferTexture2D(gl.DRAW_FRAMEBUFFER, place, gl.TEXTURE_2D, texture, 0);
		return texture;
	}

	#emptyCanvas() {
		const gl = this.#gl;
		gl.bindFramebuffer(gl.FRAMEBUFFER, null);
		gl.colorMask(true, true, true, true);
		gl.clear(gl.COLOR_BUFFER_BIT);
	}

	#make(width, height, points) {
		const gl = this.#gl;
		this.#drop();
		this.#width = width;
		this.#height = height;
		this.#points = points;
		this.#frame = gl.createFramebuffer();
		gl.bindFramebuffer(gl.FRAMEBUFFER, this.#frame);
		this.#attach(gl.RGBA8, gl.COLOR_ATTACHMENT0);
		this.#attach(gl.DEPTH_COMPONENT24, gl.DEPTH_ATTACHMENT);
	}

	#attach(format, place) {
		const gl = this.#gl, buffer = gl.createRenderbuffer();
		gl.bindRenderbuffer(gl.RENDERBUFFER, buffer);
		gl.renderbufferStorageMultisample(gl.RENDERBUFFER, this.#points, format, this.#width, this.#height);
		gl.framebufferRenderbuffer(gl.FRAMEBUFFER, place, gl.RENDERBUFFER, buffer);
		this.#buffers.push(buffer);
	}

	/** Puts the picture onto the canvas. The film need not remember anything after that. */
	end() {
		const gl = this.#gl, area = [0, 0, this.#width, this.#height];
		gl.bindFramebuffer(gl.DRAW_FRAMEBUFFER, null);
		gl.invalidateFramebuffer(gl.READ_FRAMEBUFFER, [gl.DEPTH_ATTACHMENT]);
		gl.blitFramebuffer(...area, ...area, gl.COLOR_BUFFER_BIT, gl.NEAREST);
		gl.invalidateFramebuffer(gl.READ_FRAMEBUFFER, [gl.COLOR_ATTACHMENT0]);
		gl.bindFramebuffer(gl.FRAMEBUFFER, null);
	}

	/** Gives its memory back until the next picture. The canvas goes on showing the last one. */
	free() {
		this.#drop();
		// Without another picture nothing else would send this off to the graphics chip
		this.#gl.flush();
	}

	/** The frame has to go as well: it holds on to its buffers. */
	#drop() {
		this.#gl.deleteFramebuffer(this.#frame);
		for (const buffer of this.#buffers) this.#gl.deleteRenderbuffer(buffer);
		this.#frame = null;
		this.#buffers = [];
		if (this.#behind) {
			this.#gl.deleteFramebuffer(this.#behind.frame);
			this.#gl.deleteTexture(this.#behind.depth);
			this.#behind = null;
		}
		if (!this.#kept) return;
		this.#gl.deleteFramebuffer(this.#kept.frame);
		this.#gl.deleteTexture(this.#kept.colours);
		this.#gl.deleteTexture(this.#kept.depth);
		this.#kept = null;
		this.#isKept = false;
	}
}
