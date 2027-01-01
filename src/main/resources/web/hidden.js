// Finds out which pieces of the city nobody sees, because walls hide them, and lets the rough city stand in for those, which has far fewer faces.
// The graphics chip answers some pictures late. Until then whoever comes around a corner sees rough land there instead of a hole.
import { SQUARES } from './fade.js';
import { makeProgramAside } from './graphics.js';
import { LAST_CELLS, ROUGH, widthOf } from './levels.js';
import { wake } from './redraw.js';

/** What is asked about is a box around the piece that is larger by so many blocks on all sides, and more while the camera moves. */
const ROOM = 2;
/** So many pictures an answer may be late, and what lies farther away than a wall at this distance comes out from behind it quicker than the camera moves. */
const LATE = 3, WALL = 150;
/** After so many pictures an answer says nothing any more: the piece may have been beside the picture since. */
const FORGET_AFTER = 12;
/** What is in sight is asked about only once in so many pictures: a box in plain sight costs the chip more than one behind a wall. */
const SELDOM = 4, RARELY = 32;
/** While less than this share of the faces is hidden, as from above, it is asked about rarely. */
const FEW = .05;
/** Pieces with fewer faces are always drawn. */
const LEAST_FACES = 1500;
/** While anything stands so close to the camera, nothing is left out: the next step may bring everything behind it into sight at once. */
const CLOSE = 1;
/** Where something closer than this fades into another look, it may open a view: answers from before say nothing then. */
const NEARBY = 64;
/** The page does not fall asleep before the answers have come, however slow the chip is. */
const SLOW_MS = 500;
/** Boxes end at a multiple of so many blocks, and so do the walls in them: squares with the same end are drawn in one go. */
const STEP = 16;
/** What a square of the rough city has that does not stand in. */
export const NOT_DRAWN = -1;
/** So many boxes are handed over at once. */
const AT_ONCE = 64, CORNERS = 36;

const BOXES = {
	vertex: `#version 300 es
precision highp float;
uniform mat4 matrix;
uniform vec4 boxes[${2 * AT_ONCE}];   // for each its lowest corner, relative to the eye, and its size
const int ORDER[${CORNERS}] = int[](0, 2, 1, 2, 3, 1, 4, 5, 6, 5, 7, 6, 0, 4, 2, 4, 6, 2, 1, 3, 5, 3, 7, 5, 0, 1, 4, 1, 5, 4, 2, 6, 3, 6, 7, 3);

void main() {
	int corner = ORDER[gl_VertexID % ${CORNERS}], box = gl_VertexID / ${CORNERS} * 2;
	gl_Position = matrix * vec4(boxes[box].xyz + boxes[box + 1].xyz * vec3(corner & 1, corner >> 1 & 1, corner >> 2), 1);
}`,
	fragment: `#version 300 es
precision lowp float;
out vec4 result;

void main() {
	result = vec4(1);
}`,
};

export class Hidden {
	#gl;
	#pieces;
	/** Made once the first picture is there. Nothing is asked before it is ready. */
	#program = null;
	#isMaking = false;
	#numbers = new Float32Array(AT_ONCE * 8);
	#all = [];
	/** The pictures whose answers are still to come: { queries, covers, turn, at, eye, sides, up }. */
	#open = [];
	#queries = [];
	/** Counts the pictures. */
	#turn = 0;
	#eye = null;
	/** Answers to questions up to this picture do not count, as the city was another one then. */
	#staleUntil = 0;
	#changes = 0;
	/** How far the eye went since the last picture, to the sides and up or down. */
	#sides = 0;
	#up = 0;
	#seldom = SELDOM;
	/** How many pieces the last picture left out. */
	count = 0;
	/** For measuring: without it everything is drawn. */
	isOn = true;

	constructor(gl, pieces) {
		this.#gl = gl;
		this.#pieces = pieces;
	}

	/** Marks in the list of what to draw what nobody sees as `isHidden`. Returns it with the squares of the rough city that stand in. */
	replace(items, camera) {
		const all = this.#all, { eye } = camera, turn = ++this.#turn;
		this.#sides = this.#eye ? sidesBetween(eye, this.#eye) : 0;
		this.#up = this.#eye ? Math.abs(eye[1] - this.#eye[1]) : 0;
		this.#eye = eye;
		this.count = all.length = 0;
		if (this.#changes !== this.#pieces.changes) this.#staleUntil = turn - 1;
		this.#changes = this.#pieces.changes;
		for (const item of items) {
			all.push(item);
			item.isHidden = false;
			item.cover = null;
			if (item.amount < 1 && item.distance < NEARBY) this.#staleUntil = turn;
			if (item.piece.level === ROUGH) item.piece.shownIn = turn;
		}
		// Boxes are not curved, and hardly anything hides anything on a ball
		if (camera.ball || !this.isOn) return all;
		let faces = 0, left = 0;
		for (const item of items) {
			const { piece, amount, gone } = item;
			// What fades is drawn as it is
			if (piece.level > LAST_CELLS || !piece.solid || piece.solid.count < LEAST_FACES || amount < 1 || gone) continue;
			const cover = item.cover = this.#coverOf(piece);
			if (!cover) continue;
			faces += piece.solid.count;
			if (!cover.isHidden) continue;
			cover.stretch = stretchOf(cover, camera);
			if (!this.isHidden(cover, eye)) continue;
			const { stand, squares } = cover;
			if (stand.shownIn === turn) continue;
			item.isHidden = true;
			left += piece.solid.count;
			this.count++;
			const standIn = stand.standIn ??= { piece: stand, distance: 0, amount: 1, gone: null, drawnIn: 0, squares: new Int16Array(SQUARES * SQUARES) };
			if (standIn.drawnIn !== turn) {
				standIn.drawnIn = turn;
				standIn.distance = item.distance;
				standIn.squares.fill(NOT_DRAWN);
				all.push(standIn);
			}
			for (const square of squares) standIn.squares[square] = cover.low;
		}
		this.#seldom = left < faces * FEW ? RARELY : SELDOM;
		return all;
	}

	/** Whether nobody saw this a moment ago, and the camera has not gone farther since than the box had room for. */
	isHidden({ isHidden, asked, stretch }, eye) {
		return isHidden && asked.turn > this.#staleUntil && this.#turn - asked.turn <= FORGET_AFTER
			&& sidesBetween(eye, asked.eye) * stretch <= ROOM + LATE * asked.sides * stretch
			&& Math.abs(eye[1] - asked.eye[1]) * stretch <= ROOM + LATE * asked.up * stretch;
	}

	/** What stands in for a piece, and the heights that hold both, with the walls around its squares. Null while the rough city is not here. Made anew with each of them. */
	#coverOf(piece) {
		const known = piece.cover;
		if (known?.solid === piece.solid && known.standSolid === known.stand.solid) return known;
		const up = ROUGH - Math.max(piece.level, 0), stand = this.#pieces.find(ROUGH, piece.x >> up, piece.z >> up);
		if (!stand?.solid) return null;
		const width = widthOf(piece.level), cell = width / 64, squares = squaresBelow(piece);
		let low = piece.lowest * cell, high = low + piece.height * cell;
		for (const square of squares) {
			low = Math.min(low, stand.spans[2 * square]);
			high = Math.max(high, stand.spans[2 * square + 1]);
		}
		low = Math.floor(low / STEP) * STEP;
		return piece.cover = { piece, solid: piece.solid, stand, standSolid: stand.solid, squares, width, low, high, stretch: 1, isHidden: null, asked: null };
	}

	/** Asks whether anything in the boxes around these would be seen in the picture that is on the film. `items` are those that lie in it. */
	ask(items, camera) {
		if (!this.#program) {
			this.#makeProgram();
			return;
		}
		const gl = this.#gl, { eye } = camera, { width, height } = gl.canvas;
		// As far from the eye as the corners of the picture begin
		const near = camera.near * Math.hypot(1, 1 / camera.zoom, width / height / camera.zoom);
		let asked = null, count = 0;
		for (const { cover } of items) {
			// Each has its own turn, so that not all are asked about in the same picture
			if (!cover || cover.isHidden === false && (this.#turn + cover.piece.x + 3 * cover.piece.z) % this.#seldom) continue;
			cover.stretch = stretchOf(cover, camera);
			const side = ROOM + LATE * this.#sides * cover.stretch, up = ROOM + LATE * this.#up * cover.stretch;
			const x = camera.westOf(cover.piece.x * cover.width, cover.width) - side, y = cover.low - eye[1] - up, z = cover.piece.z * cover.width - eye[2] - side;
			const wide = cover.width + 2 * side, high = cover.high - cover.low + 2 * up;
			if (x < near && x + wide > -near && y < near && y + high > -near && z < near && z + wide > -near) {
				cover.isHidden = false;
				continue;
			}
			if (!asked) {
				asked = { queries: [], covers: [], turn: this.#turn, at: performance.now(), eye, sides: this.#sides, up: this.#up, mayBeClose: false };
				this.#begin(camera);
			}
			this.#note(count, x, y, z, wide, high);
			asked.covers.push(cover);
			if (++count < AT_ONCE) continue;
			this.#send(asked, count);
			count = 0;
		}
		if (!asked) return;
		if (count) this.#send(asked, count);
		// Nothing is drawn that is nearer than this, so from afar there is nothing to ask
		if (asked.mayBeClose = camera.near < CLOSE) this.#askClose(asked, camera);
		this.#open.push(asked);
		gl.depthMask(true);
		gl.colorMask(true, true, true, false);
		gl.enable(gl.BLEND);
	}

	async #makeProgram() {
		if (this.#isMaking) return;
		this.#isMaking = true;
		try {
			this.#program = await makeProgramAside(this.#gl, BOXES);
		} catch (error) {
			// Then everything is drawn, as before
			console.warn(error);
		}
	}

	#begin(camera) {
		const gl = this.#gl;
		gl.useProgram(this.#program.program);
		gl.uniformMatrix4fv(this.#program.at.matrix, false, camera.matrix);
		gl.bindVertexArray(null);
		gl.disable(gl.BLEND);
		gl.depthMask(false);
		gl.colorMask(false, false, false, false);
	}

	/** Asks whether anything stands right before the camera: a wall across the picture at that distance, of which only what lies behind something counts. */
	#askClose({ queries }, { near, far }) {
		const gl = this.#gl;
		gl.uniformMatrix4fv(this.#program.at.matrix, false, [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]);
		this.#note(0, -1, -1, (far + near) / (far - near) - 2 * far * near / (far - near) / CLOSE, 2, 2, 0);
		gl.depthFunc(gl.GREATER);
		gl.disable(gl.CULL_FACE);
		this.#send({ queries }, 1);
		gl.enable(gl.CULL_FACE);
		gl.depthFunc(gl.LEQUAL);
	}

	/** Notes the lowest corner of a box and its size. */
	#note(i, x, y, z, wide, high, long = wide) {
		const numbers = this.#numbers, at = i * 8;
		numbers[at] = x;
		numbers[at + 1] = y;
		numbers[at + 2] = z;
		numbers[at + 4] = wide;
		numbers[at + 5] = high;
		numbers[at + 6] = long;
	}

	#send({ queries }, count) {
		const gl = this.#gl;
		gl.uniform4fv(this.#program.at['boxes[0]'], this.#numbers, 0, count * 8);
		for (let i = 0; i < count; i++) {
			const query = this.#queries.pop() ?? gl.createQuery();
			gl.beginQuery(gl.ANY_SAMPLES_PASSED_CONSERVATIVE, query);
			gl.drawArrays(gl.TRIANGLES, i * CORNERS, CORNERS);
			gl.endQuery(gl.ANY_SAMPLES_PASSED_CONSERVATIVE);
			queries.push(query);
		}
	}

	/** Hears what the chip has answered since. Returns whether something is in sight that the last picture has left out. */
	hear() {
		const gl = this.#gl;
		let isRough = false;
		// They come in the order of the questions
		while (this.#open.length && gl.getQueryParameter(this.#open[0].queries.at(-1), gl.QUERY_RESULT_AVAILABLE)) {
			const asked = this.#open.shift(), isClose = asked.mayBeClose && gl.getQueryParameter(asked.queries.at(-1), gl.QUERY_RESULT);
			asked.covers.forEach((cover, i) => {
				const isHidden = !isClose && !gl.getQueryParameter(asked.queries[i], gl.QUERY_RESULT);
				if (cover.isHidden && !isHidden) isRough = true;
				cover.isHidden = isHidden;
				cover.asked = asked;
			});
			this.#queries.push(...asked.queries);
		}
		if (this.count && this.#open.length && performance.now() - this.#open[0].at > SLOW_MS) wake();
		return isRough;
	}
}

/** How far apart two places are, whatever their heights. */
const sidesBetween = (a, b) => Math.hypot(a[0] - b[0], a[2] - b[2]);

/** How much quicker than the camera something comes out from behind a wall: 1 up to the distance of walls, and more beyond. */
function stretchOf({ piece, width }, camera) {
	const x = camera.westOf(piece.x * width, width), z = piece.z * width - camera.eye[2];
	return Math.max(1, Math.hypot(Math.max(x, 0, -x - width), Math.max(z, 0, -z - width)) / WALL);
}

/** The squares of the rough piece that a finer one covers. */
function squaresBelow({ level, x, z }) {
	const count = widthOf(level) * SQUARES / widthOf(ROUGH), west = x * count & SQUARES - 1, north = z * count & SQUARES - 1, squares = [];
	for (let j = north; j < north + count; j++) for (let i = west; i < west + count; i++) squares.push(j * SQUARES + i);
	return squares;
}
