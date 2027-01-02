// Cuts an area into parts without bays: rectangles where all its sides run along x or z, as those of claims do, and otherwise
// parts with three or four corners. They need not know anything of the land, so there are few.
import { triangles } from './triangles.js';

/** Takes the corners of an area and of the holes in it. Returns four corners for each part. Of three the last one counts twice. */
export function convexParts(ring, holes = []) {
	const rings = [ring, ...holes];
	return rings.every(isUpright) ? rectangles(rings) : inPairs(triangles(ring, holes));
}

const isUpright = ring => ring.every(([x, z], i) => {
	const [nextX, nextZ] = ring[(i + 1) % ring.length];
	return x === nextX || z === nextZ;
});

/** Cuts such parts along lines so far apart, but not farther than `radius` from the middle, as an area may be endless. */
export function inSquares(parts, wide, radius) {
	let all = parts;
	for (const axis of [0, 1]) {
		all = all.flatMap(part => {
			const places = part.map(corner => corner[axis]), last = Math.min(radius, Math.max(...places)), out = [];
			let rest = part;
			for (let line = (Math.floor(Math.max(-radius, Math.min(...places)) / wide) + 1) * wide; line < last; line += wide) {
				out.push(side(rest, axis, line, 1));
				rest = side(rest, axis, line, -1);
			}
			return [...out, rest];
		});
	}
	// Each cut can add a corner, and a part has four
	return all.flatMap(([first, ...others]) => Array.from({ length: Math.ceil((others.length - 1) / 2) }, (_, i) => {
		const [a, b, c = b] = others.slice(i * 2, i * 2 + 3);
		return [first, a, b, c];
	}));
}

/** What of a part lies before a line across x (0) or z (1), or with -1 behind it. */
function side(part, axis, line, sign) {
	const out = [];
	part.forEach((from, i) => {
		const to = part[(i + 1) % part.length], here = (line - from[axis]) * sign, there = (line - to[axis]) * sign;
		if (here >= 0) out.push(from);
		if (here * there >= 0) return;
		const at = from.map((start, k) => start + (to[k] - start) * here / (here - there));
		at[axis] = line;
		out.push(at);
	});
	return out;
}

/** Goes from north to south, from one corner to the next. In between, land begins and ends in turns from west to east. */
function rectangles(rings) {
	const sides = rings.flatMap(ring => ring.map(([x, z], i) => {
		const to = ring[(i + 1) % ring.length][1];
		return { x, from: Math.min(z, to), to: Math.max(z, to) };
	})).filter(({ from, to }) => from < to).sort((a, b) => a.from - b.from);
	const rows = [...new Set(sides.flatMap(({ from, to }) => [from, to]))].sort((a, b) => a - b), out = [];
	let here = [], next = 0, open = new Map();
	for (const north of rows) {
		here = here.filter(({ to }) => to > north);
		while (next < sides.length && sides[next].from === north) here.push(sides[next++]);
		here.sort((a, b) => a.x - b.x);
		const now = new Map();
		for (let i = 0; i + 1 < here.length; i += 2) {
			const west = here[i].x, east = here[i + 1].x, key = `${west} ${east}`;
			if (west === east) continue;
			// What goes on just as wide is still the same rectangle
			now.set(key, open.get(key) ?? { west, east, north });
			open.delete(key);
		}
		for (const { west, east, north: from } of open.values()) out.push([[west, from], [east, from], [east, north], [west, north]]);
		open = now;
	}
	return out;
}

const cross = (a, b, c) => (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
const isSame = (a, b) => a[0] === b[0] && a[1] === b[1];

/** Joins each triangle with the one after it, where both together still have no bay. */
function inPairs(corners) {
	const out = [];
	for (let i = 0; i < corners.length; i += 3) {
		const one = corners.slice(i, i + 3), other = corners.slice(i + 3, i + 6), both = other.length ? joined(one, other) : null;
		out.push(both ?? [...one, one[2]]);
		if (both) i += 3;
	}
	return out;
}

function joined(one, other) {
	for (let i = 0; i < 3; i++) {
		const a = one[i], b = one[(i + 1) % 3], c = one[(i + 2) % 3], j = other.findIndex((corner, k) => isSame(corner, b) && isSame(other[(k + 1) % 3], a));
		if (j < 0) continue;
		const all = [a, other[(j + 2) % 3], b, c], turns = all.map((corner, k) => Math.sign(cross(corner, all[(k + 1) % 4], all[(k + 2) % 4])));
		return turns.every(turn => turn > 0) || turns.every(turn => turn < 0) ? all : null;
	}
	return null;
}
