// What there is to tell about a line on the ground: how long it is, what it goes around, and how it goes up and down.
import { blocksBeside } from './marker-ground.js';

/** The page knows one height for so many blocks, so more looks than that find nothing new. And never more looks than MOST. */
const STEP = 8, MOST = 600;
/** Along a longer line nobody asks for heights: they would be megabytes. So it is only drawn straight from corner to corner. */
const LONGEST = 16_000;
/** Slopes are those over so many blocks. Heights come in steps of 2, and over fewer blocks each step would be a cliff. */
const STRETCH = 16;

const away = ([ax, az], [bx, bz]) => Math.hypot(bx - ax, bz - az);

/** The corners of a line, and the first one again when it is closed. */
export const cornersOf = (points, isClosed) => isClosed ? [...points, points[0]] : points;

export const lengthOf = corners => corners.slice(1).reduce((all, corner, i) => all + away(corners[i], corner), 0);

export function areaOf(points) {
	const twice = points.reduce((all, [x, z], i) => {
		const [nextX, nextZ] = points[(i + 1) % points.length];
		return all + x * nextZ - nextX * z;
	}, 0);
	return Math.abs(twice) / 2;
}

/** Whether two sides of a closed line cross or touch. */
export function isCrossed(all) {
	const points = all.filter((point, i) => away(point, all[(i + 1) % all.length]) > 0);
	const side = ([ax, az], [bx, bz], [x, z]) => Math.sign((bx - ax) * (z - az) - (bz - az) * (x - ax));
	const lies = (a, b, at) => side(a, b, at) === 0 && at.every((v, i) => v >= Math.min(a[i], b[i]) && v <= Math.max(a[i], b[i]));
	return points.some((a, i) => {
		const b = points[(i + 1) % points.length];
		// Sides beside each other share a corner
		return points.slice(i + 2, i ? undefined : -1).some((c, k) => {
			const d = points[(i + k + 3) % points.length];
			return side(a, b, c) * side(a, b, d) < 0 && side(c, d, a) * side(c, d, b) < 0
				|| lies(a, b, c) || lies(a, b, d) || lies(c, d, a) || lies(c, d, b);
		});
	});
}

/** The corners, and places between them: x, z and how far along the line each is. */
export function placesOn(corners) {
	const step = Math.max(STEP, lengthOf(corners) / MOST), places = [];
	let along = 0;
	corners.forEach((corner, i) => {
		const last = corners[i - 1];
		if (last) {
			const far = away(last, corner), count = Math.max(1, Math.ceil(far / step));
			for (let k = 1; k < count; k++) {
				places.push([last[0] + (corner[0] - last[0]) * k / count, last[1] + (corner[1] - last[1]) * k / count, along + far * k / count]);
			}
			along += far;
		}
		places.push([...corner, along]);
	});
	return places;
}

/** All blocks whose heights have to be known for these places. */
export const blocksOf = places => places.flatMap(([x, z]) => blocksBeside(x, z));

/** The steepest slope along the line, up or down: how much of a block it rises with each block. */
export function steepestOf(places, heights) {
	const length = places.at(-1)[2], stretch = Math.min(STRETCH, length);
	let steepest = 0;
	for (let from = 0, to = 0; length > 0; from++) {
		while (to < places.length && places[to][2] - places[from][2] < stretch - 1e-6) to++;
		if (to === places.length) break;
		steepest = Math.max(steepest, Math.abs(heights[to] - heights[from]) / (places[to][2] - places[from][2]));
	}
	return steepest;
}

export const isTooLong = corners => lengthOf(corners) > LONGEST;
