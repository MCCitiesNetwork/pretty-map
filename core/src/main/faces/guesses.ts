// Reads a file that Guesser.java has written, as web/guesses.js does, but in half the time or less. Guesses.java says how it works, and all
// three have to make the very same guesses: change them together. It works in the memory that faces.ts uses for a piece afterwards.
import { fits, runs } from './faces';

const WIDE: i32 = 130, PLACES: i32 = WIDE * WIDE, PIECE: i32 = 66, OWN: i32 = PIECE - 2, HIDDEN: i32 = 65535;

const CHANCES: i32 = 1 << 17, ROWS_ALIKE: i32 = 3600, ROWS_ALIKE_TOO: i32 = 3700, GOES_ON: i32 = 4096, CELLS: i32 = 8192, KINDS: i32 = 65536;
const COUNT_BITS: i32 = 10, COUNT: i32 = 1023, EVEN: i32 = 1 << 30, YES: i32 = (1 << 21) - 1, MOST_COUNTED: i32 = 1000;
const LEAST_CHANCE: i32 = 24, MOST_CHANCE: i32 = 32743, LEAST_RANGE: i32 = 1 << 22;
const MEMORY: i32 = 1 << 16, MOST_GUESSES: i32 = 6, NEW_KIND: i32 = 255;
/** Only the columns of this row and of the one before are laid out. */
const SLOTS: i32 = 2 * WIDE + 8;

const moves: usize = memory.data(1024 * 4, 16), slotRows: usize = memory.data(SLOTS * 4, 16), metKinds: usize = memory.data(NEW_KIND * 2, 16);
let isReady = false, met: i32 = 0;

// Where everything lies: the chances, what was learned, which column each place has and what it is like, then the slot and the runs of each column
let chances: usize = 0, others: usize = 0, byAll: usize = 0, byTwo: usize = 0, ids: usize = 0, likes: usize = 0, slots: usize = 0, starts: usize = 0;
let cells: usize = 0, ends: usize = 0, list: usize = 0, free: usize = 0, height: i32 = 0;
let at: usize = 0, range: i32 = 0, code: i32 = 0;

// @ts-ignore: decorator
@inline function word(from: usize, i: i32): i32 { return load<i32>(from + (<usize>i << 2)); }
// @ts-ignore: decorator
@inline function setWord(from: usize, i: i32, value: i32): void { store<i32>(from + (<usize>i << 2), value); }
// @ts-ignore: decorator
@inline function half(from: usize, i: i32): i32 { return load<u16>(from + (<usize>i << 1)); }
// @ts-ignore: decorator
@inline function setHalf(from: usize, i: i32, value: i32): void { store<u16>(from + (<usize>i << 1), <u16>value); }
// @ts-ignore: decorator
@inline function likeAt(place: i32): i32 { return load<u8>(likes + place); }
// @ts-ignore: decorator
@inline function least(a: i32, b: i32): i32 { return a < b ? a : b; }
// @ts-ignore: decorator
@inline function high(number: i32): i32 { return 31 - clz(number); }
// @ts-ignore: decorator
@inline function mix(a: i32, b: i32): i32 {
	const mixed = (a + 0x9e37 ^ b * 0x2f0b4c47) * <i32>0x9e3779b1;
	return mixed ^ mixed >>> 15;
}
// @ts-ignore: decorator
@inline function moved(chance: i32, goal: i32): i32 {
	const count = chance & COUNT;
	return chance + ((goal - (chance >>> COUNT_BITS) >> 6) * word(moves, count) >> COUNT_BITS << COUNT_BITS) + (count < MOST_COUNTED ? 1 : 0);
}

/** Reads the answer to a question. */
// @ts-ignore: decorator
@inline function ask(place: i32, other: i32): bool {
	const one = word(chances, place), two = word(others, other);
	let chance = (one >>> 17) + (two >>> 17);
	chance = chance < LEAST_CHANCE ? LEAST_CHANCE : chance > MOST_CHANCE ? MOST_CHANCE : chance;
	const bound = (range >>> 14) * chance >>> 1, isYes = code < bound;
	if (isYes) {
		range = bound;
	} else {
		code -= bound;
		range -= bound;
	}
	while (range < LEAST_RANGE) {
		range <<= 8;
		code = code << 8 | load<u8>(at++);
	}
	const goal = isYes ? YES : 0;
	setWord(chances, place, moved(one, goal));
	setWord(others, other, moved(two, goal));
	return isYes;
}

// @ts-ignore: decorator
@inline function learn(from: usize, cell: i32): void {
	const known = load<i32>(from), sure = known & 7;
	store<i32>(from, known >>> 3 == cell && sure ? (sure < 7 ? known + 1 : known) : sure > 1 ? known & ~7 | sure >> 1 : cell << 3 | 1);
}

/** Where the page has to put the packed bytes. 0 when there is no room. */
export function placeForGuesses(size: i32, layers: i32): usize {
	const all = <usize>SLOTS * (layers + 2) * 2;
	height = layers;
	chances = runs;
	others = chances + CHANCES * 4;
	byAll = others + CHANCES * 4;
	byTwo = byAll + MEMORY * 4;
	ids = byTwo + MEMORY * 4;
	slots = ids + PLACES * 4;
	starts = slots + (PLACES + 1) * 4;
	likes = starts + (PLACES + 2) * 4;
	cells = likes + PLACES + 15 & ~15;
	ends = cells + all;
	at = ends + all;
	// Behind the bytes, those that are read ahead
	list = at + size + 8 + 15 & ~15;
	return fits(list) ? at : 0;
}

/** Reads all columns. Returns false when there is no room. */
export function readGuesses(): bool {
	if (!isReady) for (let i = 0; i <= COUNT; i++) setWord(moves, i, 655360 / (10 * least(i, 40) + 16));
	isReady = true;
	for (let from = chances; from < byAll; from += 8) store<u64>(from, 0x4000000040000000);
	memory.fill(byAll, 0, MEMORY * 8);
	const layers = height + 2;
	memory.fill(cells, 0, layers * 2);
	for (let y = 0; y < layers; y++) setHalf(ends, y, height);
	for (let i = 0; i < SLOTS; i++) setWord(slotRows, i, -2);
	setWord(slotRows, 0, WIDE);
	setWord(slots, 0, 0);
	setWord(starts, 1, 0);
	met = 0;
	range = EVEN - 1;
	code = 0;
	for (let i = 0; i < 4; i++) code = code << 8 | load<u8>(at++);
	free = list;
	let made = 0, slot = 0;
	for (let z = 0; z < WIDE; z++) {
		for (let x = 0, place = z * WIDE; x < WIDE; x++, place++) {
			const west = x ? word(ids, place - 1) : 0, north = z ? word(ids, place - WIDE) : 0;
			const northWest = x && z ? word(ids, place - WIDE - 1) : 0, northEast = z && x < WIDE - 1 ? word(ids, place - WIDE + 1) : 0;
			if (west && west == north && north == northWest && north == northEast) {
				const last = z * WIDE - 1;
				let to = place - WIDE + 1;
				while (to < last && word(ids, to + 1) == north) to++;
				const many = to + WIDE - place + (to == last ? 1 : 0);
				if (many > 1 && ask(ROWS_ALIKE + high(many), ROWS_ALIKE_TOO + (z > 1 && likeAt(place - WIDE) == 1 ? 2 : 0) + (likeAt(place - 1) == 1 ? 1 : 0))) {
					for (let i = place; i < place + many; i++) setWord(ids, i, north);
					memory.fill(likes + place, 1, many);
					setWord(slotRows, word(slots, north), z);
					x += many - 1;
					place += many - 1;
					continue;
				}
			}
			const like = likeOf(x, z, place, west, north, northWest, northEast);
			store<u8>(likes + place, <u8>like);
			if (like) {
				const id = like == 1 ? west : like == 2 ? north : like == 3 ? northEast : northWest;
				setWord(ids, place, id);
				setWord(slotRows, word(slots, id), z);
				continue;
			}
			const id = ++made;
			setWord(ids, place, id);
			do slot = slot + 1 == SLOTS ? 1 : slot + 1; while (word(slotRows, slot) >= z - 1);
			setWord(slotRows, slot, z);
			setWord(slots, id, slot);
			if (!fits(free + (<usize>height << 2))) return false;
			readColumn(word(slots, west) * layers + 1, word(slots, north) * layers + 1, word(slots, northWest) * layers + 1, word(slots, northEast) * layers + 1,
				slot * layers + 1);
			setWord(starts, id + 1, <i32>(free - list >> 2));
		}
	}
	return true;
}

/** Which of its neighbours a column is like: 1 is west, 2 north, 3 north-east and 4 north-west, or 0. */
function likeOf(x: i32, z: i32, place: i32, west: i32, north: i32, northWest: i32, northEast: i32): i32 {
	const likeWest = x ? likeAt(place - 1) : 0, likeNorth = z ? likeAt(place - WIDE) : 0, likeNorthEast = z && x < WIDE - 1 ? likeAt(place - WIDE + 1) : 0;
	const likeFarWest = x > 1 ? likeAt(place - 2) : 0, likeFarNorth = z > 1 ? likeAt(place - 2 * WIDE) : 0;
	const pattern = (west == north ? 1 : 0) | (west == northWest ? 2 : 0) | (north == northWest ? 4 : 0) | (north == northEast ? 8 : 0);
	const isNorthFirst = north == northWest && west != northWest, first = isNorthFirst ? north : west, second = isNorthFirst ? west : north;
	let about = (pattern * 25 + likeWest * 5 + likeNorth) * 4, more = ((((likeNorthEast * 5 + likeFarWest) * 5 + likeFarNorth) * 5 + likeWest) * 5 + likeNorth) * 4;
	if (first) {
		if (ask(about, more)) return isNorthFirst ? 2 : 1;
		about++;
		more++;
	}
	if (second && second != first) {
		if (ask(about, more)) return isNorthFirst ? 1 : 2;
		about++;
		more++;
	}
	if (northEast && northEast != first && northEast != second) {
		if (ask(about, more)) return 3;
		about++;
		more++;
	}
	return northWest && northWest != first && northWest != second && northWest != northEast && ask(about, more) ? 4 : 0;
}

/** Notes a run of the column that is being read: where it ends, and its kind. */
// @ts-ignore: decorator
@inline function note(own: i32, from: i32, to: i32, kind: i32): void {
	for (let y = from; y < to; y++) setHalf(ends, own + y, to);
	store<u16>(free, <u16>to);
	store<u16>(free + 2, <u16>kind);
	free += 4;
}

/** Reads the cells of a column from the bottom up. All numbers say where a column begins. */
function readColumn(west: i32, north: i32, northWest: i32, northEast: i32, own: i32): void {
	setHalf(cells, own - 1, HIDDEN);
	let below = HIDDEN, belowWest = HIDDEN, belowNorth = HIDDEN, luck = 3, since = 0;
	for (let y = 0; y < height;) {
		const inWest = half(cells, west + y), inNorth = half(cells, north + y), inNorthWest = half(cells, northWest + y), inNorthEast = half(cells, northEast + y);
		const aboveWest = half(cells, west + y + 1), aboveNorth = half(cells, north + y + 1);
		if (inWest == below && inNorth == below && inNorthWest == below && inNorthEast == below && aboveWest == below && aboveNorth == below) {
			const end = least(least(half(ends, west + y), half(ends, north + y)), least(half(ends, northWest + y), half(ends, northEast + y)));
			if (ask(GOES_ON + high(end - y) * 4 + luck, GOES_ON + (mix(below, half(cells, west + end)) & 4095))) {
				while (y < end) setHalf(cells, own + y++, below);
				luck = least(3, luck + 1);
				belowWest = belowNorth = below;
				continue;
			}
		}
		const two = mix(mix(inWest, inNorth), below), all = mix(two, mix(mix(aboveWest, aboveNorth), mix(inNorthWest, inNorthEast)));
		const atAll = byAll + (<usize>(all >>> 4 & MEMORY - 1) << 2), atTwo = byTwo + (<usize>(two >>> 4 & MEMORY - 1) << 2);
		const known = load<i32>(atAll), alsoKnown = load<i32>(atTwo), sure = least(3, known & 7);
		const isTurned = inWest != inNorth && (inNorth == inNorthEast || belowNorth == below) && belowWest != below;
		const likely = isTurned ? inNorth : inWest, guess = known & 7 ? known >>> 3 : alsoKnown & 7 ? alsoKnown >>> 3 : likely;
		const about = CELLS + ((sure * 4 + least(3, alsoKnown & 7)) * 32 + ((guess == inWest ? 1 : 0) | (guess == inNorth ? 2 : 0) | (guess == below ? 4 : 0)) * 4 + luck) * 8;
		let cell = -1;
		if (ask(about, CELLS + (mix(mix(guess, below), sure) >>> 3 & 32767))) {
			cell = guess;
			luck = least(3, luck + 1);
		} else {
			luck = 0;
			let one = -1, other = -1, third = -1, fourth = -1;
			for (let i = 0, asked = 1; i < 8; i++) {
				let next: i32;
				switch (i) {
					case 0:
						if (!(alsoKnown & 7)) continue;
						next = alsoKnown >>> 3;
						break;
					case 1: next = likely; break;
					case 2: next = isTurned ? inWest : inNorth; break;
					case 3: next = below; break;
					case 4: next = aboveWest; break;
					case 5: next = aboveNorth; break;
					case 6: next = inNorthWest; break;
					default: next = inNorthEast;
				}
				if (next == guess || next == one || next == other || next == third || next == fourth) continue;
				if (ask(about + asked, CELLS + (mix(mix(next, below), asked * 8 + sure) >>> 3 & 32767))) {
					cell = next;
					break;
				}
				if (asked == 1) one = next;
				else if (asked == 2) other = next;
				else if (asked == 3) third = next;
				else fourth = next;
				if (++asked == MOST_GUESSES) break;
			}
			if (cell < 0) cell = readKind(below);
		}
		setHalf(cells, own + y, cell);
		if (cell != below) {
			if (y > since) note(own, since, y, below);
			since = y;
		}
		learn(atAll, cell);
		learn(atTwo, cell);
		below = cell;
		belowWest = inWest;
		belowNorth = inNorth;
		y++;
	}
	note(own, since, height, below);
	setHalf(cells, own + height, 0);
}

/** A kind that nobody guessed: its number, or all of it when it has none. */
function readKind(below: i32): i32 {
	const about = mix(below, 77);
	let node = 1;
	for (let bit = 0; bit < 8; bit++) node = node * 2 + <i32>ask(KINDS + (mix(about, node) >>> 3 & 65535), KINDS + node);
	if ((node & 255) < NEW_KIND) return half(metKinds, node & 255);
	let kind = 0;
	for (let bit = 15; bit >= 0; bit--) kind = kind * 2 + <i32>ask(CHANCES - 1, CHANCES - 1 - bit);
	if (met == NEW_KIND) return kind;
	for (let i = 0; i < met; i++) if (half(metKinds, i) == kind) return kind;
	setHalf(metKinds, met++, kind);
	return kind;
}

/** Where the lists of `cut` begin: how many runs each column has, then their kinds, then their lengths. */
export function cutAt(): usize { return free; }

/** Takes one of the four pieces out: which one, how far it begins above the lowest, and how many layers it has. Returns how many runs there are, or 0 without room. */
export function cut(piece: i32, down: i32, layers: i32): i32 {
	const corner = (piece >> 1) * OWN * WIDE + (piece & 1) * OWN, top = down + layers, columns = PIECE * PIECE;
	if (!fits(free + columns * 2)) return 0;
	let count = 0;
	for (let i = 0; i < columns; i++) {
		let run = list + (<usize>word(starts, word(ids, corner + i / PIECE * WIDE + i % PIECE)) << 2), many = 1;
		while (<i32>load<u16>(run) <= down) run += 4;
		for (; <i32>load<u16>(run) < top; run += 4) many++;
		setHalf(free, i, many);
		count += many;
	}
	let kinds = free + columns * 2, lengths = kinds + (<usize>count << 1);
	if (!fits(lengths + (<usize>count << 1))) return 0;
	for (let i = 0; i < columns; i++) {
		let run = list + (<usize>word(starts, word(ids, corner + i / PIECE * WIDE + i % PIECE)) << 2);
		while (<i32>load<u16>(run) <= down) run += 4;
		for (let y = down; y < top; run += 4) {
			const end = least(load<u16>(run), top);
			store<u16>(kinds, load<u16>(run + 2));
			store<u16>(lengths, <u16>(end - y));
			kinds += 2;
			lengths += 2;
			y = end;
		}
	}
	return count;
}
