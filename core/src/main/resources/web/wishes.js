// Fetches the files of the lamps for lamps.js and rooms.js: first what is in the picture, and then what lies beside it. Several
// that come soon after each other show in one picture, as each picture draws the whole city.
import { load } from './aside.js';
import { touch } from './redraw.js';

const TRY_AGAIN = 5000, TOGETHER = 200;

/** A wish is { name, version, place, isAhead }, and `place` has the name and the version of what lies there. */
export class Wishes {
	#folder;
	#atOnce;
	#write;
	#wanted = [];
	/** The places whose files are on their way. */
	#coming = new Set();
	/** How many of these are in the picture. */
	#urgent = 0;
	/** Until when not to ask again for files that did not come, by their names. */
	#notBefore = new Map();
	#timer = null;
	#isClosed = false;

	/** @param write puts the bytes of a file where its wish says */
	constructor(folder, atOnce, write) {
		this.#folder = folder;
		this.#atOnce = atOnce;
		this.#write = write;
	}

	/** From now on these are wanted, the first ones first, and none of the wishes before. */
	set(wanted) {
		this.#wanted = wanted;
		this.#next();
	}

	#next() {
		const now = performance.now();
		while (!this.#isClosed && this.#coming.size < this.#atOnce) {
			const at = this.#wanted.findIndex(({ name, place }) => !this.#coming.has(place) && !(this.#notBefore.get(name) > now));
			if (at < 0 || this.#wanted[at].isAhead && this.#urgent) return;
			const [wish] = this.#wanted.splice(at, 1);
			if (wish.place.name === wish.name && wish.place.version !== wish.version) this.#bring(wish);
		}
	}

	async #bring(wish) {
		const { name, version, place, isAhead } = wish;
		let isSeen = false;
		this.#coming.add(place);
		this.#urgent += !isAhead;
		try {
			const { bytes } = await load(new URL(`${this.#folder}${name}.gz?v=${version}`, location).href);
			// The camera may be elsewhere by now
			if (!this.#isClosed && place.name === name) {
				this.#write(wish, bytes);
				place.version = version;
				isSeen = !isAhead;
			}
		} catch (error) {
			console.warn(error);
			this.#notBefore.set(name, performance.now() + TRY_AGAIN);
			if (!this.#wanted.some(other => other.place === place)) this.#wanted.push(wish);
			setTimeout(() => this.#next(), TRY_AGAIN + 1);
		}
		this.#coming.delete(place);
		this.#urgent -= !isAhead;
		this.#next();
		if (isSeen && !this.#isClosed) this.#show();
	}

	#show() {
		if (this.#urgent) {
			this.#timer ??= setTimeout(() => this.#showNow(), TOGETHER);
		} else {
			this.#showNow();
		}
	}

	#showNow() {
		clearTimeout(this.#timer);
		this.#timer = null;
		touch();
	}

	close() {
		this.#isClosed = true;
		clearTimeout(this.#timer);
	}
}
