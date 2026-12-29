// Players near enough are little people who stand and walk in the city. Here is how each of them looks at the moment;
// figure-painter.js draws them, poses.js says how they hold themselves, and names.js when.
import { DOING, headOf, poseOf, topOf, towards } from './poses.js';
import { roster } from './roster.js';

/** How high a player is in blocks, and how far the bottom of the world lies below 0. */
const HEIGHT = 1.875, BOTTOM = 64;
/** Nobody is drawn smaller than this, in pixels: from a little farther away they would be lost among the houses. */
const LEAST = 40;
/** Who would have to be drawn this many times too large for that is too far away. Who is there already stays a little longer. */
const TOO_LARGE = 5, STAY = 1.1;
/** From above there is only hair to see. That tells nobody who it is, unless they are close. Degrees from straight down. */
const FROM_ABOVE = 30;
/** The white edge around those who are drawn larger, in pixels, and at which size it is all there. */
const EDGE = 1.8, WHOLE_EDGE = 1.4;
/** Faster than this, in blocks a second, nobody walks. */
const FASTEST = 9, STANDING = .2;
/** At this speed the legs are as far apart as they go, in radians. */
const WALKING = 4, WIDEST = .8;
/** How far a leg swings for each block. */
const STRIDE = 1.9;
/** Turning, and beginning and ending to walk, takes about this long, in milliseconds. */
const SOFT = 120;
/** Who goes behind a tree for less than this many milliseconds does not get a pin. */
const UNSURE = 200;
const CIRCLE = 2 * Math.PI;

let painter = null, isLoading = false;

export class Figure {
	/** Where the feet are, with heights as the picture counts them. */
	at = [0, 0, 0];
	/** The way they look, in radians from south to east. */
	turn;
	/** How far the legs are apart, in radians. */
	swing = 0;
	/** How they hold themselves, see poses.js. */
	pose;
	/** How high they are drawn, in blocks and in pixels, and how wide their edge is. */
	height = HEIGHT;
	tall = 0;
	edge = 0;
	/** Whether they are drawn. */
	isNear = false;
	/** Whether something stands before the head. */
	isHidden = false;
	isFollowed = false;
	/** What the graphics chip was asked, see figure-painter.js. */
	question = null;
	/** The pose they are about to have. */
	#goal;
	#walked = 0;
	#reach = 0;
	#steppedAt = null;
	/** Since when it looks as if `isHidden` were wrong. */
	#doubtedSince = null;

	constructor(player) {
		this.player = player;
		this.turn = this.#wanted;
		this.pose = this.#goal = poseOf(player.doing, 0, [0, 0, 0]);
	}

	/** The game counts degrees from south to west. */
	get #wanted() {
		return -this.player.turn * Math.PI / 180;
	}

	/** Goes to where the player is now. */
	step(now) {
		const [x, y, z] = this.player.at(now), last = this.at, passed = now - this.#steppedAt;
		this.at = [x, y + BOTTOM, z];
		if (this.#steppedAt === null || passed > 1000) {
			this.turn = this.#wanted;
			this.#reach = this.swing = 0;
			this.pose = this.#goal = this.#findPose(0);
		} else if (passed > 0) {
			const share = 1 - Math.exp(-passed / SOFT), way = Math.hypot(x - last[0], z - last[2]);
			const speed = way / passed * 1000, isWalking = this.player.doing === DOING.FOOT && speed > STANDING && speed < FASTEST;
			this.#goal = this.#findPose(speed);
			if (this.pose !== this.#goal) this.pose = towards(this.pose, this.#goal, passed);
			this.#reach += ((isWalking ? Math.min(1, speed / WALKING) * WIDEST : 0) - this.#reach) * share;
			if (this.#reach < .01 && !isWalking) this.#reach = 0;
			if (isWalking) this.#walked += way * STRIDE;
			this.swing = Math.sin(this.#walked) * this.#reach;
			const rest = this.#wanted - this.turn, turn = rest - Math.round(rest / CIRCLE) * CIRCLE;
			this.turn += Math.abs(turn) < .01 ? turn : turn * share;
		} else {
			return;
		}
		this.#steppedAt = now;
	}

	#findPose(speed) {
		const { doing, from, to } = this.player;
		return poseOf(doing, speed, to.map((value, i) => value - from[i]));
	}

	/** Whether they are to be no more than a pin, however near the camera is. */
	get isPinOnly() {
		return this.player.doing === DOING.UNTOLD || roster.look.people === false;
	}

	/** Where the middle of the head is, from the feet, in dots of the skin. */
	get head() {
		return headOf(this.pose, this.turn);
	}

	/** How high their highest part is drawn, as a share of `height`. */
	get top() {
		return topOf(this.pose) / 32;
	}

	/** @param high how many pixels a block is high there, seen from the side, or 0 behind the eye, @param lean of the camera */
	see(high, lean) {
		const natural = high * HEIGHT, larger = Math.max(1, LEAST / natural);
		const most = lean < FROM_ABOVE ? 1 : TOO_LARGE;
		this.isNear = high > 0 && !this.isPinOnly && larger <= most * (this.isNear ? STAY : 1);
		this.height = HEIGHT * larger;
		this.tall = natural * larger;
		this.edge = EDGE * (this.isFollowed ? 1 : Math.min(1, (larger - 1) / (WHOLE_EDGE - 1)));
		if (this.isNear) return;
		this.isHidden = false;
		this.#doubtedSince = null;
	}

	/** Hears from the graphics chip whether something stands before them. */
	listen(now) {
		const isSeen = painter?.answer(this);
		if (isSeen === undefined) return;
		if (isSeen !== this.isHidden) {
			this.#doubtedSince = null;
			return;
		}
		this.#doubtedSince ??= now;
		if (now - this.#doubtedSince < UNSURE) return;
		this.isHidden = !isSeen;
		this.#doubtedSince = null;
	}

	/** Whether they will look different in the next picture. */
	get isMoving() {
		return this.player.isGliding(this.#steppedAt) || this.#reach > 0 || this.pose !== this.#goal || Math.abs(Math.sin((this.turn - this.#wanted) / 2)) > .004;
	}

	/** Whether the next picture will look different, or tell more. */
	get isRestless() {
		return this.isNear && (this.isMoving || this.question !== null || this.isInDoubt);
	}

	/** Whether they are large enough for a name to say more than it hides. */
	get isClose() {
		return this.height < HEIGHT * WHOLE_EDGE;
	}

	get isInDoubt() {
		return this.#doubtedSince !== null;
	}

	/** Another picture is needed when this changed. */
	get look() {
		return [...this.at, this.turn, this.swing, ...Object.values(this.pose), this.player.face, this.isFollowed].join();
	}

	leave() {
		if (this.question) painter.forget(this);
	}
}

/** Loads the painter when it is needed for the first time, and says whether it is here. `tell` is called when it is. */
export function canDraw(tell) {
	if (!painter && !isLoading) load(tell);
	return painter !== null;
}

async function load(tell) {
	isLoading = true;
	try {
		const { makeFigurePainter } = await import('./figure-painter.js');
		painter = await makeFigurePainter(view.gl);
		tell();
	} catch (error) {
		// Everybody has a pin instead
		console.warn(error);
	}
}

/** Draws them all. `depth` is what `view.moving` gets. */
export function drawFigures(figures, camera, depth) {
	painter?.draw(figures, camera, depth);
}
