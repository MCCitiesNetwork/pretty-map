/**
 * Gives the memory of large arrays back at once. They are empty afterwards. Browsers let go of an array only when they
 * tidy up, and with hundreds of pieces that is hundreds of megabytes too late. Older browsers still wait for that.
 */
export function free(...arrays) {
	for (const array of arrays) (array.buffer ?? array).transfer?.(0);
}
