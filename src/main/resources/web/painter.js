// Draws the chosen pieces.
import { mayCurve, setBall } from './globe.js';
import { BIOMES_UNIT, drawFaces, FACES_UNIT, loadTextures, makeCorners, SKIN_UNIT, startPrograms } from './graphics.js';
import { NOT_DRAWN } from './hidden.js';
import { BLOCKS, LAST_CELLS, PROPS, widthOf } from './levels.js';
import { BIOMES_WIDE } from './piece.js';
import { touch } from './redraw.js';
import { BALL, BLOCKS as BLOCK_SHADERS, CELLS, COLUMNS, MIXED_BLOCKS, SEA } from './shaders.js';
import { Waters } from './waters.js';
import { lookOf } from './worlds.js';

/** Rooms and small parts are left out beyond these distances, in blocks. */
const ROOMS_UNTIL = 150, SMALL_UNTIL = 220;

const TRY_AGAIN = 5000;
/** Around the ball, when the world is one. */
const SPACE = [.035, .06, .12];
/** How dark the edge of the ball is. */
const SHADE = .85;
/** How much farther away its sea is taken to be: on a planet, which has land or water everywhere, by this share of its radius. */
const BELOW_PLANET = .012, BELOW = 3;
export const seaBelow = ({ ball, isPlanet }) => isPlanet ? ball.radius * BELOW_PLANET : BELOW;
/** Where nothing lies on a planet, its sea turns into the colour of the pole between these parts of the way there from the equator. */
const SEA_UNTIL = .75, POLE_FROM = .85;
/** The patches at the poles of a planet begin and are solid at these parts of the way there from the equator. */
const PATCH_FROM = .915, PATCH_SOLID = .945;
/** They come while the ball gets round, between these two. Up close everything that is built there can be seen. */
const PATCH_FADES = .55, PATCH_THERE = .85;
/** The open sea, until the page knows the map's own. */
const WATER = [.17, .32, .58];
/** The depth of the sea where nobody has been yet: behind all land, and in front of the sky. `isOpenSea` in city-depth.js knows it by that. */
const BEHIND = .9999995;
/** Where the colours of grass, leaves and water lie among the tints. */
const FIRST_PAINT = 3, LAST_PAINT = 12;
/** So many blocks wide is the place of one biome. */
const BIOME = 4;

/** Long before the first picture: these take the graphics chip a while. */
export const startPainter = gl => startPrograms(gl, BLOCK_SHADERS, CELLS, COLUMNS, SEA, MIXED_BLOCKS, ...mayCurve ? [BALL] : []);

export class Painter {
	#gl;
	#city;
	#blocks;
	#cells;
	#columns;
	#sea;
	/** For pieces of blocks with several biomes. */
	#mixed;
	#ball;
	#corners;
	#textures = [];
	#tints;
	#waters = new Waters();
	/** What blocks are painted with in the usual biome. A piece says nothing when that is its only one. */
	#usual;
	/** Which of the two programs for blocks is in use, and the biome that the one for a single biome knows. */
	#inUse;
	/** The colour of the sky and the light, for this picture. */
	#look;
	#shown;
	/** The pieces of blocks in the last picture, from far to near. */
	#clear = [];
	/** Draws furniture and the like, once there is any in the picture. */
	#props;
	/** What lay in the last picture, hidden or not. */
	seen = [];
	/** Faces in the last picture. */
	faces = 0;
	/** The colours of the patches at the poles, or null without any. */
	poles = null;
	/** For measuring: 'near' or 'far' draws only those pieces, and `all` also what lies outside the picture. */
	only = null;
	all = false;

	/** `programs` is what `startPainter` returned. */
	constructor(gl, city, programs) {
		this.#gl = gl;
		this.#city = city;
		[this.#blocks, this.#cells, this.#columns, this.#sea, this.#mixed, this.#ball] = programs();
		this.#corners = makeCorners(gl);
	}

	/** Real blocks are drawn from here on. */
	showShapes(table, tints, pictures) {
		for (const texture of this.#textures) this.#gl.deleteTexture(texture);
		this.#textures = loadTextures(this.#gl, table, pictures);
		this.#tints = tints.flat();
		this.#usual = this.#tints.slice(FIRST_PAINT, LAST_PAINT);
	}

	draw(items, camera) {
		const gl = this.#gl;
		this.#look = lookOf(this.#city.about);
		gl.viewport(0, 0, gl.canvas.width, gl.canvas.height);
		gl.clearColor(...this.#look.sky, 1);
		gl.disable(gl.BLEND);
		gl.depthMask(true);
		gl.colorMask(true, true, true, true);
		gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
		// Leaves and glass are half clear to what is drawn behind them, but the picture is not to the page behind it:
		// that would shine through at every edge
		gl.colorMask(true, true, true, false);
		gl.enable(gl.DEPTH_TEST);
		gl.enable(gl.CULL_FACE);
		gl.depthFunc(gl.LEQUAL);
		gl.activeTexture(gl.TEXTURE0 + FACES_UNIT);
		gl.bindVertexArray(this.#corners);
		this.faces = 0;
		// Near ones first: what they cover need not be painted
		const seen = this.seen = items.filter(item => this.#isInPicture(item.piece, camera)).sort((a, b) => a.distance - b.distance);
		const blocks = seen.filter(({ piece }) => piece.level === BLOCKS);
		this.#meetWaters(blocks);
		if (this.only !== 'far') this.#drawBlocks(blocks, camera);
		if (this.only !== 'near') this.#drawCells(seen, camera);
		if (this.only !== 'far') this.#drawProps(blocks, camera);
		this.#drawColumns(seen, camera);
		if (camera.ball) this.#drawBall(camera);
		else if (this.#city.about.kind === 'land') this.#drawSea(camera);
		this.#clear = blocks.reverse();
		this.#drawClear(this.#clear, camera);
		if (camera.ball) this.#shadeBall(camera);
		return blocks.length;
	}

	#meetWaters(blocks) {
		for (const { piece: { biomes } } of blocks) {
			if (!biomes || biomes.isMet) continue;
			biomes.isMet = true;
			for (let i = 6; i < biomes.colours.length; i += 9) this.#waters.meet([...biomes.colours.subarray(i, i + 3)]);
		}
	}

	/** A loaded piece knows how high it really is: leaves it out when that box is outside the picture. */
	#isInPicture(piece, camera) {
		if (this.all || piece.level > LAST_CELLS || piece.height === undefined) return true;
		const width = widthOf(piece.level), cell = width / 64, { eye } = camera;
		return camera.sees(camera.westOf(piece.x * width, width) - 2, piece.lowest * cell - eye[1] - 2, piece.z * width - eye[2] - 2,
			width + 4, piece.height * cell + 4);
	}

	#use({ program, at }, camera) {
		const gl = this.#gl;
		gl.useProgram(program);
		gl.uniformMatrix4fv(at.matrix, false, new Float32Array(camera.matrix));
		gl.uniform1f(at.fogFrom, camera.fogFrom);
		gl.uniform3fv(at.skyColour, this.#look.sky);
		gl.uniform3fv(at.daylight, this.#look.light);
		const { width, height } = gl.canvas, lens = 1 / camera.zoom;
		gl.uniform4f(at.lookAt, 2 / height * lens, 2 / height * lens, -width / height * lens, -(1 + camera.lift) * lens);
		if (at.faces) gl.uniform1i(at.faces, FACES_UNIT);
		if (at.waters) gl.uniformMatrix4fv(at.waters, false, this.#waters.matrix);
		setBall(gl, at, camera.ball);
		return at;
	}

	#drawBlocks(items, camera) {
		if (!this.#tints) return; // the shapes are still on their way
		const gl = this.#gl;
		this.#startBlocks(items, camera, 0);
		gl.enable(gl.SAMPLE_ALPHA_TO_COVERAGE);
		for (const { piece, distance, amount, isHidden } of items) {
			if (!piece.solid || isHidden) continue;
			const at = this.#showBiomes(piece, camera);
			gl.uniform1f(at.amount, amount);
			// The faces lie in groups: outside, small parts, rooms. Each has the six sides and the slanted ones
			const groups = distance < ROOMS_UNTIL ? 3 : distance < SMALL_UNTIL ? 2 : 1;
			this.#drawSides(piece, groups * 7, 7, at, camera);
		}
		gl.disable(gl.SAMPLE_ALPHA_TO_COVERAGE);
	}

	/** Gets both programs ready. That for several biomes only when it is needed. */
	#startBlocks(items, camera, clear) {
		const gl = this.#gl, { right, up, back } = camera, across = [...right, ...up, ...back.map(part => -part)];
		for (const program of items.some(({ piece }) => piece.biomes?.texture) ? [this.#mixed, this.#blocks] : [this.#blocks]) {
			const at = this.#use(program, camera);
			gl.uniform1i(at.quads, 0);
			gl.uniform1i(at.pictures, 1);
			gl.uniform3fv(at['tints[0]'], this.#tints);
			gl.uniform1f(at.lens, camera.d / camera.reach);
			gl.uniform1f(at.clear, clear);
			if (!at.biomes) continue;
			gl.uniform1i(at.biomes, BIOMES_UNIT);
			gl.uniformMatrix3fv(at.across, false, across);
			gl.uniform1f(at.texel, 1 / (BIOME * BIOMES_WIDE));
		}
		this.#inUse = this.#blocks;
		this.#shown = null;
	}

	/** Says how grass, leaves and water look in a piece. Returns where the program that draws it has its numbers. */
	#showBiomes({ x, z, biomes }, camera) {
		const gl = this.#gl, width = widthOf(BLOCKS), program = biomes?.texture ? this.#mixed : this.#blocks, { at } = program;
		if (program !== this.#inUse) gl.useProgram(program.program);
		this.#inUse = program;
		if (biomes?.texture) {
			const over = corner => (1 - corner / BIOME) / BIOMES_WIDE;
			gl.uniform2f(at.eyeOver, over(camera.westOf(x * width, width)), over(z * width - camera.eye[2]));
			gl.activeTexture(gl.TEXTURE0 + BIOMES_UNIT);
			gl.bindTexture(gl.TEXTURE_2D_ARRAY, biomes.texture);
			gl.activeTexture(gl.TEXTURE0 + FACES_UNIT);
		} else if (biomes !== this.#shown) {
			const paints = biomes ? Array.from(biomes.colours, part => part / 255) : this.#usual;
			gl.uniform3fv(at['tints[0]'], [...this.#tints.slice(0, FIRST_PAINT), ...paints]);
			this.#shown = biomes;
		}
		return at;
	}

	#drawProps(items, camera) {
		if (this.#props === undefined) {
			if (items.some(({ piece }) => this.#city.has(PROPS, piece.x, piece.z))) this.#loadProps();
			return;
		}
		if (!this.#props) return;
		this.faces += this.#props.draw(items, camera, program => this.#use(program, camera));
		this.#gl.activeTexture(this.#gl.TEXTURE0 + FACES_UNIT);
		this.#gl.bindVertexArray(this.#corners);
	}

	async #loadProps() {
		this.#props = null;
		try {
			const { makeProps } = await import('./props.js');
			this.#props = await makeProps(this.#gl, this.#city);
		} catch (error) {
			console.warn(error);
			await new Promise(done => setTimeout(done, TRY_AGAIN));
			this.#props = undefined;
		}
		touch();
	}

	/** Files of furniture that are on their way. */
	get coming() {
		return this.#props === null ? 1 : this.#props?.coming ?? 0;
	}

	#drawCells(items, camera) {
		const gl = this.#gl, at = this.#use(this.#cells, camera);
		gl.uniform1i(at.skin, SKIN_UNIT);
		for (const { piece, amount, gone, isHidden } of items) {
			if (piece.level === BLOCKS || piece.level > LAST_CELLS || !piece.solid || isHidden) continue;
			this.#leaveOut(gone, at);
			gl.uniform1f(at.amount, amount);
			gl.uniform1f(at.cell, 2 ** piece.level);
			const plain = piece.skin ?? piece.fine?.texture;
			gl.uniform1i(at.hasShade, plain ? 0 : 1);
			if (plain) this.#dress(plain, at);
			else if (piece.picture) this.#dress(piece.picture.texture, at, .5, piece.x & 1, piece.z & 1);
			this.#drawSides(piece, 6, 6, at, camera);
		}
	}

	/** Lets a piece wear a picture, or the part of it that is `size` of its width and lies at x, z. */
	#dress({ texture }, at, size = 1, x = 0, z = 0) {
		const gl = this.#gl;
		gl.uniform3f(at.part, size / 64, size * x, size * z);
		gl.activeTexture(gl.TEXTURE0 + SKIN_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, texture);
		gl.activeTexture(gl.TEXTURE0 + FACES_UNIT);
	}

	/** `gone` says how much of each square of the piece finer ones show instead. */
	#leaveOut(gone, at) {
		this.#gl.uniform1i(at.hasGone, gone ? 1 : 0);
		if (gone) this.#gl.uniform4fv(at['gone[0]'], gone);
	}

	#drawColumns(items, camera) {
		const gl = this.#gl, at = this.#use(this.#columns, camera);
		gl.uniform1i(at.skin, SKIN_UNIT);
		for (const { piece, amount, gone, squares } of items) {
			if (piece.level <= LAST_CELLS || !piece.solid) continue;
			this.#leaveOut(gone, at);
			gl.uniform1f(at.amount, amount);
			gl.uniform1f(at.cell, 2 ** piece.level);
			const picture = piece.picture?.texture;
			gl.uniform1f(at.worn, picture ? piece.picture.shown : 0);
			if (picture) this.#dress(picture, at);
			if (squares) this.#drawSquares(piece, squares, at, camera);
			else this.#drawAll(piece, piece.solid, at, camera);
		}
	}

	#drawSea(camera) {
		const gl = this.#gl, at = this.#use(this.#sea, camera), { sea, middle, radius, half, water = WATER } = this.#city.about;
		gl.uniform3f(at.at, 0, sea + 61 - camera.eye[1], 0);
		// A planet has no end to the west and east
		gl.uniform2f(at.half_, camera.isPlanet ? 1e9 : half?.[0] ?? 0, half?.[1] ?? 0);
		gl.uniform2f(at.middle, middle[0] - camera.eye[0], middle[1] - camera.eye[2]);
		gl.uniform1f(at.land, radius - 20);
		gl.uniform3fv(at.water, water);
		gl.uniform1i(at.isBehind, 0);
		gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
		// And where nobody has been yet, but never over a valley that lies lower than the sea
		gl.uniform1i(at.isBehind, 1);
		gl.depthRange(BEHIND, BEHIND);
		gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
		gl.depthRange(0, 1);
	}

	#drawBall(camera) {
		const gl = this.#gl, at = this.#use(this.#ball, camera), { amount } = camera.ball;
		gl.uniformMatrix3fv(at.turn, false, [...camera.right, ...camera.up, ...camera.back]);
		gl.uniform1f(at.shade, 0);
		gl.uniform3fv(at.water, this.#city.about.water ?? WATER);
		gl.uniform1f(at.below, seaBelow(camera));
		this.#setPoles(at, camera, 1, SEA_UNTIL, POLE_FROM);
		gl.uniform3fv(at.space, this.#look.sky.map((value, i) => value + (SPACE[i] - value) * amount));
		gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
	}

	/** The colours of the poles, how solid they are, and between which parts of the way there they begin. */
	#setPoles(at, { ball }, there, from, solid) {
		const gl = this.#gl, { poles } = this, end = poles ? this.#city.about.half[1] * ball.curve : 0;
		gl.uniform3f(at.patches, poles ? there : 0, end * from, end * solid);
		if (!poles) return;
		gl.uniform3fv(at.north, poles[0]);
		gl.uniform3fv(at.south, poles[1]);
	}

	/** Darker towards the edge, land and sea alike. */
	#shadeBall(camera) {
		const gl = this.#gl, at = this.#use(this.#ball, camera);
		gl.uniformMatrix3fv(at.turn, false, [...camera.right, ...camera.up, ...camera.back]);
		gl.uniform1f(at.shade, SHADE * camera.ball.amount);
		const there = Math.min(1, Math.max(0, (camera.ball.amount - PATCH_FADES) / (PATCH_THERE - PATCH_FADES)));
		this.#setPoles(at, camera, there, PATCH_FROM, PATCH_SOLID);
		gl.enable(gl.BLEND);
		gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
		gl.depthMask(false);
		// Only where something was drawn, so mountains at the edge get their shade as well and the sky does not
		gl.depthFunc(gl.GREATER);
		gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
		gl.depthFunc(gl.LEQUAL);
		gl.depthMask(true);
	}

	/** Glass and water, from far to near. */
	#drawClear(items, camera) {
		if (!this.#tints) return;
		const gl = this.#gl;
		gl.enable(gl.BLEND);
		gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
		gl.depthMask(false);
		this.#drawClearFaces(items, camera);
		gl.depthMask(true);
	}

	/** Draws the glass and water of the last picture once more, for a depth in which they count. */
	drawClearDepth(camera) {
		if (!this.#tints || !this.#clear.some(({ piece }) => piece.clear)) return;
		const gl = this.#gl, { faces } = this;
		gl.disable(gl.BLEND);
		gl.enable(gl.CULL_FACE);
		gl.bindVertexArray(this.#corners);
		this.#drawClearFaces(this.#clear, camera);
		this.faces = faces;
	}

	#drawClearFaces(items, camera) {
		const gl = this.#gl;
		gl.activeTexture(gl.TEXTURE0 + FACES_UNIT);
		this.#startBlocks(items, camera, 1);
		for (const { piece, amount, isHidden } of items) {
			if (!piece.clear || isHidden) continue;
			const at = this.#showBiomes(piece, camera);
			gl.uniform1f(at.amount, amount);
			this.#drawAll(piece, piece.clear, at, camera);
		}
	}

	#drawAll(piece, list, at, camera) {
		this.#take(piece, list, at, camera);
		drawFaces(this.#gl, at.first, 0, list.count);
		this.faces += list.count;
	}

	/** Makes the faces of a piece those that are drawn next. */
	#take(piece, { texture }, at, camera) {
		const { eye } = camera, gl = this.#gl, width = widthOf(piece.level);
		gl.uniform3f(at.at, camera.westOf(piece.x * width, width), -eye[1], piece.z * width - eye[2]);
		gl.bindTexture(gl.TEXTURE_2D, texture);
	}

	/** Draws only some squares of a rough piece, with the walls around them. `squares` says for each how far down those go, or NOT_DRAWN. */
	#drawSquares(piece, squares, at, camera) {
		const gl = this.#gl;
		this.#take(piece, piece.solid, at, camera);
		for (let i = 0; i < squares.length; i++) {
			if (squares[i] === NOT_DRAWN) continue;
			const from = i;
			while (squares[i + 1] === squares[from]) i++;
			gl.uniform1f(at.foot, squares[from]);
			for (const starts of piece.starts) {
				const count = starts[i + 1] - starts[from];
				drawFaces(gl, at.first, starts[from], count);
				this.faces += count;
			}
		}
		gl.uniform1f(at.foot, 0);
	}

	/** Leaves out the sides that face away from the eye, and draws the rest in as few calls as possible. */
	#drawSides(piece, count, sides, at, camera) {
		const { eye, ball } = camera, gl = this.#gl, width = widthOf(piece.level), cell = width / 64;
		const x = camera.westOf(piece.x * width, width), z = piece.z * width - eye[2], bottom = piece.lowest * cell - eye[1];
		const canBeSeen = ball ? ball.sidesOf(x, bottom, z, width, piece.height * cell)
			: [x + width > 0, x < 0, bottom + piece.height * cell > 0, bottom < 0, z + width > 0, z < 0];
		canBeSeen[6] = true;
		gl.uniform3f(at.at, x, -eye[1], z);
		gl.bindTexture(gl.TEXTURE_2D, piece.solid.texture);
		let from = 0, faces = 0, next = piece.first;
		const flush = () => {
			if (faces) drawFaces(gl, at.first, from, faces);
			this.faces += faces;
			faces = 0;
		};
		for (let i = 0; i < count; i++) {
			if (canBeSeen[i % sides]) {
				if (!faces) from = next;
				faces += piece.parts[i];
			} else {
				flush();
			}
			next += piece.parts[i];
		}
		flush();
	}
}
