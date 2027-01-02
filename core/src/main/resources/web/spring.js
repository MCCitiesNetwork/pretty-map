// Moves a value to where it should be: gently off, quickly there, and softly to rest, as if a spring pulled it.
const isCalm = matchMedia('(prefers-reduced-motion: reduce)');

/** How much of the way to go in this frame, for what starts at full speed. */
export const shareOf = (dt, pace) => isCalm.matches ? 1 : 1 - Math.exp(-dt / pace);

/**
 * It keeps its speed when the goal changes, so several steps become one movement. It takes the same time at any frame rate,
 * and does not swing.
 */
export class Spring {
	/** How much less is left with each millisecond, below 0. */
	#speed = 0;

	/** @param pace in milliseconds. After 4 times that, nine tenths of the way are done */
	constructor(pace) {
		this.pace = pace;
	}

	/** Takes how much is left of the way, and returns what is left after this frame. Less than `least` counts as nothing. */
	move(rest, dt, least) {
		const { pace } = this, time = dt / pace, fade = Math.exp(-time), push = this.#speed * pace + rest;
		const left = (rest + push * time) * fade;
		this.#speed = (this.#speed - push * time / pace) * fade;
		if (!isCalm.matches && (Math.abs(left) > least || Math.abs(this.#speed) * pace > least)) return left;
		this.stop();
		return 0;
	}

	stop() {
		this.#speed = 0;
	}
}
