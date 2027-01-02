// Which pictures of heads, banners and the like have a place on their sheet, and which are on their way. What the picture of the map no
// longer needs makes room.
import { touch } from './redraw.js';

/** So many come in one file. */
const AT_ONCE = 32;
const TRY_AGAIN = 5000, LONGEST = 300_000;

export class Slots {
	#most;
	#load;
	/** By name: { slot, used, isHere }, and `isNews` when it is on its way and was heard of meanwhile. */
	#here = new Map();
	#free = [];
	#wanted = new Set();
	/** Those that did not come: { times, until }. They are asked for alone, so that one of them cannot hold up others. */
	#failed = new Map();
	/** Those that the server has not got yet. It says when it has. */
	#absent = new Set();
	/** Is another number whenever one has come or gone. */
	version = 0;
	/** Files on their way. */
	coming = 0;
	/** Whether something had no room that is in the picture. */
	isShort = false;
	/** Whether all that was wanted last is here, on its way, or not there yet. Until something else is wanted, nobody has to ask again. */
	isSettled = false;

	/**
	 * @param most how many places there are
	 * @param load gets names, and promises { absent, show }: those that are not there yet, and a function that puts the other pictures on the sheet
	 */
	constructor(most, load) {
		this.#most = most;
		this.#load = load;
	}

	/** There is more room from now on. */
	grow(most) {
		this.#most = most;
		this.isShort = false;
	}

	/** The place of one that is here. */
	at(name) {
		const one = this.#here.get(name);
		return one?.isHere ? one.slot : undefined;
	}

	/** Says that one is needed. Those named first come first. */
	want(name, frame) {
		const one = this.#here.get(name);
		if (one) one.used = frame;
		else if (!this.#absent.has(name)) this.#wanted.add(name);
	}

	/** Some that were not there have come, or any may have when `names` is null. Returns whether one of them was wanted. */
	hear(names) {
		let isWanted = false;
		for (const name of names ?? [...this.#absent, ...this.#here.keys()]) {
			const one = this.#here.get(name);
			if (one && !one.isHere) one.isNews = true;
			if (this.#absent.delete(name)) isWanted = true;
		}
		if (isWanted) this.isSettled = false;
		return isWanted;
	}

	/** Sends for all that are wanted and have room. */
	send(frame, now = Date.now()) {
		this.isSettled = true;
		if (!this.#wanted.size) return;
		const names = [];
		for (const name of this.#wanted) {
			const failed = this.#failed.get(name);
			if (failed && failed.until > now) {
				this.isSettled = false;
				continue;
			}
			const slot = this.#takeSlot(frame);
			if (slot === undefined) {
				this.isShort = true;
				this.isSettled = false;
				break;
			}
			this.#here.set(name, { slot, used: frame, isHere: false });
			if (failed) this.#bring([name]);
			else names.push(name);
		}
		this.#wanted.clear();
		for (let i = 0; i < names.length; i += AT_ONCE) this.#bring(names.slice(i, i + AT_ONCE));
	}

	#takeSlot(frame) {
		if (this.#here.size < this.#most) return this.#free.pop() ?? this.#here.size;
		let oldest, last;
		this.#here.forEach((one, name) => {
			if (one.isHere && one.used < frame && !(oldest?.used <= one.used)) [last, oldest] = [name, one];
		});
		if (!oldest) return undefined;
		this.#here.delete(last);
		this.version++;
		return oldest.slot;
	}

	async #bring(names) {
		this.coming++;
		try {
			const { absent = [], show } = await this.#load(names);
			for (const name of names) {
				this.#here.get(name).isHere = true;
				this.#failed.delete(name);
			}
			for (const name of absent) {
				const { slot, isNews } = this.#here.get(name);
				if (isNews) this.isSettled = false;
				else this.#absent.add(name);
				this.#free.push(slot);
				this.#here.delete(name);
			}
			this.version++;
			show();
		} catch (error) {
			console.warn(error);
			this.isSettled = false;
			for (const name of names) {
				const times = (this.#failed.get(name)?.times ?? 0) + 1, wait = Math.min(TRY_AGAIN * 2 ** (times - 1), LONGEST);
				this.#free.push(this.#here.get(name).slot);
				this.#here.delete(name);
				this.#failed.set(name, { times, until: Date.now() + wait });
				setTimeout(touch, wait + 1);
			}
		}
		this.coming--;
		touch();
	}
}
