// Who is on the map, and where. The server speaks once a second, or as seldom as its owner
// wants; in between, players glide to where they went.
import { parts } from '../parts.js';
import { wake } from '../redraw.js';

const TENTHS = 10;
/** So many milliseconds more than lie between two messages, so nobody stops and starts. */
const LATE = 100;
/** Further than this in a second is a teleport, not a walk. */
const TELEPORT = 80;

class Player {
	/** `face` is the key of a picture, empty when there is none, and undefined when the map shows no faces. */
	constructor([id, name, x, y, z, turn, doing, face]) {
		Object.assign(this, { id, name, face });
		this.#stand([x, y, z, turn, doing]);
	}

	#stand(place) {
		this.place = place;
		this.from = this.to = blocks(place);
		[, , , this.turn, this.doing] = place;
		this.since = -Infinity;
	}

	goTo(place, now) {
		const from = this.at(now), to = blocks(place);
		if (Math.hypot(...to.map((v, i) => v - from[i])) > TELEPORT * seconds()) return this.#stand(place);
		Object.assign(this, { place, from, to, turn: place[3], doing: place[4], since: now });
	}

	/** `change` is how much each number of its place is different now. */
	move(change, now) {
		this.goTo(this.place.map((number, i) => number + change[i]), now);
	}

	at(now) {
		if (!this.isGliding(now)) return this.to;
		// The time of a frame may lie a little before the message that came just ahead of it
		const share = Math.max(0, now - this.since) / glide();
		return this.to.map((v, i) => this.from[i] + (v - this.from[i]) * share);
	}

	isGliding(now) {
		return now - this.since < glide();
	}
}

/** Between two messages. */
const seconds = () => roster.look.every ?? 1;
const glide = () => seconds() * 1000 + LATE;
const blocks = ([x, y, z]) => [x / TENTHS, y / TENTHS, z / TENTHS];

export const roster = {
	/** In the order of the server, whose messages count on it. */
	players: [],
	/** What the owner of the server wants to be other than usual: `people: false` for pins alone, `names: 'always'`, and `every` so many seconds. */
	look: {},
	/** Called after every message, with whether others than before are here, or look different. */
	listeners: [],

	find(id) {
		return this.players.find(player => player.id === id);
	},

	/** Takes everybody as [id, name, x, y, z, turn, doing, face]. `doing` is one of DOING in poses.js. */
	replace(list, look = {}) {
		this.look = look;
		const now = performance.now(), known = new Map(this.players.map(player => [player.id, player]));
		this.players = list.map(entry => {
			const player = known.get(entry[0]);
			if (player?.name !== entry[1]) return new Player(entry);
			player.goTo(entry.slice(2, 7), now);
			player.face = entry[7];
			return player;
		});
		this.listeners.forEach(tell => tell(true));
	},

	/**
	 * Takes those who moved, one after the other: how much further down the list than the one before, and how much
	 * x, y, z, turn and doing are different now.
	 */
	move(numbers) {
		const now = performance.now();
		for (let i = 0, place = 0; i < numbers.length; i += 6) this.players[place += numbers[i]]?.move(numbers.slice(i + 1, i + 6), now);
		this.listeners.forEach(tell => tell(false));
	},
};

parts.on('players', {
	hear({ all, movedBy, look }) {
		if (all) roster.replace(all, look);
		else roster.move(movedBy);
		wake();
	},
	forget: () => roster.replace([]),
});
