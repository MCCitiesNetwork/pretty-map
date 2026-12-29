// Turns lines, areas and circles into what the graphics chip draws: triangles, and pieces of line.
import { blocksAround, blocksUnder, cutForGround, layOnGround } from './marker-ground.js';
import { triangles } from './triangles.js';

/** Numbers for each piece of line: from 3, to 3, colour 1, width 1, reach 4, limits 2. */
export const LINE = 14;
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
 * Cuts a marker into parts. Returns `blocks`, x and z of all whose height has to be known, and `build`, which gets a
 * function that tells the height at x and z. That returns `corners`, three numbers each, and the `order` in which they
 * make triangles; `lines`; `reach`, the ball around it; and `about`, what every corner has to know as well: colour 1,
 * reach 4, limits 2.
 *
 * All places are counted from the middle of the world, as the graphics chip has few digits.
 *
 * @param radius how far from the middle there is ground
 */
export function cutShape(marker, middle, radius) {
	if (marker.line || marker.circle || marker.heights) {
		return { blocks: [], build: () => writeShape(marker, marker.line ? lineParts(marker.line, middle) : areaParts(marker, middle)) };
	}
	const cut = () => {
		const rings = ringsOf(marker, middle), lines = rings.flatMap(ring => ring.map(([x, z], i) => {
			const [nextX, nextZ] = ring[(i + 1) % ring.length];
			return [[x, 0, z], [nextX, 0, nextZ]];
		}));
		return cutForGround({ rings: marker.opacity ? rings : [], lines }, radius, middle);
	};
	const lift = (parts, heightAt) => writeShape(marker, layOnGround(parts, (x, z) => heightAt(x + middle[0], z + middle[1])));
	// Nearly all are small, and there can be thousands of them
	const blocks = blocksAround(marker.area[0]);
	if (blocks) return { blocks, build: heightAt => lift(cut(), heightAt) };
	const parts = cut();
	return { blocks: blocksUnder(parts, middle), build: heightAt => lift(parts, heightAt) };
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
