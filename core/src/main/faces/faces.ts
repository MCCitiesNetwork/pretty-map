// Finds the faces of a piece of real blocks, and joins those that are equal: the same as mesh-blocks.js, to the byte, in half the
// time. Change both together. make.js turns this and guesses.ts into web/quick-program.js, and web/quick-faces.js runs it.
//
// It is quicker for three reasons. It asks once for each side of a block which of its faces the next block hides, as bits of one
// number, and not about each face. It skips the inside of the sea in one step. And equal columns are laid out only once.

/** Which of the faces of `block` from `start` on, 32 at most, the block `next` hides on this side. One bit for each. */
@external("page", "look") declare function look(start: i32, block: i32, side: i32, next: i32): i32;
/** Whether nothing is seen of a block with only its own kind around it. */
@external("page", "hidesItself") declare function hidesItself(block: i32): i32;

const WIDE: i32 = 66, COLUMNS: i32 = WIDE * WIDE;
const HIDDEN: i32 = 65535, ROOM: i32 = 65534;
const WEST: i32 = 0, EAST: i32 = 1, DOWN: i32 = 2, UP: i32 = 3, NORTH: i32 = 4, SOUTH: i32 = 5;

// How a face lies in its block, as in block-shapes.js
const SIDE: i32 = 7, FLUSH: i32 = 8, COVERS: i32 = 16, CLEAR: i32 = 32, FLUID: i32 = 64, BELOW_MORE: i32 = 128;
// What a kind of block is like, as quick-faces.js writes it. From FLUID_KIND on it says which fluid, or 0
const OPAQUE: i32 = 1, WET: i32 = 2, JOINS_ITSELF: i32 = 4, THROWS_SHADE: i32 = 8, ROOF: i32 = 16, FLUID_KIND: i32 = 5;
// What a face looks like, as in mesh-blocks.js
const NO_SHADE: i32 = 255, LIGHT: i32 = 8, DEPTH: i32 = 11, IS_CLEAR: i32 = 14, OUTSIDE: i32 = 15;
const DEEPEST: i32 = 7, BLOCKS_PER_DEPTH: i32 = 3, LONGEST: i32 = 32;
/** The lists of faces: outside, its small parts, and rooms, for seven ways to face each, and then three that are clear. */
const FACINGS: i32 = 7, UNDER_WATER: i32 = 21, SURFACE: i32 = 22, OTHER_CLEAR: i32 = 23, LISTS: i32 = 24;

/** The columns with one more around them, and the highest cells with three more, as light comes from that far. */
const PADDED: i32 = WIDE + 2, SKY: i32 = WIDE + 6;
/** The highest water where a column has nothing at all. */
const NO_LAND: i32 = 32767;

const columns: usize = memory.data(PADDED * PADDED * 4, 16);
const tops: usize = memory.data(SKY * SKY * 2, 16), roofs: usize = memory.data(COLUMNS * 2, 16), waters: usize = memory.data(COLUMNS * 2, 16);
/** What lies on the six sides of a block. */
const beside: usize = memory.data(6 * 4, 16);
/** Answers of `look`: the side of a word, the next block, and the bits. A newer one takes the place of an older one. */
const ANSWERS: i32 = 1 << 15, ANSWER: i32 = 12;
const answers: usize = memory.data(ANSWERS * ANSWER, 16);
/** Answers of `hidesItself`, or UNKNOWN. */
const UNKNOWN: u8 = 2;
const selves: usize = memory.data(65536, 16);
/** For counting faces by quad. The counts are zero before and after. */
const counts: usize = memory.data(65536 * 4, 16), met: usize = memory.data(65536 * 4, 16);
/** How many faces each list has. */
const listCounts: usize = memory.data(LISTS * 4, 16), listEnds: usize = memory.data(LISTS * 4, 16);

// What is known about blocks. The faces of a kind are looked at 32 at a time: those are a word, and firstWord has the first of each kind
let kinds: i32 = 0, firstFace: usize = 0, quadInfo: usize = 0, faceQuads: usize = 0, flags: usize = 0, fluidHeight: usize = 0, facePlaces: usize = 0;
let firstWord: usize = 0, flushSides: usize = 0, fluidSides: usize = 0, wallsAlone: usize = 0, wallsBelowMore: usize = 0;

// The piece. Each different column is there once: its cells, for each where its run ends, and whether it is opaque. It has a hidden cell below
// and one of air on top, so that looking up and down needs no checks. The first one is empty and stands for all that is not there
export let runs: usize = 0;
let free: usize = 0, height: i32 = 0;
let cells: usize = 0, ends: usize = 0, opaque: usize = 0, marks: usize = 0;

// @ts-ignore: decorator
@inline function aligned(at: usize): usize { return at + 15 & ~15; }
// @ts-ignore: decorator
@inline function least(a: i32, b: i32): i32 { return a < b ? a : b; }
// @ts-ignore: decorator
@inline function word(list: usize, i: i32): i32 { return load<i32>(list + (<usize>i << 2)); }
// @ts-ignore: decorator
@inline function setWord(list: usize, i: i32, value: i32): void { store<i32>(list + (<usize>i << 2), value); }
// @ts-ignore: decorator
@inline function half(list: usize, i: i32): i32 { return load<u16>(list + (<usize>i << 1)); }
// @ts-ignore: decorator
@inline function setHalf(list: usize, i: i32, value: i32): void { store<u16>(list + (<usize>i << 1), <u16>value); }
// @ts-ignore: decorator
@inline function flagsOf(kind: i32): i32 { return load<u8>(flags + kind); }
// @ts-ignore: decorator
@inline function fluidOf(kind: i32): i32 { return flagsOf(kind) >> FLUID_KIND; }

/** How much memory a piece may take. Browsers never get any of it back, and there are up to four of these programs. */
const LIMIT: usize = 12 << 20;

/** Makes sure that there is memory up to here. Returns whether there is. */
function hasRoom(end: usize): bool {
	const have = <usize>memory.size() << 16;
	return end <= have || memory.grow(<i32>(end - have + 0xffff >> 16)) >= 0;
}

/** What is known about blocks has to fit, or there is no use in going on. */
function need(end: usize): void {
	if (!hasRoom(end)) unreachable();
}

/** Where the page has to put what it knows, one list right after the other in the order below. Then it calls `learn`. */
export function placeForTables(kindCount: i32, faceCount: i32, quadCount: i32): usize {
	kinds = kindCount;
	firstFace = aligned(__heap_base);
	quadInfo = firstFace + (<usize>kindCount + 1 << 2);
	faceQuads = quadInfo + (<usize>quadCount << 2);
	flags = faceQuads + (<usize>faceCount << 1);
	fluidHeight = flags + 65536;
	facePlaces = fluidHeight + 65536;
	firstWord = aligned(facePlaces + faceCount);
	need(firstWord);
	return firstFace;
}

export function learn(): void {
	need(firstWord + (<usize>kinds + 1 << 2));
	let words = 0;
	for (let kind = 0; kind < kinds; kind++) {
		setWord(firstWord, kind, words);
		words += word(firstFace, kind + 1) - word(firstFace, kind) + 31 >> 5;
	}
	setWord(firstWord, kinds, words);
	flushSides = firstWord + (<usize>kinds + 1 << 2);
	fluidSides = flushSides + <usize>words * 6 * 4;
	wallsAlone = fluidSides + <usize>words * 6 * 4;
	wallsBelowMore = wallsAlone + <usize>words * 4;
	runs = aligned(wallsBelowMore + <usize>words * 4);
	need(runs);
	memory.fill(flushSides, 0, runs - flushSides);
	for (let kind = 0; kind < kinds; kind++) {
		const start = word(firstFace, kind);
		for (let i = start; i < word(firstFace, kind + 1); i++) {
			const lies: i32 = load<u8>(facePlaces + i), side = lies & SIDE, at = word(firstWord, kind) + (i - start >> 5), bit = 1 << (i - start & 31);
			if (lies & FLUSH) setWord(flushSides, at * 6 + side, word(flushSides, at * 6 + side) | bit);
			if (!(lies & FLUID)) continue;
			setWord(fluidSides, at * 6 + side, word(fluidSides, at * 6 + side) | bit);
			if (side == UP || side == DOWN) continue;
			const walls = lies & BELOW_MORE ? wallsBelowMore : wallsAlone;
			setWord(walls, at, word(walls, at) | bit);
		}
	}
	memory.fill(answers, 0xff, ANSWERS * ANSWER);
	memory.fill(selves, UNKNOWN, 65536);
}

/** Where the page has to put the runs of a piece: how many each column has, then their kinds, then their lengths. 0 when it is too large. */
export function placeForRuns(count: i32): usize {
	free = aligned(runs + <usize>(COLUMNS + 2 * count) * 2);
	return fits(free) ? runs : 0;
}

// @ts-ignore: decorator
@inline export function fits(end: usize): bool { return end - runs <= LIMIT && hasRoom(end); }

/** Whether two columns have the same runs, which begin at these places. */
function isSame(one: i32, other: i32, count: i32, kindsOfRuns: usize, lengths: usize): bool {
	for (let i = 0; i < count; i++) {
		if (half(kindsOfRuns, one + i) != half(kindsOfRuns, other + i) || half(lengths, one + i) != half(lengths, other + i)) return false;
	}
	return true;
}

/** Lays out the different columns, and notes for each place which one is there and how high it reaches. Returns whether they fit. */
function layOut(count: i32): bool {
	const kindsOfRuns = runs + COLUMNS * 2, lengths = kindsOfRuns + (<usize>count << 1), high = height + 2;
	// For each place where its runs begin, and which column it has. Most are like the one to the west or the north
	const starts = free, own = starts + COLUMNS * 4;
	if (!fits(own + COLUMNS * 4)) return false;
	let made = 1;
	for (let i = 0, start = 0; i < COLUMNS; i++) {
		const many = half(runs, i);
		setWord(starts, i, start);
		let like = 0;
		if (i % WIDE && half(runs, i - 1) == many && isSame(word(starts, i - 1), start, many, kindsOfRuns, lengths)) like = word(own, i - 1);
		else if (i >= WIDE && half(runs, i - WIDE) == many && isSame(word(starts, i - WIDE), start, many, kindsOfRuns, lengths)) like = word(own, i - WIDE);
		setWord(own, i, like ? like : made++);
		start += many;
	}

	const all = <usize>made * high;
	cells = aligned(own + COLUMNS * 4);
	ends = cells + all * 2;
	opaque = ends + all * 2;
	marks = aligned(opaque + all);
	free = aligned(marks + <usize>COLUMNS * height * 2);
	if (!fits(free)) return false;
	memory.fill(opaque, 0, free - opaque);
	memory.fill(cells, 0, high * 2);
	for (let y = 0; y < high; y++) setHalf(ends, y, height);
	for (let i = 0; i < PADDED * PADDED; i++) setWord(columns, i, 1);

	for (let i = 0, next = 1; i < COLUMNS; i++) {
		const column = word(own, i) * high + 1, x = i % WIDE, z = i / WIDE;
		setWord(columns, (z + 1) * PADDED + x + 1, column);
		if (word(own, i) == next) {
			next++;
			setHalf(cells, column - 1, HIDDEN);
			store<u8>(opaque + <usize>column - 1, 1);
			let y = 0;
			for (let run = word(starts, i), last = run + half(runs, i); run < last; run++) {
				const kind = half(kindsOfRuns, run), end = y + half(lengths, run);
				if (flagsOf(kind) & OPAQUE) memory.fill(opaque + <usize>(column + y), 1, end - y);
				for (; y < end; y++) {
					setHalf(cells, column + y, kind);
					setHalf(ends, column + y, end);
				}
			}
			setHalf(cells, column + height, 0);
		}
		let top = -1, roof = -1, water = -1, any = -1;
		for (let run = word(starts, i), last = run + half(runs, i), y = 0; run < last; run++) {
			const kind = half(kindsOfRuns, run), about = flagsOf(kind);
			y += half(lengths, run);
			if (!kind) continue;
			any = y - 1;
			if (about & THROWS_SHADE) top = any;
			if (about & ROOF) roof = any;
			if (about & WET) water = any;
		}
		setHalf(tops, (z + 3) * SKY + x + 3, top);
		setHalf(roofs, i, roof);
		setHalf(waters, i, any < 0 ? NO_LAND : water);
	}
	// Past the edge the last column goes on
	for (let z = 0; z < SKY; z++) for (let x = 0; x < SKY; x++) {
		const inX = x < 3 ? 3 : least(x, WIDE + 2), inZ = z < 3 ? 3 : least(z, WIDE + 2);
		setHalf(tops, z * SKY + x, half(tops, inZ * SKY + inX));
	}
	return true;
}

// @ts-ignore: decorator
@inline function columnAt(x: i32, z: i32): i32 { return word(columns, (z + 1) * PADDED + x + 1); }
// @ts-ignore: decorator
@inline function cell(column: i32, y: i32): i32 { return half(cells, column + y); }
// @ts-ignore: decorator
@inline function endOf(column: i32, y: i32): i32 { return half(ends, column + y); }
// @ts-ignore: decorator
@inline function isFull(column: i32, y: i32): i32 { return load<u8>(opaque + <usize>(column + y)); }

function isOutside(x: i32, y: i32, z: i32): i32 {
	const column = columnAt(x, z), block = cell(column, y);
	if (!block || flagsOf(block) & WET) return 1;
	if (block >= ROOM || flagsOf(block) & OPAQUE) return 0;
	if (load<i16>(roofs + (<usize>(z * WIDE + x) << 1)) <= y) return 1;
	if (!cell(column, y - 1) || !cell(column, y + 1)) return 1;
	if (x > 0 && !cell(columnAt(x - 1, z), y) || x < WIDE - 1 && !cell(columnAt(x + 1, z), y)) return 1;
	return z > 0 && !cell(columnAt(x, z - 1), y) || z < WIDE - 1 && !cell(columnAt(x, z + 1), y) ? 1 : 0;
}

/** Whether a side of water or lava is hidden by the same fluid beside it: always, but for where one stands higher. */
// @ts-ignore: decorator
@inline function isHiddenByFluid(column: i32, other: i32, y: i32, isBelowMore: bool, fluid: i32): bool {
	const next = cell(other, y), above = flagsOf(cell(other, y + 1));
	if (fluidOf(next) != fluid) return false;
	if (above >> FLUID_KIND == fluid || above & OPAQUE) return true;
	return !isBelowMore && load<u8>(fluidHeight + cell(column, y)) <= load<u8>(fluidHeight + next);
}

function depthOf(column: i32, y: i32): i32 {
	if (flagsOf(cell(column, y + 1)) & WET) return 0;
	let deep = 1;
	while (deep < (DEEPEST + 1) * BLOCKS_PER_DEPTH && y - deep >= 0 && !isFull(column, y - deep)) deep++;
	return least(DEEPEST, deep / BLOCKS_PER_DEPTH);
}

/** As `Skyline.light` in mesh-parts.js, two cells to each side. */
// @ts-ignore: decorator
@inline function lightAt(x: i32, y: i32, z: i32): i32 {
	const at = tops + (<usize>((z + 3) * SKY + x + 3) << 1);
	return (load<i16>(at) < y ? 2 : 0) + (load<i16>(at - 4) < y ? 1 : 0) + (load<i16>(at + 4) < y ? 1 : 0)
		+ (load<i16>(at - 4 * SKY) < y ? 1 : 0) + (load<i16>(at + 4 * SKY) < y ? 1 : 0);
}

// How a quad is, in one number, as quick-faces.js writes it: the axis and the way of both edges, and so on
// @ts-ignore: decorator
@inline function alongAxis(info: i32): i32 { return info & 3; }
// @ts-ignore: decorator
@inline function alongWay(info: i32): i32 { return (info >> 2 & 3) - 1; }
// @ts-ignore: decorator
@inline function upAxis(info: i32): i32 { return info >> 4 & 3; }
// @ts-ignore: decorator
@inline function upWay(info: i32): i32 { return (info >> 6 & 3) - 1; }
const JOINS_ALONG: i32 = 1 << 8, JOINS_UP: i32 = 1 << 9, IS_SMALL: i32 = 10, FACING: i32 = 11, IS_SURFACE: i32 = 1 << 14;

/** As `ShadeBox.corners` in mesh-parts.js. */
function corners(x: i32, y: i32, z: i32, info: i32): i32 {
	const along = alongAxis(info), up = upAxis(info), way = alongWay(info), wayUp = upWay(info);
	const ax = along == 0 ? way : 0, ay = along == 1 ? way : 0, az = along == 2 ? way : 0;
	const ux = up == 0 ? wayUp : 0, uy = up == 1 ? wayUp : 0, uz = up == 2 ? wayUp : 0;
	const left = isFull(columnAt(x - ax, z - az), y - ay), right = isFull(columnAt(x + ax, z + az), y + ay);
	const below = isFull(columnAt(x - ux, z - uz), y - uy), above = isFull(columnAt(x + ux, z + uz), y + uy);
	return 3 - (left + below + (left & below ? 1 : isFull(columnAt(x - ax - ux, z - az - uz), y - ay - uy)))
		| 3 - (right + below + (right & below ? 1 : isFull(columnAt(x + ax - ux, z + az - uz), y + ay - uy))) << 2
		| 3 - (left + above + (left & above ? 1 : isFull(columnAt(x - ax + ux, z - az + uz), y - ay + uy))) << 4
		| 3 - (right + above + (right & above ? 1 : isFull(columnAt(x + ax + ux, z + az + uz), y + ay + uy))) << 6;
}

/** Which faces of a word the block `next` hides on this side, from memory if possible. */
// @ts-ignore: decorator
@inline function hiddenBy(at: i32, start: i32, block: i32, side: i32, next: i32): i32 {
	const pair = at * 6 + side, answer = answers + <usize>((pair * 40503 ^ next * 30011) & ANSWERS - 1) * ANSWER;
	if (load<i32>(answer) == pair && load<i32>(answer, 4) == next) return load<i32>(answer, 8);
	const hidden = look(start, block, side, next);
	store<i32>(answer, pair);
	store<i32>(answer, next, 4);
	store<i32>(answer, hidden, 8);
	return hidden;
}

/** Bytes for each face that was found: its quad, its cell and its look. And once they are sorted, without the quad. */
const FOUND: usize = 12, SORTED: usize = 8;
let found: usize = 0, quadsMet: i32 = 0;

/** Finds the faces that can be seen, and writes them from `found` on. Returns where they end, or 0 when they do not fit. */
function findFaces(): usize {
	let out = found;
	quadsMet = 0;
	for (let z = 1; z < WIDE - 1; z++) for (let x = 1; x < WIDE - 1; x++) {
		const column = columnAt(x, z), west = columnAt(x - 1, z), east = columnAt(x + 1, z), north = columnAt(x, z - 1), south = columnAt(x, z + 1);
		const bottom = (z * WIDE + x) * height;
		for (let y = 0; y < height;) {
			const block = cell(column, y), end = endOf(column, y);
			// Without a shape nothing is drawn: air, what is never seen, and kinds that came after the shapes
			if (!block || block >= kinds || word(firstFace, block) == word(firstFace, block + 1)) {
				y = end;
				continue;
			}
			const about = flagsOf(block), isWet = about & WET, fluid = about >> FLUID_KIND, from = word(firstFace, block), to = word(firstFace, block + 1);
			const first = y, last = end - 1;
			let canSkip: i32 = load<u8>(selves + block);
			if (canSkip == <i32>UNKNOWN) store<u8>(selves + block, <u8>(canSkip = hidesItself(block)));
			if (!fits(out + <usize>((end - y) * (to - from)) * FOUND)) return 0;
			for (; y < end; y++) {
				const atWest = cell(west, y), atEast = cell(east, y), atNorth = cell(north, y), atSouth = cell(south, y);
				if (canSkip && y > first && y < last && atWest == block && atEast == block && atNorth == block && atSouth == block) {
					// All five go on alike for a while. Fluids need more of the same above on each side
					const alike = least(least(last, least(endOf(west, y), endOf(east, y))), least(endOf(north, y), endOf(south, y))) - (fluid ? 1 : 0);
					if (alike > y) {
						y = alike - 1;
						continue;
					}
					if (!fluid || fluidOf(cell(west, y + 1)) == fluid && fluidOf(cell(east, y + 1)) == fluid
						&& fluidOf(cell(north, y + 1)) == fluid && fluidOf(cell(south, y + 1)) == fluid) continue;
				}
				const below = cell(column, y - 1), above = cell(column, y + 1);
				setWord(beside, WEST, atWest);
				setWord(beside, EAST, atEast);
				setWord(beside, DOWN, below);
				setWord(beside, UP, above);
				setWord(beside, NORTH, atNorth);
				setWord(beside, SOUTH, atSouth);
				const isBelowMore = fluid > 0 && fluidOf(above) == fluid;
				let hiddenFluid = 0, depth = 0, ownOutside = -1;
				if (fluid) {
					hiddenFluid = (isHiddenByFluid(column, west, y, isBelowMore, fluid) ? 1 << WEST : 0) | (isHiddenByFluid(column, east, y, isBelowMore, fluid) ? 1 << EAST : 0)
						| (isHiddenByFluid(column, north, y, isBelowMore, fluid) ? 1 << NORTH : 0) | (isHiddenByFluid(column, south, y, isBelowMore, fluid) ? 1 << SOUTH : 0)
						| (fluidOf(below) == fluid ? 1 << DOWN : 0) | (isBelowMore ? 1 << UP : 0);
					if (isWet) depth = depthOf(column, y);
				}
				for (let at = word(firstWord, block), start = from; start < to; at++, start += 32) {
					let hidden = fluid ? word(isBelowMore ? wallsAlone : wallsBelowMore, at) : 0;
					for (let side = 0; side < 6; side++) {
						const next = word(beside, side), flush = word(flushSides, at * 6 + side);
						if (!next) continue;
						if (hiddenFluid >> side & 1) hidden |= word(fluidSides, at * 6 + side);
						if (!flush) continue;
						if (flagsOf(next) & OPAQUE || next == block && about & JOINS_ITSELF) hidden |= flush;
						else if (next < ROOM) hidden |= hiddenBy(at, start, block, side, next);
					}
					for (let seen = ~hidden & (to - start >= 32 ? -1 : (1 << to - start) - 1); seen; seen &= seen - 1) {
						const i = start + ctz(seen), lies: i32 = load<u8>(facePlaces + i), side = lies & SIDE, isFlush = lies & FLUSH, quad = half(faceQuads, i);
						// A face on the edge of its block gets the light of the next block
						let lightX = x, lightY = y, lightZ = z, next = 0;
						if (isFlush) {
							if (side <= EAST) lightX += side == EAST ? 1 : -1;
							else if (side <= UP) lightY += side == UP ? 1 : -1;
							else lightZ += side == SOUTH ? 1 : -1;
							next = word(beside, side);
						}
						const isWater = isWet && lies & FLUID;
						let outside = 1;
						if (lies & CLEAR) {
							if (isWater) outside = isFlush && (next || y < load<i16>(waters + (<usize>(lightZ * WIDE + lightX) << 1))) ? 1 : 0;
							else outside = isWet || y <= load<i16>(waters + (<usize>(z * WIDE + x) << 1)) || isFlush && flagsOf(next) & WET ? 1 : 0;
						} else if (!isFlush) {
							if (ownOutside < 0) ownOutside = isOutside(x, y, z);
							outside = ownOutside;
						} else if (next) {
							outside = isOutside(lightX, lightY, lightZ);
						}
						const shade = lies & COVERS ? corners(lightX, lightY, lightZ, word(quadInfo, quad)) : NO_SHADE;
						const count = word(counts, quad);
						if (!count) setWord(met, quadsMet++, quad);
						setWord(counts, quad, count + 1);
						store<i32>(out, quad);
						store<i32>(out, bottom + y, 4);
						store<i32>(out, shade | lightAt(lightX, lightY, lightZ) << LIGHT | (isWater ? depth : 0) << DEPTH
							| (lies & CLEAR ? 1 : 0) << IS_CLEAR | outside << OUTSIDE, 8);
						out += FOUND;
					}
				}
			}
		}
	}
	return out;
}

/** Puts the faces of each quad together, in the order the quads were met. Afterwards the counts say where each quad ends. */
function sortByQuad(to: usize, sorted: usize): void {
	let at = 0;
	for (let i = 0; i < quadsMet; i++) {
		const quad = word(met, i), count = word(counts, quad);
		setWord(counts, quad, at);
		at += count;
	}
	for (let face = found; face < to; face += FOUND) {
		const quad = load<i32>(face), i = word(counts, quad);
		setWord(counts, quad, i + 1);
		store<i64>(sorted + <usize>i * SORTED, load<i64>(face, 4));
	}
}

function isRow(from: usize, step: usize, length: i32, mark: i32): bool {
	for (let i = 0; i < length; i++) if (<i32>load<u16>(from + <usize>i * step) != mark) return false;
	return true;
}

// @ts-ignore: decorator
@inline function stepOf(axis: i32): i32 { return axis == 0 ? height : axis == 1 ? 1 : WIDE * height; }

/**
 * Joins equal faces that lie side by side, and turns each into the two numbers for the graphics chip. They take the place of those that
 * were found, as there are never more of them, with the number of their list. Returns where they end.
 */
function joinFaces(sorted: usize, lowest: i32): usize {
	let out = found;
	memory.fill(listCounts, 0, LISTS * 4);
	for (let i = 0, from = 0; i < quadsMet; i++) {
		const quad = word(met, i), to = word(counts, quad), info = word(quadInfo, quad), joins = info & (JOINS_ALONG | JOINS_UP);
		const along = <usize>stepOf(alongAxis(info)) << 1, up = <usize>stepOf(upAxis(info)) << 1;
		setWord(counts, quad, 0);
		if (joins) for (let k = from; k < to; k++) {
			const face = sorted + <usize>k * SORTED;
			setHalf(marks, load<i32>(face), load<i32>(face, 4) + 1);
		}
		for (let k = from; k < to; k++) {
			const face = sorted + <usize>k * SORTED, place = load<i32>(face), look = load<i32>(face, 4), mark = look + 1, shade = look & 255;
			let w = 1, h = 1;
			if (joins) {
				const at = marks + (<usize>place << 1);
				if (!load<u16>(at)) continue;
				// Only where the shade stays the same, or it would stretch
				if (joins & JOINS_ALONG && !((shade ^ shade >> 2) & 0b110011)) while (w < LONGEST && <i32>load<u16>(at + <usize>w * along) == mark) w++;
				if (joins & JOINS_UP && !((shade ^ shade >> 4) & 0b1111)) while (h < LONGEST && isRow(at + <usize>h * up, along, w, mark)) h++;
				for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) store<u16>(at + <usize>j * up + <usize>i * along, 0);
			}
			const column = place / height;
			let x = column % WIDE, y = place - column * height, z = column / WIDE;
			// An edge that runs backwards starts at the far end
			if (alongWay(info) < 0) {
				if (alongAxis(info) == 0) x += w - 1;
				else if (alongAxis(info) == 1) y += w - 1;
				else z += w - 1;
			}
			if (upWay(info) < 0) {
				if (upAxis(info) == 0) x += h - 1;
				else if (upAxis(info) == 1) y += h - 1;
				else z += h - 1;
			}
			let list: i32;
			if (look >> IS_CLEAR & 1) list = look >> OUTSIDE & 1 ? UNDER_WATER : info & IS_SURFACE ? SURFACE : OTHER_CLEAR;
			else list = (look >> OUTSIDE & 1 ? info >> IS_SMALL & 1 : 2) * FACINGS + (info >> FACING & 7);
			setWord(listCounts, list, word(listCounts, list) + 1);
			store<i32>(out, x - 1 | z - 1 << 6 | y + lowest << 12 | shade << 21);
			store<i32>(out, quad | w - 1 << 16 | h - 1 << 21 | (look >> LIGHT & 7) << 26 | (look >> DEPTH & 7) << 29, 4);
			store<i32>(out, list, 8);
			out += FOUND;
		}
		from = to;
	}
	return out;
}

/**
 * Makes the faces of the piece whose runs the page has put in place. Returns where they are, two numbers each, one list after the other, or 0
 * when the piece is too large. `partsAt` says how many each list has.
 */
export function mesh(runCount: i32, high: i32, lowest: i32): usize {
	height = high;
	if (!layOut(runCount)) return 0;
	found = free;
	const end = findFaces(), sorted = aligned(end);
	if (!end || !fits(sorted + (end - found) / FOUND * SORTED)) {
		for (let i = 0; i < quadsMet; i++) setWord(counts, word(met, i), 0);
		return 0;
	}
	sortByQuad(end, sorted);
	const joinedEnd = joinFaces(sorted, lowest);
	// Nobody needs the sorted ones any more
	for (let i = 0, at = 0; i < LISTS; i++) {
		setWord(listEnds, i, at);
		at += word(listCounts, i);
	}
	for (let face = found; face < joinedEnd; face += FOUND) {
		const list = load<i32>(face, 8), i = word(listEnds, list);
		setWord(listEnds, list, i + 1);
		store<i64>(sorted + <usize>i * SORTED, load<i64>(face));
	}
	return sorted;
}

export function partsAt(): usize {
	return listCounts;
}
