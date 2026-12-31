// Which skins of heads have a place on the sheet, and which are on their way. What the picture no longer needs makes room.
import { touch } from './redraw.js';

/** So many skins come in one file. */
const AT_ONCE = 32;
const TRY_AGAIN = 5000, LONGEST = 300_000;

export class Slots {
	#most;
	#load;
	/** By name: { slot, used, isHere }. */
	#skins = new Map();
	#free = [];
	#wanted = new Set();
	/** Those that did not come: { times, until }. They are asked for alone, so that one of them cannot hold up others. */
	#failed = new Map();
	/** Is another number whenever a skin has come or gone. */
	version = 0;
	/** Files on their way. */
	coming = 0;

	/**
	 * @param most how many places there are
	 * @param load gets names, and promises a function that puts their skins on the sheet
	 */
	constructor(most, load) {
		this.#most = most;
		this.#load = load;
	}

	/** The place of a skin that is here. */
	at(name) {
		const skin = this.#skins.get(name);
		return skin?.isHere ? skin.slot : undefined;
	}

	/** Says that a picture needs a skin. Those named first come first. */
	want(name, frame) {
		const skin = this.#skins.get(name);
		if (skin) skin.used = frame;
		else this.#wanted.add(name);
	}

	/** Sends for all that are wanted and have room. */
	send(frame, now = Date.now()) {
		if (!this.#wanted.size) return;
		const names = [];
		for (const name of this.#wanted) {
			const failed = this.#failed.get(name);
			if (failed && failed.until > now) continue;
			const slot = this.#takeSlot(frame);
			if (slot === undefined) break;
			this.#skins.set(name, { slot, used: frame, isHere: false });
			if (failed) this.#bring([name]);
			else names.push(name);
		}
		this.#wanted.clear();
		for (let i = 0; i < names.length; i += AT_ONCE) this.#bring(names.slice(i, i + AT_ONCE));
	}

	#takeSlot(frame) {
		if (this.#skins.size < this.#most) return this.#free.pop() ?? this.#skins.size;
		let oldest;
		for (const [name, skin] of this.#skins) {
			if (skin.isHere && skin.used < frame && !(oldest?.used <= skin.used)) oldest = { name, ...skin };
		}
		if (!oldest) return undefined;
		this.#skins.delete(oldest.name);
		this.version++;
		return oldest.slot;
	}

	async #bring(names) {
		this.coming++;
		try {
			const show = await this.#load(names);
			for (const name of names) {
				this.#skins.get(name).isHere = true;
				this.#failed.delete(name);
			}
			this.version++;
			show();
		} catch (error) {
			console.warn(error);
			for (const name of names) {
				const times = (this.#failed.get(name)?.times ?? 0) + 1, wait = Math.min(TRY_AGAIN * 2 ** (times - 1), LONGEST);
				this.#free.push(this.#skins.get(name).slot);
				this.#skins.delete(name);
				this.#failed.set(name, { times, until: Date.now() + wait });
				setTimeout(touch, wait + 1);
			}
		}
		this.coming--;
		touch();
	}
}
