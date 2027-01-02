// Keeps the camera on a player, until somebody moves the map or the player is gone.
import { lead } from '../lead.js';
import { touch, wake } from '../redraw.js';
import { Flight, travel } from '../travel.js';
import { roster } from './roster.js';

/** Farther away than FAR a player is only a face on a pin, so the camera comes as close as NEAR. */
const FAR = 260, NEAR = 170;
/** The camera is twice as many milliseconds behind, which rounds off the corners players make. */
const PACE = 125;

const flight = new Flight(PACE);
let distance = null, lastDistance;

export const follow = {
	/** The id of the player, or null. */
	id: null,
	/** Called when somebody else, or nobody, is followed. */
	listeners: [],

	start(id) {
		// From one player to the next it only takes a turn
		if (this.id === null) flight.stop();
		distance = undefined;
		travel.stop();
		change(id);
		lead.take(leader);
	},

	stop() {
		if (this.id !== null) lead.stop();
	},
};

const leader = {
	move(camera, dt, now) {
		const player = roster.find(follow.id);
		if (!player) return follow.stop();
		const [east, y, south] = player.at(now), [x, z] = camera.within(east, south);
		camera.lookUp = y;
		comeNear(camera, dt);
		if (x === camera.x && z === camera.z) return;
		flight.moveTo(camera, x, z, dt);
		touch();
	},

	end: () => change(null),
};

function change(id) {
	follow.id = id;
	follow.listeners.forEach(tell => tell());
}

/** Only at the start, and only until somebody zooms. */
function comeNear(camera, dt) {
	if (distance === undefined) distance = camera.d > FAR ? NEAR : null;
	else if (camera.d !== lastDistance) distance = null;
	if (distance === null) return;
	if (flight.zoomTo(camera, distance, dt)) distance = null;
	lastDistance = camera.d;
	touch();
}

// Who is gone is let go at once, not with the next frame: a hidden page has none
roster.listeners.push(() => {
	if (follow.id === null) return;
	if (roster.find(follow.id)) wake();
	else follow.stop();
});
