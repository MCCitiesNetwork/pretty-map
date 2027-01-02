// Lets somebody else than the hands move the camera from frame to frame, such as a player who is followed. It ends as soon
// as somebody moves the map.
let leader = null;

export const lead = {
	/** Called when somebody else, or nobody, leads. */
	listeners: [],

	get isTaken() {
		return leader !== null;
	},

	/** @param next `move(camera, dt, now)` is called once for each frame, and `end()` when it is over */
	take(next) {
		if (leader !== next) leader?.end();
		leader = next;
		this.listeners.forEach(tell => tell());
	},

	stop() {
		if (!leader) return;
		const last = leader;
		leader = null;
		last.end();
		this.listeners.forEach(tell => tell());
	},

	move(camera, dt, now) {
		if (leader) leader.move(camera, dt, now);
		else camera.lookUp = null;
	},
};
