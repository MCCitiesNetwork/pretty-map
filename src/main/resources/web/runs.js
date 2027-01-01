// Reads the runs of equal cells that a piece of level 0 to 2 is made of. There are two ways to write them down: plain, and
// dense, which takes less room and is made of the plain one while the server has nothing to draw. Files of level 0 can also be
// guessed (guesses.js). docs/map-format.md describes all of them.
import { free } from './free.js';
import { isGuessed, readGuesses } from './guesses.js';

/** Cells along each side of a piece, with one more on each side: what the neighbouring pieces hold there. */
export const WIDE = 66;
export const COLUMNS = WIDE * WIDE;
export const AIR = 0;
/** Never seen from outside. */
export const HIDDEN = 65535;

/** Where a plain piece has its number of kinds, a dense one says that it is dense. */
const KINDS = 4, DENSE = 65535;
/** From here on a mark says only what its column is like. Below, also how much higher or lower it begins. */
const FAR = 250;
const WEST = 1, NORTH = 2, WAYS = 3;

const isDense = bytes => bytes.length > KINDS + 1 && (bytes[KINDS] | bytes[KINDS + 1] << 8) === DENSE;

/**
 * Returns the runs of all columns, each from the bottom up: how many each column has, and for each run its kind and its
 * length. `rest` is what comes after them. Pieces out of a guessed file are read already.
 */
export function readRuns(piece) {
	if (piece.counts) return piece;
	const lowest = piece[0] | piece[1] << 8, height = piece[2] | piece[3] << 8;
	const { end, ...runs } = isDense(piece) ? readDense(piece, height) : readPlain(piece, height);
	return { lowest, height, ...runs, rest: piece.subarray(end) };
}

/** Gives back what `readRuns` has made. */
export const freeRuns = ({ counts, kinds, lengths }) => free(counts, kinds, lengths);

function readPlain(bytes, height) {
	let at = KINDS + 2;
	// First the low bytes of all numbers, then the high bytes
	const numbers = count => {
		const out = new Uint16Array(count);
		for (let i = 0; i < count; i++) out[i] = bytes[at + i] | bytes[at + count + i] << 8;
		at += 2 * count;
		return out;
	};
	const table = numbers(bytes[KINDS] | bytes[KINDS + 1] << 8), counts = numbers(COLUMNS);
	let all = 0;
	for (let i = 0; i < COLUMNS; i++) all += counts[i];
	const written = numbers(all - COLUMNS), kinds = numbers(all), lengths = new Uint16Array(all);
	for (let column = 0, run = 0, next = 0; column < COLUMNS; column++) {
		// The last run fills what is left of the column
		let left = height;
		for (const last = run + counts[column] - 1; run < last; run++) left -= lengths[run] = written[next++];
		lengths[run++] = left;
	}
	for (let i = 0; i < all; i++) kinds[i] = table[kinds[i]];
	free(written);
	return { counts, kinds, lengths, end: at };
}

function readDense(bytes, height) {
	const size = bytes[6] | bytes[7] << 8, direct = size <= 256 ? size : 256 - Math.ceil((size - 256) / 255);
	let at = 8;
	const number = () => {
		let value = 0;
		for (let shift = 0; ; shift += 7) {
			const byte = bytes[at++];
			value |= (byte & 127) << shift;
			if (byte < 128) return value;
		}
	};
	// The table: which kinds of run there are
	const tableKinds = new Uint16Array(size), tableLengths = new Uint16Array(size);
	for (let i = 0, kind = 0; i < size; i++) tableKinds[i] = kind = i === direct ? number() : kind + number();
	for (let i = 0; i < size; i++) tableLengths[i] = number();

	// What each column is like, and where its hidden part ends
	const marks = bytes.subarray(at, at += COLUMNS), floors = new Uint16Array(COLUMNS);
	for (let i = 0; i < COLUMNS; i++) {
		const step = marks[i] < FAR ? marks[i] / WAYS | 0 : number(), beside = i - besideBy(marks[i], i);
		floors[i] = (beside < 0 ? 0 : floors[beside]) + (step >>> 1 ^ -(step & 1));
	}
	const used = number(), places = bytes.subarray(at, at += used);

	const counts = new Uint16Array(COLUMNS), firsts = new Uint32Array(COLUMNS), lasts = new Uint32Array(COLUMNS);
	let kinds = new Uint16Array(4 * COLUMNS + 2 * used), lengths = new Uint16Array(kinds.length), runs = 0;
	for (let i = 0, next = 0; i < COLUMNS; i++) {
		const start = runs, like = wayOf(marks[i]), other = i - (like === WEST ? 1 : WIDE);
		// With one more for what is hidden, and one for the air
		const most = runs + 2 + (like ? lasts[other] - firsts[other] : used - next);
		if (most > kinds.length) {
			kinds = longer(kinds, most);
			lengths = longer(lengths, most);
		}
		let left = height - floors[i];
		if (floors[i]) {
			kinds[runs] = HIDDEN;
			lengths[runs++] = floors[i];
		}
		firsts[i] = runs;
		if (like) {
			for (let run = firsts[other], end = lasts[other]; run < end; run++) {
				kinds[runs] = kinds[run];
				left -= lengths[runs++] = lengths[run];
			}
		} else {
			for (let isLast = 0; !isLast;) {
				let place = places[next++];
				if (place >= direct) place = direct + (place - direct << 8) + bytes[at++];
				isLast = tableLengths[place] & 1;
				kinds[runs] = tableKinds[place];
				left -= lengths[runs++] = tableLengths[place] >> 1;
			}
		}
		lasts[i] = runs;
		// Above there is only air
		if (left) lengths[runs++] = left;
		counts[i] = runs - start;
	}
	free(floors, firsts, lasts);
	return { counts, kinds: kinds.subarray(0, runs), lengths: lengths.subarray(0, runs), end: at };
}

const wayOf = mark => mark < FAR ? mark % WAYS : mark - FAR;

/** How far before a column that one lies whose floor it counts from. */
function besideBy(mark, column) {
	const way = wayOf(mark);
	return way === NORTH || way !== WEST && column % WIDE === 0 ? WIDE : 1;
}

/** Runs of air rely on it that everything new is 0. */
function longer(numbers, least) {
	const out = new Uint16Array(Math.max(2 * numbers.length, least));
	out.set(numbers);
	return out;
}

const HEAD = 16;

/** The four pieces of a file, null where there is nothing. */
export function piecesOf(file) {
	if (isGuessed(file)) return readGuesses(file);
	const head = new DataView(file.buffer, file.byteOffset);
	let from = HEAD;
	return [0, 1, 2, 3].map(i => {
		const piece = file.subarray(from, from += head.getInt32(i * 4, true));
		return piece.length ? piece : null;
	});
}

/** Returns a file with all four pieces in the plain way. The differences between two versions count from there. */
export function widen(file) {
	const pieces = piecesOf(file).map(piece => !piece ? new Uint8Array(0) : piece.counts || isDense(piece) ? writePlain(piece) : piece);
	const out = new Uint8Array(pieces.reduce((size, piece) => size + piece.length, HEAD)), lengths = new DataView(out.buffer);
	pieces.reduce((at, piece, i) => {
		lengths.setInt32(i * 4, piece.length, true);
		out.set(piece, at);
		return at + piece.length;
	}, HEAD);
	return out;
}

function writePlain(piece) {
	const { lowest, height, counts, kinds, lengths, rest } = readRuns(piece), table = [], placeOf = new Map(), all = kinds.length;
	const places = kinds.map(kind => {
		if (!placeOf.has(kind)) placeOf.set(kind, table.push(kind) - 1);
		return placeOf.get(kind);
	});
	const written = new Uint16Array(all - COLUMNS);
	for (let column = 0, run = 0, next = 0; column < COLUMNS; column++, run++) {
		for (const last = run + counts[column] - 1; run < last; run++) written[next++] = lengths[run];
	}
	const lists = [table, counts, written, places];
	const out = new Uint8Array(lists.reduce((size, list) => size + 2 * list.length, KINDS + 2 + rest.length));
	new DataView(out.buffer).setUint16(0, lowest, true);
	new DataView(out.buffer).setUint16(2, height, true);
	new DataView(out.buffer).setUint16(KINDS, table.length, true);
	let at = KINDS + 2;
	for (const list of lists) {
		for (let i = 0; i < list.length; i++) {
			out[at + i] = list[i];
			out[at + list.length + i] = list[i] >> 8;
		}
		at += 2 * list.length;
	}
	out.set(rest, at);
	return out;
}
