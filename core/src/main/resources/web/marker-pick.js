// Finds what was clicked: first points, then lines, then areas, the smallest first.
const ZERO = 64, NEAR = .3;
const LINE = 14;
/** Above everything. */
const HIGH = 5000;

/**
 * All markers under a point of the screen, the best first. `slack` is how far off a finger or mouse may be, and `ground` the place on the
 * land there, or null in the sky.
 */
export function pick(x, y, slack, { signs, shapes, camera, middle, canvas, ground }) {
	const { clientWidth: width, clientHeight: height } = canvas, lens = camera.d / camera.reach;
	const at = [middle[0] - camera.eye[0], ZERO - camera.eye[1], middle[1] - camera.eye[2]];
	const points = signs.map(marker => [marker, distanceToSign(marker.sign, x, y)]).filter(([, off]) => off <= slack);
	const [ray, over] = lookFrom(camera, at, x, y, width, height);
	const lines = [], filled = [];
	for (const marker of shapes) {
		const { shape: { reach: [cx, cy, cz, r], lines: parts, corners, order, rings, areas }, line, nearest = 0, farthest = Infinity } = marker;
		const far = Math.max(0, Math.hypot(...bent(camera, cx + at[0], cy + at[1], cz + at[2])) - r) * lens;
		if (far < nearest || far > farthest) continue;
		if (rings) {
			if (!ground) continue;
			// On a planet the same place comes again on its other side
			const place = [camera.nearest(ground[0], cx + middle[0]) - middle[0], ground[2] - middle[1]];
			if (areas.length) {
				if (isInside(rings, place)) filled.push([marker, r]);
				continue;
			}
			if (Math.hypot(place[0] - cx, place[1] - cz) > r * 2 + slack * camera.blocksPerPixel * 4 + 1) continue;
			const off = distanceToRings(rings, place, ground[1], middle, camera, x, y, width, height) - (marker.width ?? 0) / 2;
			if (off <= slack) lines.push([marker, off]);
		} else if (line || !corners.length) {
			if (isFarFrom([cx + at[0], cy + at[1], cz + at[2]], r, slack + (marker.width ?? 0) / 2, camera, x, y, width, height)) continue;
			const off = distanceToLine(parts, at, camera, x, y, width, height) - (marker.width ?? 0) / 2;
			if (off <= slack) lines.push([marker, off]);
		} else if (corners.length && ray && isHit(corners, order, camera.ball ? over : [camera.westOf(cx + middle[0], 0) - cx, at[1], at[2]], ray)) {
			filled.push([marker, r]);
		}
	}
	return [points, lines, filled].flatMap(found => found.sort((a, b) => a[1] - b[1]).map(([marker]) => marker));
}

function distanceToSign({ picture, dot, label, box, labelBox }, x, y) {
	const away = ([left, top, right, bottom]) => Math.hypot(Math.max(left - x, 0, x - right), Math.max(top - y, 0, y - bottom));
	return Math.min((picture || dot) && box ? away(box) : Infinity, label && labelBox ? away(labelBox) : Infinity);
}

const bent = (camera, x, y, z) => camera.from(x + camera.eye[0], y + camera.eye[1], z + camera.eye[2]);

/** The line of sight, and from where to count places along it. On a ball it goes straight down at the place that was clicked. */
function lookFrom(camera, at, x, y, width, height) {
	if (!camera.ball) return [rayThrough(camera, x / width * 2 - 1, 1 - y / height * 2, width / height), at];
	const ground = camera.groundAt(x, y, width, height);
	// Markers are counted from the middle of the world
	if (!ground) return [null, at];
	const [middleX, bottom, middleZ] = at.map((from, i) => from + camera.eye[i]);
	return [[0, -1, 0], [middleX - camera.nearest(ground[0], middleX), bottom - HIGH, middleZ - ground[1]]];
}

function rayThrough({ right, up, back, zoom }, a, b, shape) {
	return [0, 1, 2].map(i => right[i] * a * shape / zoom + up[i] * b / zoom - back[i]);
}

/** Whether nothing of a line can be close to a point of the screen, by the ball around it. False when that is not easy to tell. */
function isFarFrom([cx, cy, cz], r, slack, camera, x, y, width, height) {
	if (camera.ball) return false;
	const m = camera.matrix, [a, b, c] = bent(camera, cx, cy, cz);
	const along = axis => m[axis] * a + m[axis + 4] * b + m[axis + 8] * c + m[axis + 12];
	const most = axis => Math.hypot(m[axis], m[axis + 4], m[axis + 8]) * r, depth = along(3), least = depth - most(3);
	if (least < NEAR) return false;
	const isBeyond = (axis, at, size) => {
		const middle = along(axis) / depth;
		return Math.abs(at / size * 2 - 1 - middle) > (most(axis) + Math.abs(middle) * most(3)) / least + slack * 2 / size;
	};
	return isBeyond(0, x, width) || isBeyond(1, height - y, height);
}

/** It looks at every piece of a line, which can be thousands, so it makes no objects. */
function distanceToLine(parts, [atX, atY, atZ], camera, x, y, width, height) {
	const { matrix: m, ball, eye } = camera;
	let least = Infinity, nextX = 0, nextY = 0, nextW = 0, isSeen = false;
	const project = i => {
		let px = camera.westOf(parts[i] + atX + eye[0], 0), py = parts[i + 1] + atY, pz = parts[i + 2] + atZ;
		if (ball) {
			const place = ball.bend(px, py, pz);
			isSeen = Boolean(ball.visibility(place));
			[px, py, pz] = place;
		} else isSeen = true;
		nextX = m[0] * px + m[4] * py + m[8] * pz + m[12];
		nextY = m[1] * px + m[5] * py + m[9] * pz + m[13];
		nextW = m[3] * px + m[7] * py + m[11] * pz + m[15];
	};
	for (let i = 0; i < parts.length; i += LINE) {
		const goesOn = i && parts[i] === parts[i - LINE + 3] && parts[i + 1] === parts[i - LINE + 4] && parts[i + 2] === parts[i - LINE + 5];
		if (!goesOn) project(i);
		let ax = nextX, ay = nextY, aw = nextW;
		const isStartSeen = isSeen;
		project(i + 3);
		let bx = nextX, by = nextY, bw = nextW;
		if (!isStartSeen || !isSeen || aw < NEAR && bw < NEAR) continue;
		if (aw < NEAR) {
			const share = (NEAR - aw) / (bw - aw);
			ax += (bx - ax) * share;
			ay += (by - ay) * share;
			aw = NEAR;
		} else if (bw < NEAR) {
			const share = (NEAR - bw) / (aw - bw);
			bx += (ax - bx) * share;
			by += (ay - by) * share;
			bw = NEAR;
		}
		ax = (ax / aw + 1) / 2 * width;
		ay = (1 - ay / aw) / 2 * height;
		const dx = (bx / bw + 1) / 2 * width - ax, dy = (1 - by / bw) / 2 * height - ay;
		const share = Math.min(1, Math.max(0, ((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy || 1)));
		least = Math.min(least, (x - ax - dx * share) ** 2 + (y - ay - dy * share) ** 2);
	}
	return Math.sqrt(least);
}

/** Holes count as outside. */
function isInside(rings, [x, z]) {
	let is = false;
	for (const ring of rings) {
		for (let i = 0, k = ring.length - 1; i < ring.length; k = i++) {
			const [aX, aZ] = ring[k], [bX, bZ] = ring[i];
			if (aZ > z !== bZ > z && x < aX + (z - aZ) / (bZ - aZ) * (bX - aX)) is = !is;
		}
	}
	return is;
}

/** How far an outline is from a point of the screen, where it runs on land as high as at that point. */
function distanceToRings(rings, [x, z], y, [middleX, middleZ], camera, left, top, width, height) {
	let least = Infinity, closest = null;
	for (const ring of rings) {
		for (let i = 0, k = ring.length - 1; i < ring.length; k = i++) {
			const [aX, aZ] = ring[k], dx = ring[i][0] - aX, dz = ring[i][1] - aZ;
			const share = Math.min(1, Math.max(0, ((x - aX) * dx + (z - aZ) * dz) / (dx * dx + dz * dz || 1))), at = [aX + dx * share, aZ + dz * share];
			const away = Math.hypot(at[0] - x, at[1] - z);
			if (away < least) [least, closest] = [away, at];
		}
	}
	const { matrix: m } = camera, [a, b, c] = camera.from(closest[0] + middleX, y + ZERO, closest[1] + middleZ), along = axis => m[axis] * a + m[axis + 4] * b + m[axis + 8] * c + m[axis + 12];
	return along(3) < NEAR ? Infinity : Math.hypot((along(0) / along(3) + 1) / 2 * width - left, (1 - along(1) / along(3)) / 2 * height - top);
}

/** Whether a ray from the eye goes through any of the triangles. */
function isHit(corners, order, at, [rx, ry, rz]) {
	for (let i = 0; i < order.length; i += 3) {
		const a = order[i] * 3, b = order[i + 1] * 3, c = order[i + 2] * 3;
		const ax = corners[a] + at[0], ay = corners[a + 1] + at[1], az = corners[a + 2] + at[2];
		const ux = corners[b] + at[0] - ax, uy = corners[b + 1] + at[1] - ay, uz = corners[b + 2] + at[2] - az;
		const vx = corners[c] + at[0] - ax, vy = corners[c + 1] + at[1] - ay, vz = corners[c + 2] + at[2] - az;
		const px = ry * vz - rz * vy, py = rz * vx - rx * vz, pz = rx * vy - ry * vx;
		const size = ux * px + uy * py + uz * pz;
		if (Math.abs(size) < 1e-9) continue;
		const s = -(ax * px + ay * py + az * pz) / size;
		if (s < 0 || s > 1) continue;
		const qx = -(ay * uz - az * uy), qy = -(az * ux - ax * uz), qz = -(ax * uy - ay * ux);
		const t = (rx * qx + ry * qy + rz * qz) / size;
		if (t >= 0 && s + t <= 1 && vx * qx + vy * qy + vz * qz > 0 === size > 0) return true;
	}
	return false;
}
