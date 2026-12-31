// The names of the pictures that maps in item frames show, for props.js. maps.js loads only once there are any.

/** The name of what a map shows, out of the three numbers over which Prop.java spreads it. */
export function nameOfMap(first, numbers, at) {
	const middle = numbers[at + 6], hex = number => number.toString(16).padStart(8, '0');
	return hex(first * 8 + Math.floor(middle / 2 ** 15)) + hex(middle % 2 ** 15 * 2 ** 17 + numbers[at + 7]);
}
