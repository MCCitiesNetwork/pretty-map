// Talks to the graphics chip: programs, textures, and lists of faces.
import { free } from './free.js';
import { forNow } from './keep.js';
import { BIOMES_WIDE } from './piece.js';
import { PIXELS, QUADS_IN_ROW } from './quad-table.js';

/** A browser can take the graphics chip away. After this many times in a minute the page waits before it tries again. */
const TRIES = 3, MINUTE = 60_000;
const TEXTURE = 16;
/** Faces lie in textures this wide. */
export const FACES_IN_ROW = 512;
/** More faces than this take several calls. */
const FACES_AT_ONCE = 1 << 16;
/** Texture 0 holds the shapes of blocks, texture 1 their pictures, and this one the faces that are drawn. */
export const FACES_UNIT = 2;
/** And this one what a piece of cells wears on top. */
export const SKIN_UNIT = 3;
/** props.js has one more, and this one is for the colours of biomes in a piece of blocks. */
export const BIOMES_UNIT = 5;

export function openGraphics(canvas) {
	// film.js does the smoothing, and has a depth of its own
	const gl = canvas.getContext('webgl2', { antialias: false, depth: false, powerPreference: 'high-performance' });
	if (!gl) {
		sorry(say('no-graphics', 'This browser does not let the map use 3D graphics (WebGL 2). Switch on graphics acceleration in its settings, and allow WebGL for this page, or try another browser.'));
		throw new Error('No WebGL 2');
	}
	// All corners of a face carry the same `flat` numbers. Without this, browsers on Metal and Direct3D reorder the corners
	// of every single draw, only to take those numbers from the last corner instead of the first
	const order = gl.getExtension('WEBGL_provoking_vertex');
	order?.provokingVertexWEBGL(order.FIRST_VERTEX_CONVENTION_WEBGL);
	return gl;
}

/**
 * The name of the graphics chip, or of the program that does its work where the browser may not use it. Some browsers give
 * all chips the same name. To be asked before anything is handed to the chip, or the page waits until that is done.
 */
export function chipOf(gl) {
	const name = gl.getParameter(gl.RENDERER);
	// Chrome and Safari tell it only this way, and Firefox warns about it
	const more = name === 'WebKit WebGL' && gl.getExtension('WEBGL_debug_renderer_info');
	return more ? gl.getParameter(more.UNMASKED_RENDERER_WEBGL) : name;
}

/** Does something as soon as somebody looks at the page. */
export function whenSeen(action) {
	if (!document.hidden) action();
	else document.addEventListener('visibilitychange', () => whenSeen(action), { once: true });
}

/** Opens the page again when the chip is taken away (sleep, too many pages). `remember` keeps the place. */
export function reopenWhenLost(canvas, remember) {
	canvas.addEventListener('webglcontextlost', () => {
		const now = Date.now();
		const times = JSON.parse(forNow.get('lost') || '[]').filter(time => now - time < MINUTE);
		remember();
		setTimeout(() => whenSeen(() => {
			forNow.set('lost', JSON.stringify([...times, Date.now()]));
			location.reload();
		}), times.length < TRIES ? 500 : MINUTE);
	});
}

/** Hands over a program without asking for anything, as each question makes the page wait until the browser is done. */
function startProgram(gl, { vertex, fragment }) {
	const program = gl.createProgram();
	const shaders = [[gl.VERTEX_SHADER, vertex], [gl.FRAGMENT_SHADER, fragment]].map(([type, source]) => {
		const shader = gl.createShader(type);
		gl.shaderSource(shader, source);
		gl.compileShader(shader);
		gl.attachShader(program, shader);
		return shader;
	});
	gl.linkProgram(program);
	return { program, shaders };
}

function finishProgram(gl, { program, shaders }) {
	if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
		throw new Error(shaders.map(shader => gl.getShaderInfoLog(shader)).filter(Boolean).join('\n') || gl.getProgramInfoLog(program)
			|| 'The browser took the graphics away');
	}
	const at = {};
	for (let i = 0; i < gl.getProgramParameter(program, gl.ACTIVE_UNIFORMS); i++) {
		const { name } = gl.getActiveUniform(program, i);
		at[name] = gl.getUniformLocation(program, name);
	}
	return { program, at };
}

/** Browsers make programs side by side. Returns a function that waits for them, and then gives what `makePrograms` does. */
export function startPrograms(gl, ...sources) {
	const started = sources.map(source => startProgram(gl, source));
	return () => started.map(one => finishProgram(gl, one));
}

/** Returns for each its program, and where its settings are by name. */
export const makePrograms = (gl, ...sources) => startPrograms(gl, ...sources)();

/** The same for one, while the page goes on drawing. */
export async function makeProgramAside(gl, source) {
	const started = startProgram(gl, source), aside = gl.getExtension('KHR_parallel_shader_compile');
	while (aside && !gl.getProgramParameter(started.program, aside.COMPLETION_STATUS_KHR)) {
		await new Promise(done => setTimeout(done, 20));
	}
	return finishProgram(gl, started);
}

/** Puts the shapes of blocks into texture 0 and their pictures into texture 1. Returns both, to be deleted later. */
export function loadTextures(gl, table, pictures) {
	const shapes = gl.createTexture();
	gl.activeTexture(gl.TEXTURE0);
	gl.bindTexture(gl.TEXTURE_2D, shapes);
	const wide = QUADS_IN_ROW * PIXELS;
	gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA32F, wide, table.length / wide / 4, 0, gl.RGBA, gl.FLOAT, table);
	free(table);
	gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
	gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);

	const sheet = gl.createTexture(), kind = gl.TEXTURE_2D_ARRAY;
	gl.activeTexture(gl.TEXTURE1);
	gl.bindTexture(kind, sheet);
	gl.texImage3D(kind, 0, gl.RGBA8, TEXTURE, TEXTURE, pictures.byteLength / (TEXTURE * TEXTURE * 4), 0, gl.RGBA,
		gl.UNSIGNED_BYTE, pictures);
	gl.generateMipmap(kind);
	gl.texParameteri(kind, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
	gl.texParameteri(kind, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
	const slanted = gl.getExtension('EXT_texture_filter_anisotropic');
	if (slanted) gl.texParameterf(kind, slanted.TEXTURE_MAX_ANISOTROPY_EXT, 4);
	return [shapes, sheet];
}

/** Returns a function that gives a list for at least so many faces: the order that makes two triangles of four corners. */
export function cornerOrder(gl) {
	let buffer, size = 0;
	return faces => {
		if (faces <= size) return buffer;
		size = faces;
		const order = new Uint32Array(faces * 6);
		for (let face = 0; face < faces; face++) {
			[0, 1, 2, 2, 1, 3].forEach((corner, i) => {
				order[face * 6 + i] = face * 4 + corner;
			});
		}
		// Whoever draws with the last one keeps it alive
		gl.deleteBuffer(buffer);
		buffer = gl.createBuffer();
		gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, buffer);
		gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, order, gl.STATIC_DRAW);
		free(order);
		return buffer;
	};
}

/** The order of corners for the faces of all pieces. */
export function makeCorners(gl) {
	const corners = gl.createVertexArray();
	gl.bindVertexArray(corners);
	cornerOrder(gl)(FACES_AT_ONCE);
	gl.bindVertexArray(null);
	return corners;
}

/** Draws some faces of the bound list. `first` is the setting of the shaders that says where to begin. */
export function drawFaces(gl, first, from, count) {
	for (let done = 0; done < count; done += FACES_AT_ONCE) {
		gl.uniform1i(first, from + done);
		gl.drawElements(gl.TRIANGLES, Math.min(count - done, FACES_AT_ONCE) * 6, gl.UNSIGNED_INT, 0);
	}
}

/**
 * Hands a list of faces over, two numbers each. In a single call, with the last row filled up: browsers keep a copy of
 * the texture around when a second call follows.
 */
export function upload(gl, faces, count = faces.length / 2) {
	if (!faces.length) return null;
	const texture = gl.createTexture(), kind = gl.TEXTURE_2D, rows = Math.ceil(faces.length / 2 / FACES_IN_ROW);
	const wholeRows = new Uint32Array(rows * FACES_IN_ROW * 2);
	wholeRows.set(faces);
	gl.activeTexture(gl.TEXTURE0 + FACES_UNIT);
	gl.bindTexture(kind, texture);
	gl.texStorage2D(kind, 1, gl.RG32UI, FACES_IN_ROW, rows);
	gl.texParameteri(kind, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
	gl.texParameteri(kind, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
	gl.texSubImage2D(kind, 0, 0, 0, FACES_IN_ROW, rows, gl.RG_INTEGER, gl.UNSIGNED_INT, wholeRows);
	free(wholeRows);
	return { texture, count };
}

/** Hands over what a piece of cells wears on top, a square picture. */
export function uploadSkin(gl, skin) {
	if (!skin) return null;
	const texture = gl.createTexture(), kind = gl.TEXTURE_2D, size = Math.sqrt(skin.length);
	gl.activeTexture(gl.TEXTURE0 + SKIN_UNIT);
	gl.bindTexture(kind, texture);
	gl.texStorage2D(kind, Math.log2(size) + 1, gl.RGB5_A1, size, size);
	gl.texSubImage2D(kind, 0, 0, 0, size, size, gl.RGBA, gl.UNSIGNED_SHORT_5_5_5_1, skin);
	gl.generateMipmap(kind);
	gl.texParameteri(kind, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
	gl.texParameteri(kind, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
	gl.texParameteri(kind, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
	gl.texParameteri(kind, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
	const slanted = gl.getExtension('EXT_texture_filter_anisotropic');
	if (slanted) gl.texParameterf(kind, slanted.TEXTURE_MAX_ANISOTROPY_EXT, 4);
	gl.activeTexture(gl.TEXTURE0 + FACES_UNIT);
	return { texture };
}

/** Hands over how biomes paint a piece of blocks. Only where they differ does that take a picture. */
export function uploadBiomes(gl, biomes) {
	if (!biomes?.picture) return biomes;
	const texture = gl.createTexture(), kind = gl.TEXTURE_2D_ARRAY, size = BIOMES_WIDE;
	gl.activeTexture(gl.TEXTURE0 + BIOMES_UNIT);
	gl.bindTexture(kind, texture);
	gl.texStorage3D(kind, 1, gl.RGBA8, size, size, 3);
	gl.texSubImage3D(kind, 0, 0, 0, 0, size, size, 3, gl.RGBA, gl.UNSIGNED_BYTE, biomes.picture);
	gl.texParameteri(kind, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
	gl.texParameteri(kind, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
	gl.texParameteri(kind, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
	gl.activeTexture(gl.TEXTURE0 + FACES_UNIT);
	return { colours: biomes.colours, texture };
}

export function discard(gl, list) {
	if (list?.texture) gl.deleteTexture(list.texture);
}
