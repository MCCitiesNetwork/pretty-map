// Finds out how much detail this computer can draw smoothly, and remembers it for the next visit.
import { forGood } from './keep.js';
import { touch } from './redraw.js';

/** Under these names the browser remembers steps: without and with something painted over the map. Those for low detail are others. */
const KEYS = { usual: ['sharpness', 'sharpness-painted'], low: ['sharpness-low', 'sharpness-low-painted'] };
/**
 * From the best to the least. `blocks` is how far real blocks reach, in pieces. `cells` is how far everything coarser
 * reaches, in widths of its own pieces. `density` is how many pixels the picture has per point of the page: fewer help
 * when the graphics chip is slow at filling them, the others when it is slow at everything else. `points` is how many
 * points make a pixel at the edges: 2 instead of 4 hardly shows, so that goes first.
 */
const step = (blocks, cells, density, points = 2) => ({ blocks, cells, density, points });
const STEPS = [step(10, 8, 2, 4), step(8, 8, 2, 4), step(6.25, 8, 2, 4), step(5, 7, 2, 4), step(4, 6, 2, 4), step(4, 6, 2), step(4, 5, 2), step(4, 4, 2), step(3.4, 4, 2), step(3, 4, 1.5),
	step(2.5, 4, 1.5), step(2, 4, 1.25), step(2, 4, 1), step(1.5, 3, 1), step(1.5, 2, .75), step(1, 1.5, .5)];
/** Pictures with more pixels than this begin with fewer points: old computers can have large screens. */
const MANY_PIXELS = 6e6;
const START = 4, MOST_ON_PHONES = { blocks: 2, cells: 6 };
/** The most for whoever has set low detail, to save what goes over the line. */
const MOST_WHEN_LOW = { blocks: 2, cells: 4 };
/** Milliseconds between two looks, and the fewest frames that say anything. */
const LOOK_EVERY = 500, FEWEST = 4;
/** Until the first picture is complete, but no longer than this, a low frame rate says nothing. */
const SETTLED = 10_000;
/** Shares of the frames that the screen can show. */
const SMOOTH = .93, POOR = .75;
/** Below these shares it goes down several steps at once. */
const LEAPS = [[.15, 4], [.4, 2], [1, 1]];
/** Below this share of the frames that were possible before, the screen or the battery has a new limit. */
const CAPPED = .7;
/** Nobody needs more frames per second than this, even if the screen can show them. */
const ENOUGH = 60;

export class Sharpness {
	#kind;
	#steps;
	#at;
	#best = 0;
	#frames = 0;
	/** When the frames that are counted now began. Null while nothing is drawn. */
	#since = null;
	#slow = 0;
	#quick = 0;
	#isSettled = false;
	/** The frames per second of the page while it rests: some screens and batteries allow only 30. */
	#possible = ENOUGH;
	#restFrames = 0;
	#restSince = 0;
	/** The step at the last rest, and the one that was remembered then. */
	#rested;
	#fixed = null;
	#isPainted = false;
	/** The step and the best one of the picture without what is painted over it, or with it: of whichever is not on show. */
	#other = null;
	framesPerSecond = 0;

	/** @param kind of detail that the owner of the server wants */
	constructor(kind) {
		this.begin(kind);
	}

	/** Starts anew when that is another one than now. */
	begin(kind = 'usual') {
		if (kind === this.#kind) return;
		const isPainted = this.#isPainted;
		this.#kind = kind;
		this.#isPainted = false;
		this.#other = null;
		this.#best = 0;
		const { blocks: most, cells } = kind === 'low' ? MOST_WHEN_LOW : matchMedia('(pointer: coarse)').matches ? MOST_ON_PHONES : STEPS[0];
		const wanted = +(new URLSearchParams(location.search).get('sharp') ?? most);
		this.#steps = stepsFor(Math.min(wanted, most), cells);
		const kept = forGood.get(KEYS[kind][0]), pixels = innerWidth * innerHeight * Math.min(devicePixelRatio, 2) ** 2;
		const start = this.#steps.findIndex(({ blocks, points }) => blocks <= START && (pixels < MANY_PIXELS || points < 4));
		this.#at = Math.min(this.#steps.length - 1, kept === null ? Math.max(0, start) : +kept);
		// What was too much last time is tried again once, one step at a time
		if (kept !== null) this.#best = Math.max(0, this.#at - 1);
		this.#rested = [this.#at, this.#best];
		this.paintOver(isPainted);
	}

	/** What to draw now: { blocks, cells, density }. */
	get detail() {
		return this.#fixed ?? this.#steps[this.#at];
	}

	/** The night and heights take time as well, and come and go. They must not cost any detail of the picture without them. */
	paintOver(isPainted) {
		if (isPainted === this.#isPainted) return;
		const now = [this.#at, this.#best], kept = forGood.get(KEYS[this.#kind][1]);
		// What is painted over begins with what was enough the last time, or with as much detail as without it
		this.#other ??= kept === null ? now : [Math.min(this.#steps.length - 1, +kept), Math.max(0, kept - 1)];
		[this.#at, this.#best] = this.#other;
		this.#other = now;
		this.#isPainted = isPainted;
		this.#rested = [this.#at, this.#best];
		this.#slow = this.#quick = 0;
		this.pause();
	}

	/** For measuring. */
	fix(value) {
		this.#fixed = { ...STEPS[0], blocks: value };
	}

	/** Nothing was drawn. Shows how many frames there could be. */
	rest(now) {
		this.#since = null;
		if (!this.#restSince) this.#restSince = now;
		this.#restFrames++;
		if (now - this.#restSince < LOOK_EVERY) return;
		const possible = Math.min(ENOUGH, (this.#restFrames - 1) * 1000 / (now - this.#restSince));
		// The battery allows fewer frames since the last rest. That looked like a slow computer, so what it cost comes back
		if (possible < this.#possible * CAPPED && this.#at > this.#rested[0]) {
			[this.#at, this.#best] = this.#rested;
			this.#remember();
			touch();
		}
		this.#possible = possible;
		this.#rested = [this.#at, this.#best];
		this.#restSince = this.#restFrames = 0;
	}

	/** Something was drawn that says nothing about how fast the city is. */
	pause() {
		this.#since = null;
		this.#restSince = this.#restFrames = 0;
	}

	count(now, isLoading) {
		this.#restSince = this.#restFrames = 0;
		this.#isSettled ||= !isLoading || now > SETTLED;
		if (this.#since === null) {
			this.#since = now;
			this.#frames = 0;
			return;
		}
		this.#frames++;
		if (now - this.#since <= LOOK_EVERY || this.#frames < FEWEST) return;
		this.framesPerSecond = Math.round(this.#frames * 1000 / (now - this.#since));
		if (this.#isSettled && this.#fixed === null) this.#adapt(isLoading);
		this.#frames = 0;
		this.#since = now;
	}

	#adapt(isLoading) {
		const share = this.framesPerSecond / this.#possible;
		const { blocks, cells } = this.detail, next = this.#steps[this.#at + 1];
		// Every missing frame counts while there is plenty of detail, or while fewer pixels may help
		const isCheap = blocks > 3 || next?.blocks === blocks && next.cells === cells;
		this.#slow = share < (isCheap ? SMOOTH : POOR) ? this.#slow + 1 : 0;
		this.#quick = share > SMOOTH && !isLoading ? this.#quick + 1 : 0;
		if (this.#slow > 1) {
			const [, leap] = LEAPS.find(([below]) => share < below) ?? LEAPS.at(-1);
			this.#at = this.#best = Math.min(this.#steps.length - 1, this.#at + leap);
			this.#slow = 0;
			this.#remember();
		} else if (this.#quick > 5 && this.#at > this.#best) {
			this.#at--;
			this.#quick = 0;
			if (this.#at === this.#best) this.#remember();
		}
	}

	#remember() {
		forGood.set(KEYS[this.#kind][+this.#isPainted], this.#at);
	}
}

/** Leaves out steps that make no difference on this screen. */
function stepsFor(most, mostCells) {
	const seen = new Set();
	return STEPS.map(({ blocks, cells, density, points }) =>
		step(Math.min(blocks, most), Math.min(cells, mostCells), Math.min(density, devicePixelRatio), points))
		.filter(each => {
			const look = Object.values(each).join(), isNew = !seen.has(look);
			seen.add(look);
			return isNew;
		});
}
