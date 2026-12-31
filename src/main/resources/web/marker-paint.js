// Paints areas and their outlines onto the finished picture of the city, on whatever one sees there: on cliffs, roofs and trees as well.
// The page knows the height of the land only roughly, so what is laid on it by numbers disappears in every steep mountain.
import { copyDepth, setPlace } from './city-depth.js';
import { AREA, EDGE } from './marker-shapes.js';

const BYTES = 4;
/** Where the numbers of a part go: [location, how many, offset, whether it is a colour]. */
const AREA_PARTS = [[0, 4, 0], [2, 4, 4], [1, 2, 8], [3, 4, 10, true], [5, 4, 11], [6, 2, 15]];
const EDGE_PARTS = [[0, 4, 0], [1, 2, 4], [2, 4, 6, true], [3, 1, 7], [5, 4, 8], [6, 2, 12]];
/** So many corners make a box in one go. */
const BOX = 14;

export class GroundPaint {
	#gl;
	#areas;
	#edges;
	/** By the ids of layers. */
	#layers = new Map();
	#chosen;

	constructor(gl, areas, edges) {
		this.#gl = gl;
		this.#areas = areas;
		this.#edges = edges;
		this.#chosen = this.#list(EDGE, EDGE_PARTS);
	}

	#list(size, parts) {
		const gl = this.#gl, layout = gl.createVertexArray(), buffer = gl.createBuffer();
		gl.bindVertexArray(layout);
		gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
		for (const [location, count, offset, isColour] of parts) {
			gl.enableVertexAttribArray(location);
			gl.vertexAttribPointer(location, count, isColour ? gl.UNSIGNED_BYTE : gl.FLOAT, !!isColour, size * BYTES, offset * BYTES);
			gl.vertexAttribDivisor(location, 1);
		}
		gl.bindVertexArray(null);
		return { layout, buffer, size, count: 0 };
	}

	#fill(list, numbers, usage) {
		const gl = this.#gl;
		gl.bindBuffer(gl.ARRAY_BUFFER, list.buffer);
		gl.bufferData(gl.ARRAY_BUFFER, numbers, usage);
		list.count = numbers.length / list.size;
	}

	get ids() {
		return [...this.#layers.keys()];
	}

	/** Takes all shapes of a layer that lie on the ground. */
	take(id, shapes) {
		if (!shapes.length) return this.drop(id);
		if (!this.#layers.has(id)) this.#layers.set(id, { areas: this.#list(AREA, AREA_PARTS), edges: this.#list(EDGE, EDGE_PARTS) });
		for (const [name, list] of Object.entries(this.#layers.get(id))) {
			const all = new Float32Array(shapes.reduce((sum, shape) => sum + shape[name].length, 0));
			let next = 0;
			for (const shape of shapes) {
				all.set(shape[name], next);
				next += shape[name].length;
			}
			this.#fill(list, all, this.#gl.STATIC_DRAW);
		}
	}

	drop(id) {
		const lists = this.#layers.get(id);
		this.#layers.delete(id);
		for (const { layout, buffer } of Object.values(lists ?? {})) {
			this.#gl.deleteVertexArray(layout);
			this.#gl.deleteBuffer(buffer);
		}
	}

	/**
	 * @param use makes a program the one in use, with these settings
	 * @param depths of the picture, when somebody has copied them already
	 */
	draw(camera, ids, use, settings, chosen, film, city, depths) {
		const lists = ids.map(id => this.#layers.get(id)).filter(Boolean), gl = this.#gl;
		if (!lists.length) return;
		const known = depths ?? copyDepth(gl, camera, film, city, false);
		gl.enable(gl.BLEND);
		// The picture itself stays solid, or the page behind it would shine through
		gl.blendFuncSeparate(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA, gl.ZERO, gl.ONE);
		gl.disable(gl.DEPTH_TEST);
		gl.enable(gl.CULL_FACE);
		gl.cullFace(gl.FRONT);
		const draw = (program, more, all) => {
			use(program, { ...settings, ...more });
			setPlace(gl, program.at, camera, view.about, known);
			gl.uniform1f(program.at.pixel, 2 / camera.zoom / gl.canvas.height);
			for (const { layout, count } of all) {
				gl.bindVertexArray(layout);
				if (count) gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, BOX, count);
			}
		};
		draw(this.#areas, {}, lists.map(({ areas }) => areas));
		draw(this.#edges, {}, lists.map(({ edges }) => edges));
		if (chosen) {
			this.#fill(this.#chosen, chosen.edges, gl.STREAM_DRAW);
			draw(this.#edges, chosen.settings, [this.#chosen]);
		}
		gl.bindVertexArray(null);
		gl.cullFace(gl.BACK);
		gl.enable(gl.DEPTH_TEST);
	}
}
