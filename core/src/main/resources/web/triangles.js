// Cuts an area into triangles, so that it can be filled.

/** A search for the next corner is long after so many. Outlines that cross themselves get no longer ones. */
const PATIENCE = 20;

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

/**
 * Cuts from a hole to the outline, so that both become one ring. The cut goes from the hole's last corner in the east to the
 * closest one farther east that it can reach: what lies there is joined already, so no other hole is in the way.
 */
function joinHole(ring, hole) {
	const start = rightmost(hole), from = hole.indexOf(start), n = ring.length, tried = new Set();
	let to;
	do {
		let least = Infinity;
		to = -1;
		for (let i = 0; i < n; i++) {
			const x = ring[i][0] - start[0], z = ring[i][1] - start[1], far = x * x + z * z;
			if (x > 0 && far < least && !tried.has(i)) {
				least = far;
				to = i;
			}
		}
		tried.add(to);
	} while (to >= 0 && !(isTowardsLand(ring.at(to - 1), ring[to], ring[(to + 1) % n], start) && !crosses(ring, start, ring[to])));
	// A hole that lies outside has no such corner
	if (to < 0) return ring;
	return [...ring.slice(0, to + 1), ...hole.slice(from), ...hole.slice(0, from + 1), ...ring.slice(to)];
}

/** Whether the way from a corner to a place begins inside. Where cuts meet, several corners are at the same place. */
function isTowardsLand(before, corner, behind, place) {
	const isLeft = cross(corner, behind, place) > 0, isRight = cross(before, corner, place) > 0;
	return cross(before, corner, behind) > 0 ? isLeft && isRight : isLeft || isRight;
}

function crosses(ring, a, b) {
	let c = ring.at(-1);
	for (const d of ring) {
		if (cross(a, b, c) * cross(a, b, d) < 0 && cross(c, d, a) * cross(c, d, b) < 0) return true;
		c = d;
	}
	return false;
}

/** Takes off one corner after the other, where the triangle there holds no other corner. */
function cutEars(ring) {
	const left = ring.map(corner => [...corner]), out = [], inward = new Inward(left);
	let i = 0, misses = 0, patience = Infinity, step = 1;
	while (left.length > 3) {
		const n = left.length, a = left[(i + n - 1) % n], b = left[i % n], c = left[(i + 1) % n];
		// An outline that crosses itself has no such corner in the end. From then on it takes any soon, or it would look for ever
		const isLost = misses > Math.min(2 * n, patience);
		if (isLost) patience = PATIENCE;
		if (isLost || isEar(inward, a, b, c, misses > n)) {
			out.push(a, b, c);
			left.splice(i % n, 1);
			inward.drop(b);
			i += step;
			// Where one straight corner had to go, the next one does not have to wait for another round
			misses = !isLost && cross(a, b, c) === 0 && misses > n ? left.length + 1 : 0;
		} else {
			misses++;
			i++;
			// Going on keeps the triangles short. But where few corners can go, the next one is mostly beside the last
			if (misses > PATIENCE) step = -1;
		}
		i = (i + left.length) % left.length;
	}
	return [...out, ...left];
}

/** A corner on a straight line comes last, as what lies on the other side of the line may end there, and a seam would show. */
function isEar(inward, a, b, c, isStraightFine) {
	const turn = cross(a, b, c);
	if (turn < 0) return false;
	if (turn === 0) return isStraightFine || (b[0] - a[0]) * (c[0] - b[0]) + (b[1] - a[1]) * (c[1] - b[1]) <= 0;
	const isSame = (p, q) => p[0] === q[0] && p[1] === q[1];
	return !inward.some(a, b, c, p => cross(a, b, p) >= 0 && cross(b, c, p) >= 0 && cross(c, a, p) >= 0
		&& !isSame(p, a) && !isSame(p, b) && !isSame(p, c));
}

/** The corners that point inwards, by where they are. Only those can be in the way, and cutting never makes a new one. */
class Inward {
	#cells;
	#across;
	#least;
	#scale;
	#gone = new Set();

	constructor(ring) {
		const all = ring.filter((corner, i) => cross(ring.at(i - 1), corner, ring[(i + 1) % ring.length]) <= 0);
		const range = axis => all.reduce(([least, most], corner) => [Math.min(least, corner[axis]), Math.max(most, corner[axis])], [Infinity, -Infinity]);
		const ranges = [range(0), range(1)];
		this.#across = Math.max(1, Math.floor(Math.sqrt(all.length / 2)));
		this.#least = ranges.map(([least]) => least);
		this.#scale = ranges.map(([least, most]) => this.#across / (most - least || 1));
		this.#cells = Array.from({ length: this.#across ** 2 }, () => []);
		for (const corner of all) this.#cells[this.#cell(1, corner[1]) * this.#across + this.#cell(0, corner[0])].push(corner);
	}

	#cell(axis, at) {
		return Math.max(0, Math.min(this.#across - 1, Math.floor((at - this.#least[axis]) * this.#scale[axis])));
	}

	drop(corner) {
		this.#gone.add(corner);
	}

	/** Whether any corner around a triangle is one that `isIt` looks for. */
	some([aX, aZ], [bX, bZ], [cX, cZ], isIt) {
		const west = this.#cell(0, Math.min(aX, bX, cX)), east = this.#cell(0, Math.max(aX, bX, cX));
		const north = this.#cell(1, Math.min(aZ, bZ, cZ)), south = this.#cell(1, Math.max(aZ, bZ, cZ));
		for (let z = north; z <= south; z++) {
			for (let x = west; x <= east; x++) {
				for (const corner of this.#cells[z * this.#across + x]) if (isIt(corner) && !this.#gone.has(corner)) return true;
			}
		}
		return false;
	}
}
