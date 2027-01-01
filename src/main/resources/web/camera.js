// Looks at a place on the ground from a distance, and works out what that means for the picture.
import { Ball, flatUntil, freedomAt, isBall, leanAt, radiusOf, roundness, wayAround } from './globe.js';
import { BOTTOM, GROUND, ROOFS } from './heights.js';
import { TALLEST, widthOf } from './levels.js';
import { touch } from './redraw.js';

/** Where the camera looks between islands, until it has been over one. */
const ISLANDS = 64;
const NEAREST = 12;
/** How far anybody can tilt it, in degrees, when the owner has said nothing else. */
const STEEPEST = 86;
/** Nobody comes farther away than this, and at least so far there is something to see. */
const FARTHEST = 30000, HORIZON = 9000;
/** All of a world fits into the window with this much room to spare. */
const SPARE = 1.15;
/** The same for a world that is a ball by then. */
const BALL_SPARE = 1.1;
/** How near one gets to a pole of a whole planet. At the pole itself all of east and west is one point. */
const POLE = .995;
/** Half of what the lens takes in from top to bottom, in radians. */
const LENS = .42;
/** Below this many degrees the view turns more and more into a flat map. */
const FLAT_BELOW = 40;
/** The camera never tips lower than this on its own to look over a roof. */
const LEAST_PITCH = 20;
/** Whoever flies freely goes no higher above the land than this. */
const HIGHEST_FLIGHT = 1000;
/** A ball larger than the window may slide down, or the place it looks at would go out at the top. In halves of the window. */
const MOST_LIFT = .6;

/** From farther away than this it only goes by heights. The files of real blocks around it would come and go all the time. */
const CLOSE = 300;
/** Whoever stands in a house is hidden by it: so many blocks before them at most, and no more than this share of the way to them. */
const HOUSE = 16, WAY = .5;

/** Where `toScreen` lets the ball put a place. */
const BENT = [0, 0, 0];

const radians = degrees => degrees * Math.PI / 180;

export class Camera {
	#city;
	/** Whether it looks as steeply as wanted, with no building in the way. Then it follows at once. */
	#isFree = true;
	/** Set by view.js: what stands where, see blocks.js. */
	blocks = null;
	/** While somebody flies freely, see free-flight.js. Then x and z are where the camera itself is, and p may go up to 180. */
	flight = null;
	/** Whether it has got used to the height of the land there. */
	isSettled = false;

	/** x and z: the place in the middle. d: the distance in blocks. p: degrees from straight down. r: turn in degrees. */
	constructor(city) {
		this.#city = city;
		this.home();
	}

	/** Goes where the open world is looked at first. */
	home() {
		const { sea, kind } = this.#city.about;
		this.flight = null;
		this.isSettled = false;
		[this.x, this.z, this.d, this.p, this.r] = homeOf(this.#city.about);
		// Without another wish the page opens with all of the ball
		const { radius, start } = this.#city.about;
		if (isBall(this.#city.about) && start[2] >= radius * 2) this.d = this.farthest;
		this.y = kind === 'floating' ? ISLANDS : sea + 3;
		/** How high the land lies there, also while it looks at something above that. */
		this.land = this.y;
		/** The height of what it looks at when that is above the ground, or null. */
		this.lookUp = null;
		/** The pitch it really has: it looks more steeply where a building would be in the way. */
		this.shownPitch = undefined;
	}

	/** The distance from which all of the open world is in the picture. There is nothing to see from farther away. */
	get farthest() {
		const { about } = this.#city, narrow = Math.min(1, innerWidth / innerHeight);
		if (isBall(about)) return radiusOf(about) * BALL_SPARE / Math.tan(LENS) / narrow;
		const most = about.half ? Math.max(about.half[1], about.half[0] * innerHeight / innerWidth) : about.radius / narrow;
		const wanted = about.farthest ? Math.max(NEAREST, distanceFor(about.farthest)) : Infinity;
		return Math.min(FARTHEST, most * SPARE / Math.tan(LENS), wanted);
	}

	/** The distance nearest to this one that the camera may have. */
	reachable(distance) {
		const { nearest } = this.#city.about;
		return Math.min(this.farthest, Math.max(NEAREST, nearest ? distanceFor(nearest) : 0, distance));
	}

	/** How far it may lean, in degrees. */
	get steepest() {
		return this.#city.about.steepest ?? STEEPEST;
	}

	/** Whether anybody may fly freely. That knows no limits, so not where the owner has set some to how one looks. */
	get mayFly() {
		const { hide, nearest, steepest } = this.#city.about;
		return !this.isOnlyFlat && !nearest && steepest === undefined && !hide?.includes('free-flight');
	}

	/** So far above the land one may fly. The world has to be flat there. */
	get highest() {
		return Math.min(HIGHEST_FLIGHT, this.farthest, flatUntil(this, this.#city.about));
	}

	/** The nearest place of the open world to which the camera may go from its distance, or so many blocks beside the world. */
	within(x, wantedZ, more = 0) {
		const { middle, globe } = this.#city.about, radius = this.#city.about.radius + more, half = this.#city.about.half?.map(wide => wide + more);
		const most = (half?.[1] ?? radius) * freedomAt(this, this.#city.about);
		const z = Math.min(middle[1] + most, Math.max(middle[1] - most, wantedZ)), [dx, dz] = [x - middle[0], z - middle[1]];
		if (half) {
			const [wide, long] = half, inside = (value, most) => Math.min(most, Math.max(-most, value));
			return [globe === 'whole' ? this.nearest(x, middle[0]) : middle[0] + inside(dx, wide),
				middle[1] + inside(dz, globe === 'whole' ? long * POLE : long)];
		}
		const share = Math.min(1, radius / Math.hypot(dx, dz));
		return share < 1 ? [middle[0] + dx * share, middle[1] + dz * share] : [x, z];
	}

	/** The nearest turn that the camera may have at its distance. All of a ball has north on top. */
	turnWithin(r) {
		const free = freedomAt(this, this.#city.about), most = 180 * free, turn = ((r + 180) % 360 + 360) % 360 - 180;
		return free === 1 ? r : Math.min(most, Math.max(-most, turn));
	}

	/** Whether it is so far from a ball that it may not go everywhere. */
	get isHeld() {
		return freedomAt(this, this.#city.about) < 1;
	}

	/** Nobody gets lost in the sea around the world, and nobody tilts a map that is only flat. */
	keepInside() {
		if (this.flight) return this.flight.keepInside();
		[this.x, this.z] = this.within(this.x, this.z);
		this.d = this.reachable(this.d);
		this.p = Math.min(this.p, this.steepest);
		this.r = this.turnWithin(this.r);
		if (this.isOnlyFlat) this.p = this.r = 0;
	}

	/** Follows the ground, and stays above ground and roofs. */
	stand(dt) {
		if (this.flight) {
			this.#city.heights.keepAround([[this.#onMap(this.x), this.z], [this.#onMap(this.x), this.z]]);
			return this.flight.stand(dt);
		}
		const [backX, backZ] = this.#behind(this.shownPitch ?? this.p);
		this.#city.heights.keepAround([[this.x, this.z], [this.#onMap(backX), backZ]]);
		// All of a ball does not come closer and go away again with each hill that spins by
		const { sea } = this.#city.about, free = freedomAt(this, this.#city.about);
		const heightOver = floor => sea + (floor - sea) * free + 2, floor = this.#floor();
		const land = heightOver(floor), ground = heightOver(Math.max(floor, this.lookUp ?? BOTTOM));
		const isFirst = this.shownPitch === undefined;
		if (Math.abs(ground - this.y) > .05 || Math.abs(land - this.land) > .05) {
			const share = isFirst ? 1 : 1 - Math.exp(-dt / 250);
			this.isSettled = false;
			this.y += (ground - this.y) * share;
			this.land += (land - this.land) * share;
			touch();
		} else {
			this.isSettled = this.#city.heights.at(this.x, this.z, GROUND) !== null;
		}
		const pitch = this.#freePitch();
		if (isFirst || this.#isFree && pitch === this.p) {
			this.shownPitch = pitch;
		} else if (Math.abs(pitch - this.shownPitch) > .02) {
			// Quickly out of a building, slowly back
			this.shownPitch += (pitch - this.shownPitch) * (1 - Math.exp(-dt / (pitch < this.shownPitch ? 70 : 260)));
			touch();
		} else {
			this.shownPitch = pitch;
		}
		if (this.p < LEAST_PITCH) this.shownPitch = this.p;
		this.#isFree = this.shownPitch === this.p;
	}

	#floor() {
		const { kind, sea } = this.#city.about, height = this.#city.heights.at(this.x, this.z, GROUND);
		// Stays as high as it is until that is here
		if (height === null) return this.land - 2;
		// Between islands there is nothing to stand on: stays as high as it is
		if (kind === 'floating') return height > BOTTOM ? height : this.land - 2;
		return Math.max(sea - 1, height);
	}

	/** Over which block it stands when it looks down so steeply. */
	#behind(degrees) {
		const back = Math.sin(radians(degrees)) * this.d, turn = radians(this.r);
		return [this.x - back * Math.sin(turn), this.z + back * Math.cos(turn)];
	}

	/** The lean with which no building is in the way. */
	#freePitch() {
		let pitch = this.p;
		while (pitch > LEAST_PITCH && this.#isBlocked(pitch)) pitch -= 2;
		if (pitch === this.p || this.d > CLOSE || this.lookUp === null) return pitch;
		return this.#pitchThatSees(pitch);
	}

	/**
	 * Heights alone cannot tell a ship in the air from a tower, and from above both hide whoever the camera follows. So it leans as wanted if
	 * it sees them that way, and otherwise goes up only as far as it has to. When a roof right above them hides them, that is no reason to go up.
	 */
	#pitchThatSees(safe) {
		const head = [this.#onMap(this.x), this.y - .5, this.z];
		let best = safe;
		for (let pitch = this.p; pitch > safe; pitch -= 2) {
			const left = this.blocks.leftBehind(this.#eyeAt(pitch), head);
			if (left === 0) return pitch;
			if (left === null || left === undefined) return safe;
			if (left <= Math.min(HOUSE, this.d * WAY) && best === safe) best = pitch;
		}
		return best;
	}

	/** Where it is when it looks down so steeply. */
	#eyeAt(degrees) {
		const pitch = radians(degrees), turn = radians(this.r), reach = this.#reachAt(degrees), back = Math.sin(pitch) * reach;
		return [this.#onMap(this.x - back * Math.sin(turn)), this.y + Math.cos(pitch) * reach, this.z + back * Math.cos(turn)];
	}

	#isBlocked(degrees) {
		const pitch = radians(degrees), [x, z] = this.#behind(degrees);
		const lowest = Math.max(this.#groundAround(x, z) + 5, this.#city.heights.atLeast(this.#onMap(x), z, ROOFS) + 3);
		return this.y + Math.cos(pitch) * this.d < lowest;
	}

	#groundAround(x, z) {
		return Math.max(BOTTOM, ...[[0, 0], [-6, 0], [6, 0], [0, -6], [0, 6]].map(([dx, dz]) =>
			this.#city.heights.atLeast(this.#onMap(x + dx), z + dz, GROUND)));
	}

	/** Seen from straight above, the camera goes far away and zooms in, so that towers do not lean. */
	#reachAt(degrees) {
		const angled = Math.min(1, degrees / FLAT_BELOW), away = Math.max(this.d * (12 - 9 * roundness(this, this.#city.about)), 900);
		return away + (this.d - away) * angled * angled * (3 - 2 * angled);
	}

	/** Works out the matrix, and what lies in the picture. Heights in here are counted from the bottom of the world. */
	aim(width, height) {
		const { flight } = this, degrees = flight ? this.p : (this.shownPitch ?? this.p) * leanAt(this, this.#city.about), pitch = radians(degrees), turn = radians(this.r);
		this.reach = flight?.reach ?? this.#reachAt(degrees);
		this.zoom = this.reach / this.d / Math.tan(LENS);
		/** From how far away the colour of the sky covers more and more. */
		this.fogFrom = Math.max(2600, this.reach * 1.7) * (this.#city.about.haze ?? 100) / 100;
		/** How many degrees it leans in the picture, and how many blocks lie in a pixel in the middle of the picture. */
		this.lean = degrees;
		this.blocksPerPixel = 2 * this.d * Math.tan(LENS) / height;
		const near = Math.max(flight ? .2 : .4, this.d * (flight ? .005 : .02), (this.reach - this.d) * .9 - 320);
		const far = Math.max(HORIZON, this.d * 6) + this.reach;

		const back = [Math.sin(pitch) * -Math.sin(turn), Math.cos(pitch), Math.sin(pitch) * Math.cos(turn)];
		const right = [Math.cos(turn), 0, Math.sin(turn)];
		const up = [back[1] * right[2] - back[2] * right[1], back[2] * right[0] - back[0] * right[2],
			back[0] * right[1] - back[1] * right[0]];
		Object.assign(this, { near, far, back, right, up, forward: [Math.sin(turn), 0, -Math.cos(turn)] });

		const eye = flight?.eyeOf(back) ?? [this.x + back[0] * this.reach, this.y - BOTTOM + back[1] * this.reach, this.z + back[2] * this.reach];
		if (!flight) eye[1] = Math.max(eye[1], this.#city.heights.atLeast(this.#onMap(eye[0]), eye[2], GROUND) - BOTTOM + 3);
		this.eye = eye;
		/** The world as a ball, or null while it is flat. */
		this.ball = flight ? null : Ball.of(this, this.#city.about, this.#city.about.sea + 61, eye);

		// Everything is drawn relative to the eye, so the matrix only turns and projects
		const lens = [this.zoom * height / width, 0, 0, 0, 0, this.zoom, 0, 0,
			0, 0, (far + near) / (near - far), -1, 0, 0, 2 * far * near / (near - far), 0];
		const turned = [right[0], up[0], back[0], 0, right[1], up[1], back[1], 0, right[2], up[2], back[2], 0, 0, 0, 0, 1];
		this.matrix = multiply(lens, turned);
		/** How far the picture is moved up, in halves of the window. */
		this.lift = this.ball ? this.#liftOf(this.ball) : 0;
		for (let i = 0; i < 16; i += 4) this.matrix[i + 1] += this.lift * this.matrix[i + 3];
		this.edges = this.#edges(1);
		/** The same with some room around, for loading what may come into the picture next. */
		this.wideEdges = this.#edges(.6);
	}

	/**
	 * Keeps the middle of the ball in the middle of the window, or it would slide down when the camera leans. It begins with nothing,
	 * as the middle of a world that is nearly flat is far below: a small share of that would already let the picture hop.
	 */
	#liftOf({ centre: [x, y, z], amount }) {
		const along = row => this.matrix[row] * x + this.matrix[row + 4] * y + this.matrix[row + 8] * z;
		return Math.min(MOST_LIFT, -amount * amount * along(1) / along(3));
	}

	/** The four sides of the picture as planes: a point is inside when its product with all of them is above 0. */
	#edges(across, along = across) {
		const row = i => [0, 1, 2, 3].map(j => this.matrix[j * 4 + i]);
		const w = row(3);
		return [row(0), row(0).map(v => -v), row(1), row(1).map(v => -v)].map((side, k) => side.map((v, i) => w[i] + v * (k < 2 ? across : along)));
	}

	/** The same with so many pixels of the page more on each side. */
	edgesBeyond(pixels) {
		return this.#edges(innerWidth / (innerWidth + 2 * pixels), innerHeight / (innerHeight + 2 * pixels));
	}

	/** Whether any of a box may be in the picture. Its corner is relative to the eye. */
	sees(x, y, z, size, height, edges = this.edges) {
		if (this.ball) {
			// A ball around the box, as the box is bent
			const [a, b, c] = this.ball.bend(x + size / 2, y + height / 2, z + size / 2), wide = Math.hypot(size, size, height) / 2 * 1.1;
			if (this.ball.hides(a, b, c, wide)) return false;
			return edges.every(e => e[0] * a + e[1] * b + e[2] * c + e[3] > -wide * Math.hypot(e[0], e[1], e[2]));
		}
		return edges.every(e => e[0] * (e[0] > 0 ? x + size : x) + e[1] * (e[1] > 0 ? y + height : y)
			+ e[2] * (e[2] > 0 ? z + size : z) + e[3] > 0);
	}

	get isOnlyFlat() {
		return Boolean(this.#city.about.onlyFlat);
	}

	get isPlanet() {
		return this.#city.about.globe === 'whole';
	}

	/** The same x, but so many times around a whole planet that it is as near as can be to another one. */
	nearest(x, to = this.x) {
		const around = wayAround(this.#city.about);
		return around ? x - Math.round((x - to) / around) * around : x;
	}

	/** Only there are its heights known. */
	#onMap(x) {
		return this.nearest(x, this.#city.about.middle[0]);
	}

	/** Where something that begins at an x and is so wide lies, relative to the eye: on that side of a planet that is nearer. */
	westOf(x, width) {
		return this.nearest(x + width / 2) - width / 2 - this.eye[0];
	}

	/** Where a place is relative to the eye. Its height counts from the bottom of the world. */
	from(x, y, z) {
		const [a, b, c] = [this.westOf(x, 0), y - this.eye[1], z - this.eye[2]];
		return this.ball ? this.ball.bend(a, b, c) : [a, b, c];
	}

	/**
	 * Where a place is in the window: { left, top, depth, seen, far }. Behind the eye `depth` is below 0. `seen` goes from 1 to 0
	 * where it disappears behind the edge of the ball, and `far` is how far away it is.
	 *
	 * @param at gets the answer. Whoever asks for thousands in each picture uses the same one again
	 */
	toScreen(x, y, z, width = innerWidth, height = innerHeight, at = {}) {
		const m = this.matrix;
		let a = this.westOf(x, 0), b = y - this.eye[1], c = z - this.eye[2];
		at.seen = 1;
		if (this.ball) {
			this.ball.bend(a, b, c, BENT);
			at.seen = this.ball.visibility(BENT);
			[a, b, c] = BENT;
		}
		at.depth = m[3] * a + m[7] * b + m[11] * c + m[15];
		at.left = ((m[0] * a + m[4] * b + m[8] * c + m[12]) / at.depth + 1) / 2 * width;
		at.top = (1 - (m[1] * a + m[5] * b + m[9] * c + m[13]) / at.depth) / 2 * height;
		at.far = Math.sqrt(a * a + b * b + c * c);
		return at;
	}

	/** Whether a piece is in the picture, or just outside of it. */
	isBeside({ level, x, z }) {
		const width = widthOf(level);
		return this.isSquareBeside(x * width, z * width, width);
	}

	/** The same for any square of the land, by its corner in the north-west. */
	isSquareBeside(west, north, width) {
		return this.seesSquare(west, north, width, this.wideEdges);
	}

	/** Whether anything within so many blocks of a straight way may lie inside these edges. Its ends are relative to the eye. */
	isWayInside(ends, around, edges) {
		return edges.every(e => ends.some(([a, b, c]) => e[0] * a + e[1] * b + e[2] * c + e[3] > -around * Math.hypot(e[0], e[1], e[2])));
	}

	seesSquare(west, north, width, edges = this.edges) {
		return this.sees(this.westOf(west, width), -this.eye[1], north - this.eye[2], width, TALLEST, edges);
	}

	/** The direction from the eye through a point of the picture. */
	rayAt(px, py, width, height) {
		const a = (px / width * 2 - 1) * width / height / this.zoom, b = (1 - py / height * 2 - this.lift) / this.zoom;
		return [0, 1, 2].map(i => this.right[i] * a + this.up[i] * b - this.back[i]);
	}

	/** The place on the ground under a point of the picture. Null in the sky. */
	groundAt(px, py, width, height) {
		const ray = this.rayAt(px, py, width, height);
		if (this.ball) {
			const at = this.ball.meet(ray, this.y - BOTTOM - this.#city.about.sea - 61);
			return at && [this.eye[0] + at[0], this.eye[2] + at[1]];
		}
		if (ray[1] > -.05) return null;
		const far = (this.y - BOTTOM - this.eye[1]) / ray[1];
		return [this.eye[0] + ray[0] * far, this.eye[2] + ray[2] * far];
	}
}

function multiply(a, b) {
	const out = new Float64Array(16);
	for (let i = 0; i < 4; i++) {
		for (let j = 0; j < 4; j++) {
			for (let k = 0; k < 4; k++) out[j * 4 + i] += a[k * 4 + i] * b[j * 4 + k];
		}
	}
	return out;
}
