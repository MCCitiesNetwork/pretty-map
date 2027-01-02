// Reads files of real blocks that the server has guessed: from the columns beside it, it works out what each block will most likely be, and the
// file only says whether that was right. Whoever reads makes the same guesses. Guesses.java writes them, and says more about how it works.
// quick-faces.js does the same in a fraction of the time. This is for where it cannot, and all three have to make the very same guesses.
const MARK = [76, 77, 71, 49], SUM = 4, LENGTH = 8, PIECES = 12, ABOUT = 6, HEAD = PIECES + 4 * ABOUT;
/** Columns along each side of all four pieces together, of one of them, and of one without those that repeat what its neighbours hold. */
const WIDE = 130, PIECE = 66, OWN = PIECE - 2, COLUMNS = PIECE * PIECE;
const HIDDEN = 65535;

// Where the chances of each sort of question begin
const CHANCES = 1 << 17, ROWS_ALIKE = 3600, ROWS_ALIKE_TOO = 3700, GOES_ON = 4096, CELLS = 8192, KINDS = 65536;
const COUNT_BITS = 10, COUNT = 1023, EVEN = 1 << 30, YES = (1 << 21) - 1, MOST_COUNTED = 1000;
const LEAST_CHANCE = 24, MOST_CHANCE = 32743, LEAST_RANGE = 1 << 22;
const MEMORY = 1 << 16, MOST_GUESSES = 6, NEW_KIND = 255;
/** Only the columns of this row and of the one before are laid out. */
const SLOTS = 2 * WIDE + 8;

let moves;

export const isGuessed = file => file.length >= HEAD && MARK.every((letter, i) => file[i] === letter);

/** What the checksum of a file has to be, and what it counts. */
export const readSum = file => ({ sum: viewOf(file).getInt32(SUM, true), counted: file.subarray(LENGTH) });

const viewOf = file => new DataView(file.buffer, file.byteOffset, file.byteLength);

/** The packed blocks of a file, how many layers they have, and what is known of each piece. `down` is how far one begins above the lowest. */
export function readHead(file) {
	const view = viewOf(file), end = HEAD + view.getInt32(LENGTH, true);
	let from = end;
	const pieces = [0, 1, 2, 3].map(i => {
		const [lowest, height, more] = [0, 2, 4].map(at => view.getUint16(PIECES + i * ABOUT + at, true));
		return height ? { lowest, height, rest: file.subarray(from, from += more) } : null;
	});
	const all = pieces.filter(Boolean), lowest = Math.min(...all.map(piece => piece.lowest));
	for (const piece of all) piece.down = piece.lowest - lowest;
	return { packed: file.subarray(HEAD, end), height: Math.max(...all.map(piece => piece.down + piece.height)), pieces };
}

/** The four pieces of a file as `readRuns` gives them, null where there is nothing. */
export function readGuesses(file) {
	const { packed, height, pieces } = readHead(file), columns = readColumns(packed, height);
	return pieces.map((piece, i) => piece && { ...piece, ...cut(columns, i, piece) });
}

/** Takes the runs of one piece out of the square of all four. */
function cut({ ids, starts, kinds, ends }, i, { down, height }) {
	const corner = (i >> 1) * OWN * WIDE + (i & 1) * OWN, top = down + height, counts = new Uint16Array(COLUMNS), outKinds = [], lengths = [];
	for (let column = 0; column < COLUMNS; column++) {
		let run = starts[ids[corner + (column / PIECE | 0) * WIDE + column % PIECE]];
		while (ends[run] <= down) run++;
		for (let y = down; y < top; run++) {
			const end = Math.min(ends[run], top);
			outKinds.push(kinds[run]);
			lengths.push(end - y);
			counts[column]++;
			y = end;
		}
	}
	return { counts, kinds: Uint16Array.from(outKinds), lengths: Uint16Array.from(lengths) };
}

const mix = (a, b) => {
	const mixed = Math.imul(a + 0x9e37 ^ Math.imul(b, 0x2f0b4c47), 0x9e3779b1);
	return mixed ^ mixed >>> 15;
};
const high = number => 31 - Math.clz32(number);

/** Which column each place of the square has, where the runs of each column begin, and of each run its kind and where it ends. */
function readColumns(packed, height) {
	moves ??= Int32Array.from({ length: COUNT + 1 }, (_, i) => 655_360 / (10 * Math.min(i, 40) + 16));
	const chances = new Int32Array(CHANCES).fill(EVEN), others = new Int32Array(CHANCES).fill(EVEN);
	let at = 0, range = EVEN - 1, code = 0;
	for (let i = 0; i < 4; i++) code = code << 8 | packed[at++];

	/** The answer to a question. Both places say something about how likely a yes is. */
	const ask = (place, other) => {
		const one = chances[place], two = others[other], chance = Math.min(MOST_CHANCE, Math.max(LEAST_CHANCE, (one >>> 17) + (two >>> 17)));
		const bound = Math.imul(range >>> 14, chance) >>> 1, isYes = code < bound;
		if (isYes) {
			range = bound;
		} else {
			code -= bound;
			range -= bound;
		}
		while (range < LEAST_RANGE) {
			range <<= 8;
			code = code << 8 | packed[at++];
		}
		const goal = isYes ? YES : 0;
		chances[place] = moved(one, goal);
		others[other] = moved(two, goal);
		return isYes;
	};

	const byAll = new Int32Array(MEMORY), byTwo = new Int32Array(MEMORY), layers = height + 2;
	const cells = new Uint16Array(SLOTS * layers), cellEnds = new Uint16Array(SLOTS * layers).fill(height, 0, layers);
	const ids = new Int32Array(WIDE * WIDE), likes = new Uint8Array(WIDE * WIDE), slots = [0], slotRows = new Int32Array(SLOTS).fill(-2);
	const starts = [0, 0], kinds = [], ends = [], metKinds = [];
	slotRows[0] = WIDE;

	const readKind = below => {
		const about = mix(below, 77);
		let node = 1;
		for (let bit = 0; bit < 8; bit++) node = node * 2 + ask(KINDS + (mix(about, node) >>> 3 & 65535), KINDS + node);
		if ((node & 255) < NEW_KIND) return metKinds[node & 255];
		let kind = 0;
		for (let bit = 15; bit >= 0; bit--) kind = kind * 2 + ask(CHANCES - 1, CHANCES - 1 - bit);
		if (metKinds.length < NEW_KIND && !metKinds.includes(kind)) metKinds.push(kind);
		return kind;
	};

	/** Reads the cells of a column from the bottom up. All numbers say where a column begins. */
	const readColumn = (west, north, northWest, northEast, own) => {
		cells[own - 1] = HIDDEN;
		cells[own + height] = 0;
		let below = HIDDEN, belowWest = HIDDEN, belowNorth = HIDDEN, luck = 3, since = 0;
		const note = to => {
			cellEnds.fill(to, own + since, own + to);
			kinds.push(below);
			ends.push(to);
			since = to;
		};
		for (let y = 0; y < height;) {
			const inWest = cells[west + y], inNorth = cells[north + y], inNorthWest = cells[northWest + y], inNorthEast = cells[northEast + y];
			const aboveWest = cells[west + y + 1], aboveNorth = cells[north + y + 1];
			if (inWest === below && inNorth === below && inNorthWest === below && inNorthEast === below && aboveWest === below && aboveNorth === below) {
				const end = Math.min(cellEnds[west + y], cellEnds[north + y], cellEnds[northWest + y], cellEnds[northEast + y]);
				if (ask(GOES_ON + high(end - y) * 4 + luck, GOES_ON + (mix(below, cells[west + end]) & 4095))) {
					cells.fill(below, own + y, own + end);
					y = end;
					luck = Math.min(3, luck + 1);
					belowWest = belowNorth = below;
					continue;
				}
			}
			const two = mix(mix(inWest, inNorth), below), atTwo = two >>> 4 & MEMORY - 1;
			const atAll = mix(two, mix(mix(aboveWest, aboveNorth), mix(inNorthWest, inNorthEast))) >>> 4 & MEMORY - 1;
			const known = byAll[atAll], alsoKnown = byTwo[atTwo], sure = Math.min(3, known & 7);
			const isTurned = inWest !== inNorth && (inNorth === inNorthEast || belowNorth === below) && belowWest !== below;
			const likely = isTurned ? inNorth : inWest, guess = known & 7 ? known >>> 3 : alsoKnown & 7 ? alsoKnown >>> 3 : likely;
			const about = CELLS + ((sure * 4 + Math.min(3, alsoKnown & 7)) * 32 + ((guess === inWest) | (guess === inNorth) << 1 | (guess === below) << 2) * 4 + luck) * 8;
			let cell = -1;
			if (ask(about, CELLS + (mix(mix(guess, below), sure) >>> 3 & 32767))) {
				cell = guess;
				luck = Math.min(3, luck + 1);
			} else {
				luck = 0;
				const tried = [guess];
				for (const next of [alsoKnown & 7 ? alsoKnown >>> 3 : guess, likely, isTurned ? inWest : inNorth, below, aboveWest, aboveNorth, inNorthWest, inNorthEast]) {
					if (tried.includes(next)) continue;
					if (ask(about + tried.length, CELLS + (mix(mix(next, below), tried.length * 8 + sure) >>> 3 & 32767))) {
						cell = next;
						break;
					}
					if (tried.push(next) === MOST_GUESSES) break;
				}
				if (cell < 0) cell = readKind(below);
			}
			cells[own + y] = cell;
			if (cell !== below && y > since) note(y);
			learn(byAll, atAll, cell);
			learn(byTwo, atTwo, cell);
			below = cell;
			belowWest = inWest;
			belowNorth = inNorth;
			y++;
		}
		note(height);
		starts.push(ends.length);
	};

	/** Which of its neighbours a column is like: 1 is west, 2 north, 3 north-east and 4 north-west, or 0. */
	const likeOf = (x, z, place, [west, north, northEast, northWest]) => {
		const like = (dx, dz) => x + dx >= 0 && x + dx < WIDE && z + dz >= 0 ? likes[place + dz * WIDE + dx] : 0, likeWest = like(-1, 0), likeNorth = like(0, -1);
		const pattern = (west === north) | (west === northWest) << 1 | (north === northWest) << 2 | (north === northEast) << 3;
		const about = (pattern * 25 + likeWest * 5 + likeNorth) * 4, more = ((((like(1, -1) * 5 + like(-2, 0)) * 5 + like(0, -2)) * 5 + likeWest) * 5 + likeNorth) * 4;
		const others = [0, west, north, northEast, northWest], tried = [0];
		for (const way of north === northWest && west !== northWest ? [2, 1, 3, 4] : [1, 2, 3, 4]) {
			if (tried.includes(others[way])) continue;
			if (ask(about + tried.length - 1, more + tried.length - 1)) return way;
			tried.push(others[way]);
		}
		return 0;
	};

	for (let z = 0, slot = 0; z < WIDE; z++) {
		for (let x = 0, place = z * WIDE; x < WIDE; x++, place++) {
			const west = x ? ids[place - 1] : 0, north = z ? ids[place - WIDE] : 0;
			const northWest = x && z ? ids[place - WIDE - 1] : 0, northEast = z && x < WIDE - 1 ? ids[place - WIDE + 1] : 0;
			if (west && west === north && north === northWest && north === northEast) {
				const last = z * WIDE - 1;
				let to = place - WIDE + 1;
				while (to < last && ids[to + 1] === north) to++;
				const many = to + WIDE - place + (to === last ? 1 : 0);
				if (many > 1 && ask(ROWS_ALIKE + high(many), ROWS_ALIKE_TOO + (z > 1 && likes[place - WIDE] === 1 ? 2 : 0) + (likes[place - 1] === 1 ? 1 : 0))) {
					ids.fill(north, place, place + many);
					likes.fill(1, place, place + many);
					slotRows[slots[north]] = z;
					x += many - 1;
					place += many - 1;
					continue;
				}
			}
			const way = likeOf(x, z, place, [west, north, northEast, northWest]);
			likes[place] = way;
			if (way) {
				ids[place] = [0, west, north, northEast, northWest][way];
				slotRows[slots[ids[place]]] = z;
				continue;
			}
			do slot = slot + 1 === SLOTS ? 1 : slot + 1; while (slotRows[slot] >= z - 1);
			slotRows[slot] = z;
			ids[place] = slots.push(slot) - 1;
			readColumn(slots[west] * layers + 1, slots[north] * layers + 1, slots[northWest] * layers + 1, slots[northEast] * layers + 1, slot * layers + 1);
		}
	}
	return { ids, starts, kinds, ends };
}

function moved(chance, goal) {
	const count = chance & COUNT;
	return chance + (Math.imul(goal - (chance >>> COUNT_BITS) >> 6, moves[count]) >> COUNT_BITS << COUNT_BITS) + (count < MOST_COUNTED ? 1 : 0);
}

/** Remembers what came after the same neighbours, and in the lowest three bits how sure that is. */
function learn(memory, place, cell) {
	const known = memory[place], sure = known & 7;
	if (known >>> 3 === cell && sure) memory[place] = sure < 7 ? known + 1 : known;
	else memory[place] = sure > 1 ? known & ~7 | sure >> 1 : cell << 3 | 1;
}
