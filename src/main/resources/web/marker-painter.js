// Draws the markers into the picture of the city, so that buildings can stand before them.
import { mayCurve, radiusOf, settingsOf, wayAround } from './globe.js';
import { makePrograms } from './graphics.js';
import { GroundPaint } from './marker-paint.js';
import { AREAS, EDGES, FILLS, LINES, SIGNS } from './marker-shaders.js';
import { LINE } from './marker-shapes.js';

const BYTES = 4, HEIGHT_OF_ZERO = 64;
/** Enough against flicker on walls, and from far away against the coarse shapes of buildings. */
const PULL = .01;
/** How strongly outlines behind buildings shine through. */
const LINES_BEHIND = .18;
/**
 * They do so up to this many times as far away as what one looks at, and some blocks more. Without an end the border of
 * the world would run across every house in a street.
 */
const BEHIND_REACH = 3, BEHIND_MORE = 200, NO_END = 1e9;
/** Closer than this many blocks nothing more counts as far away. */
const NEARBY = 400;
/** How many pixels are added to the line around the chosen marker. */
const CHOSEN = 3;
/** The numbers of a point: place 3, box 4, place in the sheet 4, how visible 1. */
export const SIGN = 12;

/** The numbers of a corner: place 3, and what marker-shapes.js tells about the shape 7. */
const FILL = 10;

/** Where the numbers go: [location, how many, offset, whether it is a colour]. */
const FILL_PARTS = [[0, 3, 0], [1, 4, 3, true], [5, 4, 4], [6, 2, 8]];
const LINE_PARTS = [[0, 3, 0], [1, 3, 3], [2, 4, 6, true], [3, 1, 7], [5, 4, 8], [6, 2, 12]];
const SIGN_PARTS = [[0, 3, 0], [1, 4, 3], [2, 4, 7], [3, 1, 11]];

/** On a ball, lines have to follow its curve: in so many parts for each of its radii. */
export const PARTS = 50;

/** Cuts lines into short parts where the world may be a ball. */
function follow(lines) {
	if (!mayCurve || !view.about.globe) return lines;
	const longest = radiusOf(view.about) / PARTS, partsOf = i => Math.ceil(Math.hypot(lines[i + 3] - lines[i], lines[i + 4] - lines[i + 1],
		lines[i + 5] - lines[i + 2]) / longest) || 1;
	let count = 0;
	for (let i = 0; i < lines.length; i += LINE) count += partsOf(i);
	// Nearly all lines are short enough
	if (count === lines.length / LINE) return lines;
	const all = new Float32Array(count * LINE);
	let next = 0;
	for (let i = 0; i < lines.length; i += LINE) {
		for (let part = 0, parts = partsOf(i); part < parts; part++, next += LINE) {
			// Copies four bytes each, as they are: some are colours and no numbers
			all.set(lines.subarray(i, i + LINE), next);
			for (let k = 0; k < 3; k++) {
				const from = lines[i + k], way = lines[i + 3 + k] - from;
				all[next + k] = from + way * part / parts;
				all[next + 3 + k] = from + way * (part + 1) / parts;
			}
		}
	}
	return all;
}

const sum = (shapes, name) => shapes.reduce((all, shape) => all + shape[name].length, 0);

export class MarkerPainter {
	#gl;
	#fills;
	#lines;
	#signs;
	/** Does all that lies on the ground. */
	#ground;
	/** For each layer its triangles and its pieces of line. */
	#layers = new Map();
	#points;
	#chosen;

	constructor(gl) {
		this.#gl = gl;
		const [fills, lines, signs, areas, edges] = makePrograms(gl, FILLS, LINES, SIGNS, AREAS, EDGES);
		[this.#fills, this.#lines, this.#signs] = [fills, lines, signs];
		this.#ground = new GroundPaint(gl, areas, edges);
		this.#points = this.#list(SIGN, SIGN_PARTS, 1);
		this.#chosen = this.#list(LINE, LINE_PARTS, 1);
	}

	#list(size, parts, divisor) {
		const gl = this.#gl, layout = gl.createVertexArray(), buffer = gl.createBuffer();
		gl.bindVertexArray(layout);
		gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
		for (const [location, count, offset, isColour] of parts) {
			gl.enableVertexAttribArray(location);
			gl.vertexAttribPointer(location, count, isColour ? gl.UNSIGNED_BYTE : gl.FLOAT, !!isColour, size * BYTES,
				offset * BYTES);
			gl.vertexAttribDivisor(location, divisor);
		}
		gl.bindVertexArray(null);
		return { layout, buffer, size, count: 0 };
	}

	#fill(list, numbers, count, usage, length = list.order ? numbers.length : count * list.size) {
		const gl = this.#gl;
		gl.bindBuffer(gl.ARRAY_BUFFER, list.buffer);
		gl.bufferData(gl.ARRAY_BUFFER, numbers, usage, 0, length);
		list.count = count;
	}

	/** Takes the lines and areas of a layer, once markers.js has made them. */
	take({ id, markers }) {
		const all = [...markers.values()].filter(({ point }) => !point).map(({ shape }) => shape), shapes = all.filter(({ rings }) => !rings);
		this.#ground.take(id, all.filter(({ rings }) => rings));
		if (!shapes.length) return this.#dropLists(id);
		let lists = this.#layers.get(id);
		if (!lists) {
			lists = { fills: this.#list(FILL, FILL_PARTS, 0), lines: this.#list(LINE, LINE_PARTS, 1) };
			lists.fills.order = this.#gl.createBuffer();
			this.#layers.set(id, lists);
		}
		this.#takeFills(lists.fills, shapes);
		let lines = new Float32Array(sum(shapes, 'lines'));
		let next = 0;
		for (const shape of shapes) {
			lines.set(shape.lines, next);
			next += shape.lines.length;
		}
		lines = follow(lines);
		this.#fill(lists.lines, lines, lines.length / LINE, this.#gl.STATIC_DRAW);
	}

	#takeFills(list, shapes) {
		const gl = this.#gl, all = new Float32Array(sum(shapes, 'corners') / 3 * FILL), order = new Uint32Array(sum(shapes, 'order'));
		let corner = 0, next = 0;
		for (const shape of shapes) {
			for (const number of shape.order) order[next++] = corner + number;
			for (let i = 0; i < shape.corners.length; i += 3, corner++) {
				all[corner * FILL] = shape.corners[i];
				all[corner * FILL + 1] = shape.corners[i + 1];
				all[corner * FILL + 2] = shape.corners[i + 2];
				all.set(shape.about, corner * FILL + 3);
			}
		}
		this.#fill(list, all, order.length, gl.STATIC_DRAW);
		gl.bindVertexArray(list.layout);
		gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, list.order);
		gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, order, gl.STATIC_DRAW);
		gl.bindVertexArray(null);
	}

	drop(id) {
		this.#ground.drop(id);
		this.#dropLists(id);
	}

	/** Forgets all layers. */
	clear() {
		for (const id of [...this.#layers.keys(), ...this.#ground.ids]) this.drop(id);
	}

	#dropLists(id) {
		const lists = this.#layers.get(id);
		this.#layers.delete(id);
		for (const { layout, buffer, order } of Object.values(lists ?? {})) {
			this.#gl.deleteVertexArray(layout);
			this.#gl.deleteBuffer(buffer);
			if (order) this.#gl.deleteBuffer(order);
		}
	}

	/**
	 * @param layers the ids of those to be drawn, @param signs { numbers, count, sheet } from marker-signs.js
	 * @param picture what is drawn on: { film, city, depths }, for what lies on the ground
	 */
	draw(camera, middle, layers, signs, chosen, { film, city, depths }) {
		const gl = this.#gl, density = gl.canvas.width / gl.canvas.clientWidth, { eye } = camera;
		const lens = camera.d / camera.reach;
		const common = {
			matrix: new Float32Array(camera.matrix), at: [middle[0] - eye[0], HEIGHT_OF_ZERO - eye[1], middle[1] - eye[2]],
			lens, density, pull: PULL * lens, picture: [gl.canvas.width, gl.canvas.height],
			scale: camera.zoom * gl.canvas.height / 2, wider: 0, looksAt: Math.max(NEARBY, camera.d),
			...settingsOf(camera.ball), around: wayAround(view.about),
		};
		const lists = layers.map(id => this.#layers.get(id)).filter(Boolean), outline = { wider: CHOSEN, looksAt: NO_END };
		this.#ground.draw(camera, layers, (...how) => this.#use(...how), common, chosen?.shape?.rings && { edges: chosen.shape.edges, settings: outline }, film, city, depths);
		gl.enable(gl.BLEND);
		// The picture itself stays solid, or the page behind it would shine through
		gl.blendFuncSeparate(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA, gl.ZERO, gl.ONE);
		gl.depthMask(false);
		gl.disable(gl.CULL_FACE);
		// Large areas are flat, and would lie below the ball. From so far away nothing stands before them
		if (camera.ball) gl.depthFunc(gl.ALWAYS);
		this.#use(this.#fills, common);
		for (const { fills } of lists) {
			gl.bindVertexArray(fills.layout);
			gl.drawElements(gl.TRIANGLES, fills.count, gl.UNSIGNED_INT, 0);
		}
		const lines = lists.map(list => list.lines);
		this.#drawTwice(this.#lines, common, lines, LINES_BEHIND, camera.d * BEHIND_REACH + BEHIND_MORE);
		if (chosen?.shape?.lines) {
			const all = follow(chosen.shape.lines);
			this.#fill(this.#chosen, all, all.length / LINE, gl.STREAM_DRAW);
			this.#drawTwice(this.#lines, { ...common, ...outline }, [this.#chosen], 1);
		}
		gl.blendFuncSeparate(gl.ONE, gl.ONE_MINUS_SRC_ALPHA, gl.ZERO, gl.ONE);
		signs.sheet.use();
		this.#fill(this.#points, signs.numbers, signs.count, gl.STREAM_DRAW);
		// Over everything, also a station below the ground: half behind a roof it would look sunk
		gl.depthFunc(gl.ALWAYS);
		this.#drawAll(this.#signs, common, [this.#points]);
		gl.bindVertexArray(null);
		gl.depthMask(true);
		gl.depthFunc(gl.LEQUAL);
	}

	#use({ program, at }, settings) {
		const gl = this.#gl;
		gl.useProgram(program);
		for (const [name, value] of Object.entries(settings)) {
			if (!at[name]) continue;
			if (name === 'matrix') gl.uniformMatrix4fv(at.matrix, false, value);
			else if (name === 'roll') gl.uniformMatrix3fv(at.roll, false, value);
			else if (value.length) gl[`uniform${value.length}fv`](at[name], value);
			else gl.uniform1f(at[name], value);
		}
		if (at.sheet) gl.uniform1i(at.sheet, 2);
	}

	/** Once what is in front, and once faintly what is behind something. */
	#drawTwice(program, settings, lists, behind, reach = NO_END) {
		const gl = this.#gl;
		if (!lists.some(({ count }) => count)) return;
		for (const [compare, strength, until] of settings.curve ? [[gl.ALWAYS, 1, NO_END]]
			: [[gl.GREATER, behind, reach], [gl.LEQUAL, 1, NO_END]]) {
			gl.depthFunc(compare);
			this.#drawAll(program, { ...settings, strength, until }, lists);
		}
	}

	#drawAll(program, settings, lists) {
		const gl = this.#gl;
		this.#use(program, settings);
		for (const { layout, count } of lists) {
			gl.bindVertexArray(layout);
			gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, 4, count);
		}
	}
}
