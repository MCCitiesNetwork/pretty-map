// Turns lines, areas and circles into what the graphics chip draws: triangles, and pieces of line.
import { convexParts, inSquares } from './convex.js';
import { BOTTOM } from './heights.js';
import { triangles } from './triangles.js';

/** Numbers for each piece of line: from 3, to 3, colour 1, width 1, reach 4, limits 2. */
export const LINE = 14;
/** Numbers for each part of an area on the ground: its corners 8, from which height to which 2, colour 1, reach 4, limits 2. */
export const AREA = 17;
/** The same for each piece of its outline: from 2, to 2, heights 2, colour 1, width 1, reach 4, limits 2. */
export const EDGE = 14;
/** The heights that the page knows leave out single masts and small holes. */
const MAST = 24, PIT = 8;
/** An endless side is not cut into more parts than this. */
const MOST_PARTS = 64;
/** On a flat world parts may be as long as they like. */
export const LONGEST = Infinity;
const ANY_DISTANCE = 1e9;

let room = new Float32Array(1 << 14), bits = new Uint32Array(room.buffer), used = 0;

function write(...numbers) {
	if (used + numbers.length > room.length) {
		const larger = new Float32Array(room.length * 2);
		larger.set(room);
		room = larger;
		bits = new Uint32Array(room.buffer);
	}
	for (const number of numbers) room[used++] = number;
}

/** Colours share a list with other numbers, as four bytes in the place of one. */
function writeColour(rgb, opacity) {
	write(0);
	bits[used - 1] = (rgb >> 16 | rgb & 0xFF00 | (rgb & 0xFF) << 16 | Math.round(opacity * 255) << 24) >>> 0;
}

function take() {
	const taken = room.slice(0, used);
	used = 0;
	return taken;
}

/**
 * Makes what the chip draws of a marker. A line, a circle or an area with its own `heights` has `corners`, three numbers each, and the
 * `order` in which they make triangles; `lines`; and `about`, what every corner has to know as well: colour 1, reach 4, limits 2.
 * An area on the ground has `rings`, and its `areas` and `edges` are painted onto whatever stands there: marker-paint.js does that.
 * Each has `reach`, the ball around it.
 *
 * All places are counted from the middle of the world, as the graphics chip has few digits.
 *
 * @param land where it lies: `middle`, `radius` around that, `rangeIn` as in heights.js, the height of the `sea`, and how long any part may be
 */
export function makeShape(marker, land) {
	const { middle } = land;
	if (marker.line) return writeShape(marker, lineParts(marker.line, middle));
	return marker.circle || marker.heights ? writeShape(marker, areaParts(marker, middle)) : layOnGround(marker, land);
}

function layOnGround(marker, land) {
	const { middle, longest, radius } = land, rings = ringsOf(marker, middle), within = Math.min(radius, longest * MOST_PARTS);
	const [outline] = rings, sides = [0, 1].map(axis => outline.reduce(([least, most], corner) => [Math.min(least, corner[axis]), Math.max(most, corner[axis])], [Infinity, -Infinity]));
	const [[west, east], [north, south]] = sides, [low, high] = rangeOf(land, west, north, east, south);
	const reach = [(west + east) / 2, (low + high) / 2, (north + south) / 2, Math.hypot(east - west, high - low, south - north) / 2];
	const end = [...reach, marker.nearest ?? 0, marker.farthest ?? ANY_DISTANCE], isLong = Math.max(east - west, south - north) > longest;
	if (marker.opacity) {
		const parts = convexParts(outline, rings.slice(1));
		for (const corners of isLong ? inSquares(parts, longest, within) : parts) {
			write(...corners.flat(), 0, 0);
			writeColour(marker.fill, marker.opacity);
			write(...end);
		}
	}
	const areas = take();
	for (const ring of marker.width ? rings : []) {
		ring.forEach((from, i) => {
			const to = ring[(i + 1) % ring.length], long = Math.hypot(to[0] - from[0], to[1] - from[1]), parts = Math.min(MOST_PARTS, Math.max(1, Math.ceil(long / longest)));
			const at = share => from.map((start, axis) => start + (to[axis] - start) * share);
			for (let part = 0; part < parts; part++) {
				write(...at(part / parts), ...at((part + 1) / parts), 0, 0);
				writeColour(marker.colour, 1);
				write(marker.width, ...end);
			}
		});
	}
	const shape = { rings, areas, edges: take(), reach };
	standOn(shape, land);
	return shape;
}

/**
 * From below the lowest ground to above the highest roof, so that all that can be seen there lies in between. Also a block around it:
 * a piece of outline alone has no width, and is painted on what stands on both of its sides.
 */
function rangeOf({ middle: [x, z], radius, rangeIn, sea }, west, north, east, south) {
	const inside = at => Math.max(-radius, Math.min(radius, at));
	const [low, high] = rangeIn(inside(west - 1) + x, inside(north - 1) + z, inside(east + 1) + x, inside(south + 1) + z);
	return [low + BOTTOM - PIT, Math.max(high + BOTTOM, sea) + MAST];
}

/** Makes the boxes of an area as high as what stands there now. Returns whether that is anything new. */
export function standOn({ areas, edges }, land) {
	let isNew = false;
	const stand = (list, size, places) => {
		for (let i = 0; i < list.length; i += size) {
			let west = Infinity, north = Infinity, east = -Infinity, south = -Infinity;
			for (let k = i; k < i + places; k += 2) {
				west = Math.min(west, list[k]);
				east = Math.max(east, list[k]);
				north = Math.min(north, list[k + 1]);
				south = Math.max(south, list[k + 1]);
			}
			const [low, high] = rangeOf(land, west, north, east, south);
			isNew ||= low !== list[i + places] || high !== list[i + places + 1];
			list[i + places] = low;
			list[i + places + 1] = high;
		}
	};
	stand(areas, AREA, 8);
	stand(edges, EDGE, 4);
	return isNew;
}

function writeShape(marker, parts) {
	const reach = reachOf(parts.lines), end = [...reach, marker.nearest ?? 0, marker.farthest ?? ANY_DISTANCE];
	writeColour(marker.fill, marker.opacity);
	write(...end);
	const about = take();
	for (const [from, to] of marker.width ? parts.lines : []) {
		write(...from, ...to);
		writeColour(marker.colour, 1);
		write(marker.width, ...end);
	}
	return { corners: Float32Array.from(parts.corners.flat()), order: Uint32Array.from(parts.order), about, lines: take(), reach };
}

/** Notes every place once, however many triangles meet there. */
function share(places) {
	const corners = [], numbers = new Map();
	const order = places.map(place => {
		const key = place.join();
		if (!numbers.has(key)) numbers.set(key, corners.push(place) - 1);
		return numbers.get(key);
	});
	return { corners, order };
}

function lineParts(numbers, [middleX, middleZ]) {
	const points = [];
	for (let i = 0; i < numbers.length; i += 3) {
		points.push([numbers[i] - middleX, numbers[i + 1], numbers[i + 2] - middleZ]);
	}
	return { corners: [], order: [], lines: points.slice(1).map((point, i) => [points[i], point]) };
}

/** The outline, and then its holes. */
const ringsOf = ({ area, circle }, [middleX, middleZ]) => (circle ? [ringOf(circle)] : area.map(pairs))
	.map(ring => ring.map(([x, z]) => [x - middleX, z - middleZ]));

/** What nobody could see is left out, so that a click goes through an area that is only an outline. */
function areaParts(marker, middle) {
	const { circle, opacity, heights: [from, to] } = marker, [outline, ...holes] = ringsOf(marker, middle);
	const at = height => ([x, z]) => [x, height, z], top = at(to), bottom = at(from);
	const fills = opacity ? triangles(outline, holes).map(top) : [], lines = [];
	for (const ring of [outline, ...holes]) {
		ring.forEach((a, i) => {
			const b = ring[(i + 1) % ring.length];
			lines.push([top(a), top(b)]);
			if (from === to) return;
			if (opacity) fills.push(bottom(a), bottom(b), top(b), bottom(a), top(b), top(a));
			lines.push([bottom(a), bottom(b)]);
			if (!circle) lines.push([bottom(a), top(a)]);
		});
	}
	return { ...share(fills), lines };
}

const pairs = numbers => numbers.reduce((all, n, i) => {
	if (i % 2) all.at(-1).push(n);
	else all.push([n]);
	return all;
}, []);

function ringOf([x, z, radius]) {
	const count = Math.min(128, Math.max(24, Math.ceil(Math.sqrt(radius) * 6)));
	return Array.from({ length: count }, (_, i) => {
		const turn = i / count * Math.PI * 2;
		return [x + Math.cos(turn) * radius, z + Math.sin(turn) * radius];
	});
}

/** The ball around it: middle and radius. */
function reachOf(lines) {
	const least = [Infinity, Infinity, Infinity], most = [-Infinity, -Infinity, -Infinity];
	for (const place of lines.flat()) {
		place.forEach((value, i) => {
			least[i] = Math.min(least[i], value);
			most[i] = Math.max(most[i], value);
		});
	}
	const middle = least.map((value, i) => (value + most[i]) / 2);
	return [...middle, Math.hypot(...middle.map((value, i) => value - least[i]))];
}
