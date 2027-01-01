// What the map wears on top from afar: pictures with a colour for every 2 x 2 blocks, and coarser ones for coarser pieces.
// Pieces of level 2 and 3 share the finest of them. From above, level 2 wears what is in the files of level 1 where that
// can be seen: the colour of every single block.
import { giveBack } from './aside.js';
import { discard, uploadSkin } from './graphics.js';
import { LAST_CELLS, nameOf, PICTURES, SIZE_OF_PIECE, widthOf } from './levels.js';
import { touch } from './redraw.js';

/** So many are on their way at the same time, and so many are only loaded ahead. */
const AT_ONCE = 8, AHEAD = 12;
/** 256 x 256 colours of two bytes, and smaller copies. */
const BYTES = 175_000;
/** So many are kept on the graphics chip. Beyond that, those go that were not in the picture for some frames. */
const KEPT = matchMedia('(pointer: coarse)').matches ? 120 : 360, FORGET_AFTER = 60;
const FADE_MS = 220;
/** From above, up to so many degrees, all there is to see are tops. */
const ABOVE = 30;
/** With fewer blocks than this for each pixel, one colour for 2 x 2 blocks looks coarse. */
const CLOSE = 1.6;
/** One that did not come is asked for again after so many milliseconds. */
const TRY_AGAIN = 5000;

export class Pictures {
	#gl;
	#city;
	#send;
	#all = new Map();
	/** Counts the worlds: what comes for an earlier one is thrown away. */
	#world = 0;
	/** Whoever asks to save data gets those that finer pieces need, and else plain colours. */
	#isSaving = !!navigator.connection?.saveData;
	/** Phones pay for what they load, and their pixels are too small to tell. */
	#isPhone = matchMedia('(pointer: coarse)').matches;
	/** Pictures that are on their way. */
	coming = 0;

	/** `send` hands a message to a worker. */
	constructor(gl, city, send) {
		this.#gl = gl;
		this.#city = city;
		this.#send = send;
	}

	/** Returns the picture of a piece, and sends for it when it is not here yet. Null when there is none. */
	of({ level, x, z }, frame) {
		return level > LAST_CELLS ? this.#get(PICTURES + level - LAST_CELLS - 1, x, z, frame) : this.#get(PICTURES, x >> 1, z >> 1, frame);
	}

	#get(fileLevel, fileX, fileZ, frame) {
		const name = nameOf(fileLevel, fileX, fileZ);
		let picture = this.#all.get(name);
		if (!picture) {
			if (!this.#city.hasFile(fileLevel, fileX, fileZ)) return null;
			picture = { name, place: [fileLevel, fileX, fileZ], state: 'none', waiting: [], shown: 0 };
			this.#all.set(name, picture);
			this.#ask(picture);
		} else if (picture.isOld && picture.state === 'here') {
			this.#ask(picture);
		}
		picture.used = frame;
		return picture;
	}

	#ask(picture) {
		const url = this.#city.address(...picture.place);
		picture.isOld = false;
		picture.state = 'coming';
		this.coming++;
		this.#send({ picture: `${this.#world} ${picture.name}`, url, base: this.#city.firstAddress(url),
			isInCells: picture.place[0] <= LAST_CELLS });
	}

	/** Gives the land from far away its pictures, the nearest first. `chosen` is what is in the picture. */
	wear(chosen, dt, frame, camera) {
		this.#wearFine(chosen, frame, camera);
		if (this.#isSaving) return;
		for (const { piece } of nearest(chosen)) {
			if (!piece.picture && isTooFar(piece, camera)) continue;
			if (!piece.picture && this.coming >= AT_ONCE) break;
			piece.picture = this.of(piece, frame);
			if (!piece.picture?.texture || piece.picture.shown === 1) continue;
			piece.picture.shown = Math.min(1, piece.picture.shown + dt / FADE_MS);
			touch();
		}
	}

	/** Whether pieces of level 2 wear the colour of every block. */
	isFine({ lean, blocksPerPixel }) {
		return lean < ABOVE && blocksPerPixel < CLOSE && !this.#isSaving && !this.#isPhone;
	}

	#wearFine(chosen, frame, camera) {
		const isWanted = this.isFine(camera);
		for (const { piece } of chosen) {
			if (piece.level !== LAST_CELLS) continue;
			if (piece.picture) piece.picture = this.of(piece, frame);
			// One that is here stays, so that nothing changes while the view begins to lean
			if (piece.fine?.texture || isWanted && this.coming < AT_ONCE) piece.fine = this.#get(LAST_CELLS - 1, piece.x, piece.z, frame);
		}
	}

	/** The same for what lies around the picture, once nothing in it is missing. */
	wearAhead(chosen, frame, camera) {
		if (this.#isSaving || this.coming) return;
		for (const { piece } of nearest(chosen).filter(({ piece }) => !piece.picture && !isTooFar(piece, camera)).slice(0, AHEAD)) piece.picture = this.of(piece, frame);
	}

	/** Takes one from a worker. Returns the meshes that waited for it: without it they would have no colours. */
	take({ picture: id, skin }) {
		const [world, name] = id.split(' '), picture = this.#all.get(name);
		if (+world !== this.#world || !picture) return [];
		this.coming--;
		if (skin) {
			discard(this.#gl, picture.texture);
			picture.texture = uploadSkin(this.#gl, skin);
			giveBack(skin);
		}
		picture.state = picture.texture ? 'here' : 'none';
		if (!skin) setTimeout(() => this.#tryAgain(picture), TRY_AGAIN);
		touch();
		return picture.waiting.splice(0);
	}

	#tryAgain(picture) {
		if (this.#all.get(picture.name) !== picture) return;
		if (picture.texture) picture.isOld = true;
		else this.#ask(picture);
		touch();
	}

	/** Somebody built something there. The old one stays until the new one is here. */
	renew(level, x, z) {
		const picture = this.#all.get(nameOf(level, x, z));
		if (picture) picture.isOld = true;
	}

	/** Lets go of what was not seen for a while. `held` are those that cannot be missed. */
	tidy(frame, held) {
		if (this.#all.size <= KEPT) return;
		const isHeld = new Set(held());
		for (const picture of this.#all.values()) {
			if (picture.state === 'here' && picture.used < frame - FORGET_AFTER && !isHeld.has(picture)) this.#drop(picture);
		}
	}

	/** Lets go of all others that are here. */
	keepOnly(held) {
		for (const picture of this.#all.values()) if (picture.state === 'here' && !held.has(picture)) this.#drop(picture);
	}

	#drop(picture) {
		discard(this.#gl, picture.texture);
		picture.texture = null;
		this.#all.delete(picture.name);
	}

	/** Lets go of everything, for another world. */
	clear() {
		for (const picture of this.#all.values()) this.#drop(picture);
		this.coming = 0;
		this.#world++;
	}

	get bytes() {
		return this.#all.size * BYTES;
	}
}

/** Whether its columns are smaller than a pixel, so that nobody would see a picture. All of a planet would need a thousand of them. */
const isTooFar = ({ level }, { blocksPerPixel }) => blocksPerPixel > widthOf(level) / SIZE_OF_PIECE;

const nearest = chosen => chosen.filter(({ piece, isRest }) => piece.level > LAST_CELLS && !isRest).sort((a, b) => a.distance - b.distance);
