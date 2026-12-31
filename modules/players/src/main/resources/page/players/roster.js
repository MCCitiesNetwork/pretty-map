// Who is on the map, and where. The server speaks once a second, or as seldom as its owner
// wants; in between, players glide to where they went.
import { parts } from '../parts.js';
import { wake } from '../redraw.js';

const TENTHS = 10;
/** So many milliseconds more than lie between two messages, so nobody stops and starts. */
const LATE = 100;
/** Further than this in a second is a teleport, not a walk. */
const TELEPORT = 80;

/** Somebody or something with a place, whose first three numbers are x, y and z in tenths of a block. */
class Glider {
	constructor(place) {
		this.#stand(place);
	}

	#stand(place) {
		this.place = place;
		this.from = this.to = blocks(place);
		this.since = -Infinity;
	}

	get turn() {
		return this.place[3];
	}

	goTo(place, now) {
		const from = this.at(now), to = blocks(place);
		if (Math.hypot(...to.map((v, i) => v - from[i])) > TELEPORT * seconds()) return this.#stand(place);
		Object.assign(this, { place, from, to, since: now });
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

class Player extends Glider {
	/** `face` is the key of a picture, empty when there is none, and undefined when the map shows no faces. */
	constructor([id, name, x, y, z, turn, doing, face]) {
		super([x, y, z, turn, doing]);
		Object.assign(this, { id, name, face });
	}

	get doing() {
		return this.place[4];
	}
}

/** What players ride, see rides.js. */
class Mount extends Glider {
	/** @param kind what it is, @param look the names of its pictures, the lowest first */
	constructor([id, kind, look, x, y, z, turn, tilt]) {
		super([x, y, z, turn, tilt]);
		Object.assign(this, { id, kind, look, riders: [] });
	}

	/** How many degrees it points up, towards where its x points. */
	get tilt() {
		return this.place[4];
	}
}

/** Between two messages. */
const seconds = () => roster.look.every ?? 1;
const glide = () => seconds() * 1000 + LATE;
const blocks = ([x, y, z]) => [x / TENTHS, y / TENTHS, z / TENTHS];

function moveSome(list, numbers, now) {
	for (let i = 0, place = 0; i < numbers.length; i += 6) list[place += numbers[i]]?.move(numbers.slice(i + 1, i + 6), now);
}

export const roster = {
	/** In the order of the server, whose messages count on it. */
	players: [],
	/** What some of them ride, also in the order of the server. */
	mounts: [],
	/** What the owner of the server wants to be other than usual: `people: false` for pins alone, `names: 'always'`, and `every` so many seconds. */
	look: {},
	/** Called after every message, with whether others than before are here, or look different. */
	listeners: [],

	find(id) {
		return this.players.find(player => player.id === id);
	},

	/**
	 * Takes everybody as [id, name, x, y, z, turn, doing, face], and what they ride as `setMounts` does. `doing` is one of DOING
	 * in poses.js.
	 */
	replace(list, look = {}, mounts = []) {
		this.look = look;
		const now = performance.now(), known = new Map(this.players.map(player => [player.id, player]));
		this.players = list.map(entry => {
			const player = known.get(entry[0]);
			if (player?.name !== entry[1]) return new Player(entry);
			player.goTo(entry.slice(2, 7), now);
			player.face = entry[7];
			return player;
		});
		this.setMounts(mounts, now);
		this.listeners.forEach(tell => tell(true));
	},

	/**
	 * Takes all mounts as [id, kind, look, x, y, z, turn, tilt] and then, for each rider, which of the players it is and in which
	 * seat. Those that are here already keep gliding.
	 */
	setMounts(list, now) {
		const known = new Map(this.mounts.map(mount => [mount.id, mount]));
		this.mounts = list.map(entry => {
			const old = known.get(entry[0]), isSame = old?.kind === entry[1], mount = isSame ? old : new Mount(entry);
			if (isSame) mount.goTo(entry.slice(3, 8), now);
			mount.look = entry[2];
			mount.riders = [];
			for (let i = 8; i < entry.length; i += 2) mount.riders.push({ player: this.players[entry[i]], seat: entry[i + 1] });
			return mount;
		});
	},

	/**
	 * Takes those who moved, one after the other: how much further down the list than the one before, and how much
	 * x, y, z, turn and doing are different now. Then all mounts when there are others than before, or the same numbers of those that
	 * moved, with the tilt instead of doing.
	 */
	move(numbers, mounts, mountsBy = []) {
		const now = performance.now();
		moveSome(this.players, numbers, now);
		if (mounts) this.setMounts(mounts, now);
		moveSome(this.mounts, mountsBy, now);
		this.listeners.forEach(tell => tell(false));
	},
};

parts.on('players', {
	hear({ all, movedBy, look, mounts, mountsBy }) {
		if (all) roster.replace(all, look, mounts);
		else roster.move(movedBy, mounts, mountsBy);
		wake();
	},
	forget: () => roster.replace([]),
});
