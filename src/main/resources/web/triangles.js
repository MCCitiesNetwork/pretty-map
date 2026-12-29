// Cuts an area into triangles, so that it can be filled.

const cross = (a, b, c) => (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);

export function areaOf(ring) {
	let sum = 0;
	ring.forEach(([x, z], i) => {
		const [nextX, nextZ] = ring[(i + 1) % ring.length];
		sum += x * nextZ - nextX * z;
	});
	return sum / 2;
}

/** Takes the corners of an area and of the holes in it. Returns the corners of the triangles, three for each. */
export function triangles(ring, holes = []) {
	const isConvex = !holes.length && turnsOneWay(ring);
	if (isConvex) return ring.slice(2).flatMap((corner, i) => [ring[0], ring[i + 1], corner]);
	return cutEars(oneRing(ring, holes));
}

/** The outline and all holes as a single ring, with cuts between them that have no width. Its area is above 0. */
export function oneRing(ring, holes) {
	const inOrder = (corners, isHole) => areaOf(corners) > 0 === isHole ? [...corners].reverse() : corners;
	return holes.map(hole => inOrder(hole, true)).sort((a, b) => rightmost(b)[0] - rightmost(a)[0])
		.reduce(joinHole, inOrder(ring, false));
}

/** Also rules out stars, which turn one way but go round more than once. */
function turnsOneWay(ring) {
	const n = ring.length;
	let sign = 0, turns = 0;
	for (let i = 0; i < n; i++) {
		const a = ring[i], b = ring[(i + 1) % n], c = ring[(i + 2) % n], turn = Math.sign(cross(a, b, c));
		if (turn && sign && turn !== sign) return false;
		sign ||= turn;
		turns += (b[0] - a[0] || b[1] - a[1]) < 0 !== (c[0] - b[0] || c[1] - b[1]) < 0;
	}
	return turns <= 2;
}

const rightmost = ring => ring.reduce((best, corner) => corner[0] > best[0] ? corner : best);

/** Cuts from a hole to the outline, so that both become one ring. */
function joinHole(ring, hole) {
	const start = rightmost(hole), from = hole.indexOf(start);
	const byDistance = ring.map((corner, i) => [Math.hypot(corner[0] - start[0], corner[1] - start[1]), i])
		.sort((a, b) => a[0] - b[0]);
	const isFree = ([, i]) => !crosses(ring, start, ring[i]) && !crosses(hole, start, ring[i]);
	const [, to] = byDistance.find(isFree) ?? byDistance[0];
	return [...ring.slice(0, to + 1), ...hole.slice(from), ...hole.slice(0, from + 1), ...ring.slice(to)];
}

const crosses = (ring, a, b) => ring.some((c, i) => {
	const d = ring[(i + 1) % ring.length];
	return cross(a, b, c) * cross(a, b, d) < 0 && cross(c, d, a) * cross(c, d, b) < 0;
});

/** Takes off one corner after the other, where the triangle there holds no other corner. */
function cutEars(ring) {
	const left = [...ring], out = [];
	let i = 0, misses = 0;
	while (left.length > 3) {
		const n = left.length, a = left[(i + n - 1) % n], b = left[i % n], c = left[(i + 1) % n];
		// An outline that crosses itself has no such corner in the end: takes any then
		if (isEar(left, a, b, c) || misses > n) {
			out.push(a, b, c);
			left.splice(i % n, 1);
			misses = 0;
		} else {
			i++;
			misses++;
		}
		i %= left.length;
	}
	return [...out, ...left];
}

function isEar(ring, a, b, c) {
	const turn = cross(a, b, c);
	if (turn < 0) return false;
	if (turn === 0) return true;
	const isSame = (p, q) => p[0] === q[0] && p[1] === q[1];
	return !ring.some(p => !isSame(p, a) && !isSame(p, b) && !isSame(p, c)
		&& cross(a, b, p) >= 0 && cross(b, c, p) >= 0 && cross(c, a, p) >= 0);
}
