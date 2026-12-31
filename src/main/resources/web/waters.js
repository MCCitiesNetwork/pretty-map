// Knows the colours of the water that is in the picture, so that rough water can be told from everything else by its colour.

/** So much of the colour of its biome deep water has, and so much of the sky shallow water has on top. CoarseCells has the same, but for the light of the day. */
const DEEP = .65, SKY = [.130, .141, .2];
/** Along that way colours may differ more than across it. shaders.js knows these numbers too. */
export const SQUASH = .67, ALONG = SKY.map(part => part / Math.hypot(...SKY));
/** Water with less colour than this looks like stone, which must keep its shade. */
const LEAST_COLOUR = 76;
const USUAL = [63, 118, 228];

export class Waters {
	/** The last four. */
	#met = [USUAL, USUAL, USUAL, USUAL];
	/** Gives the square of how far a colour is from each of them, but for the square of the colour itself. */
	matrix = this.#sum();

	meet(water) {
		if (Math.max(...water) - Math.min(...water) < LEAST_COLOUR || this.#met.some(one => one.every((c, i) => c === water[i]))) return;
		this.#met = [...this.#met.slice(1), water];
		this.matrix = this.#sum();
	}

	#sum() {
		const middles = this.#met.map(water => squashed(water.map((c, i) => DEEP * c / 255 + SKY[i] / 2)));
		return new Float32Array([0, 1, 2].flatMap(i => middles.map(middle => -2 * middle[i]))
			.concat(middles.map(middle => dot(middle, middle))));
	}
}

const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];

const squashed = colour => colour.map((c, i) => c - SQUASH * dot(colour, ALONG) * ALONG[i]);
