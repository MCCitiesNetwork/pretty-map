// Finds out how much detail this computer can draw smoothly, and remembers it for the next visit.
import { forGood } from './keep.js';
import { touch } from './redraw.js';

/** Under these names the browser remembers steps: without and with something painted over the map. Those for low detail are others. */
const KEYS = { usual: ['sharpness', 'sharpness-painted'], low: ['sharpness-low', 'sharpness-low-painted'] };
/** With this behind the name: more than that step was tried, and was too much. */
const LIMIT = '-limit';
/** The graphics chip that all of these are for. */
const CHIP = 'sharpness-chip';
/**
 * How often it began anew because of another chip, and the most times. Some browsers make up another name again and again, and
 * some computers have two chips. A slow one would stutter in each visit.
 */
const ANEW = 'sharpness-anew', MOST_ANEW = 3;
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
/** After so many milliseconds without any frame the page slept, or was not to be seen. */
const ASLEEP = 200;
/** After more slow or smooth looks than this, one after the other, there is less or more detail. */
const SLOW_LOOKS = 1, SMOOTH_LOOKS = 5;
/** So many milliseconds after the last slow look more detail is tried again, once: maybe a game kept the graphics chip busy. */
const AGAIN = 15_000;
/** Until the first picture is complete, but no longer than this, a low frame rate says nothing. */
const SETTLED = 10_000;
/** Shares of the frames that the screen can show. */
const SMOOTH = .93, POOR = .75;
/** Below these shares it goes down several steps at once. */
const LEAPS = [[.15, 4], [.4, 2], [1, 1]];
/** Below this share of the frames that were possible before, the screen or the battery has a new limit. */
const CAPPED = .7;
/** Many more frames than were possible at the last rest count after so many looks in a row: uneven frames look like that now and then. */
const SURE = 6;
/** Nobody needs more frames per second than this, even if the screen can show them. */
const ENOUGH = 60;
/** No screen and no battery allows fewer. With less than this at rest something else keeps the chip busy, such as a game. */
const BUSY = 20;

export class Sharpness {
	#kind;
	#steps;
	#at;
	/** Nothing better than this step is tried, until all of them are tried once more or the page opens again. */
	#best = 0;
	#mayTryAgain = true;
	/** Until that was smooth. When it is not, the chip may still be busy, which is no limit for the next visit. */
	#isTrying = false;
	/** The best step that was smooth for a while in this visit. */
	#proven = Infinity;
	#slowAt = 0;
	#hasClimbed = false;
	#frames = 0;
	/** When the frames that are counted now began. Null while nothing is drawn. */
	#since = null;
	#slow = 0;
	#quick = 0;
	#isSettled = false;
	/** The frames per second of the page while it rests: some screens and batteries allow only 30. */
	#possible = ENOUGH;
	#resting = new Pace();
	/** The same while only people move in the picture, which takes time as well. */
	#stirring = new Pace();
	/** The same while the city is drawn. */
	#drawing = new Pace();
	#stirredAt = -Infinity;
	/** So many looks in a row had many more frames than are possible: while the city was drawn, and while only people moved. */
	#more = { drawn: 0, stirred: 0 };
	/** The step and the best one at the last rest, and whether a limit was known then. */
	#rested;
	#fixed = null;
	#isPainted = false;
	/** The state of the picture without what is painted over it, or with it: of whichever is not on show. */
	#other = null;
	framesPerSecond = 0;

	/**
	 * @param kind of detail that the owner of the server wants
	 * @param chip name of the graphics chip. With another one than the last time, such as after somebody switched on graphics
	 *             acceleration, what was enough then says nothing. Without a name it counts all the same.
	 */
	constructor(kind, chip) {
		const known = forGood.get(CHIP), times = +forGood.get(ANEW) || 0;
		if (chip && known && known !== chip && times < MOST_ANEW) {
			Object.values(KEYS).flat().forEach(key => [key, key + LIMIT].forEach(forGood.remove));
			forGood.set(ANEW, times + 1);
		}
		if (chip && known !== chip) forGood.set(CHIP, chip);
		this.begin(kind);
	}

	/** Starts anew when that is another one than now. */
	begin(kind = 'usual') {
		if (kind === this.#kind) return;
		const isPainted = this.#isPainted;
		this.#kind = kind;
		this.#isPainted = false;
		this.#other = null;
		const { blocks: most, cells } = kind === 'low' ? MOST_WHEN_LOW : matchMedia('(pointer: coarse)').matches ? MOST_ON_PHONES : STEPS[0];
		const wanted = +(new URLSearchParams(location.search).get('sharp') ?? most);
		this.#steps = stepsFor(Math.min(wanted, most), cells);
		const kept = this.#kept, pixels = innerWidth * innerHeight * Math.min(devicePixelRatio, 2) ** 2;
		const start = this.#steps.findIndex(({ blocks, points }) => blocks <= START && (pixels < MANY_PIXELS || points < 4));
		this.#startAt(kept ?? Math.max(0, start));
		this.paintOver(isPainted);
	}

	/** What to draw now: { blocks, cells, density }. */
	get detail() {
		return this.#fixed ?? this.#steps[this.#at];
	}

	/** The night and heights take time as well, and come and go. They must not cost any detail of the picture without them. */
	paintOver(isPainted) {
		if (isPainted === this.#isPainted) return;
		const now = [this.#at, this.#best, this.#hasClimbed, this.#mayTryAgain, this.#proven], other = this.#other;
		this.#isPainted = isPainted;
		this.#other = now;
		// What is painted over begins with what was enough the last time, or with as much detail as without it
		this.#startAt(this.#kept ?? this.#at);
		if (other) [this.#at, this.#best, this.#hasClimbed, this.#mayTryAgain, this.#proven] = other;
		else if (this.#kept === null) {
			this.#best = now[1];
			this.#mayTryAgain &&= !this.#best;
		}
		this.#noteRest();
		this.pause();
	}

	/** For measuring. */
	fix(value) {
		this.#fixed = { ...STEPS[0], blocks: value };
	}

	/** Nothing was drawn. Shows how many frames there could be. */
	rest(now) {
		this.#since = null;
		const possible = this.#resting.tick(now);
		if (!possible) return;
		// The battery allows fewer frames since the last rest. That looked like a slow computer, so what it cost comes back
		if (possible < this.#possible * CAPPED) {
			const { at, best, isLimited } = this.#rested;
			if (!isLimited) forGood.remove(this.#key + LIMIT);
			if (this.#at > at) {
				[this.#at, this.#best] = [at, best];
				this.#remember();
				touch();
			}
		}
		this.#possible = possible;
		this.#more = { drawn: 0, stirred: 0 };
		this.#noteRest();
	}

	/** Only what moves in front of the city was drawn. */
	stir(now) {
		this.#since = null;
		this.#resting.stop();
		this.#stirredAt = now;
		this.#lookAtStirred(now);
	}

	/** Drawing people may take long as well, but there can be at least as many frames as they get. */
	#lookAtStirred(now) {
		const possible = this.#stirring.tick(now);
		if (!possible || possible < this.#possible * CAPPED) return;
		if (!this.#allowsMore('stirred', possible, this.#stirring)) this.#noteRest();
	}

	/**
	 * At the last rest something else kept the chip busy, such as a game, or a battery allowed fewer frames. There may be no other rest for a
	 * long time. Returns whether there are many more now.
	 */
	#allowsMore(how, frames, { usual }) {
		const isMore = frames * CAPPED > this.#possible;
		this.#more[how] = isMore ? this.#more[how] + 1 : 0;
		if (this.#more[how] < SURE) return isMore;
		// What was tried since then only looked smooth
		this.#at = Math.max(this.#at, this.#rested.at);
		// A few long frames among them are the fault of the chip, and not of the screen
		this.#possible = Math.max(frames, usual);
		this.#more = { drawn: 0, stirred: 0 };
		return isMore;
	}

	/** Something was drawn that says nothing about how fast the city is. */
	pause() {
		this.#since = null;
		this.#resting.stop();
		this.#stirring.stop();
	}

	count(now, isLoading) {
		this.#resting.stop();
		// Among pictures where only people move there are whole ones now and then, and without those no look would ever be long enough
		if (now - this.#stirredAt < ASLEEP) this.#lookAtStirred(now);
		else this.#stirring.stop();
		const possible = this.#drawing.tick(now);
		if (possible) this.#allowsMore('drawn', possible, this.#drawing);
		this.#isSettled ||= !isLoading || now > SETTLED;
		if (this.#since === null) {
			this.#since = now;
			this.#frames = 0;
			return;
		}
		this.#frames++;
		if (now - this.#since <= LOOK_EVERY || this.#frames < FEWEST) return;
		this.framesPerSecond = Math.round(this.#frames * 1000 / (now - this.#since));
		if (this.#isSettled && this.#fixed === null) this.#adapt(now, isLoading);
		this.#frames = 0;
		this.#since = now;
	}

	#adapt(now, isLoading) {
		const share = this.framesPerSecond / this.#possible;
		const { blocks, cells } = this.detail, next = this.#steps[this.#at + 1];
		// Every missing frame counts while there is plenty of detail, or while fewer pixels may help
		const isCheap = blocks > 3 || next?.blocks === blocks && next.cells === cells;
		this.#slow = share < (isCheap ? SMOOTH : POOR) ? this.#slow + 1 : 0;
		this.#quick = share > SMOOTH && !isLoading && this.#possible > BUSY ? this.#quick + 1 : 0;
		if (this.#slow) this.#slowAt = now;
		if (this.#slow > SLOW_LOOKS) {
			const [, leap] = LEAPS.find(([below]) => share < below) ?? LEAPS.at(-1);
			this.#at = this.#best = Math.min(this.#steps.length - 1, this.#at + leap);
			this.#slow = 0;
			this.#remember();
			if (this.#hasClimbed && !this.#isTrying) forGood.set(this.#key + LIMIT, 1);
			this.#hasClimbed = this.#isTrying = false;
		} else if (this.#quick > SMOOTH_LOOKS) {
			this.#quick = 0;
			this.#isTrying = false;
			if (this.#at === this.#best && this.#best && this.#mayTryAgain && now - this.#slowAt > AGAIN) {
				this.#best = 0;
				this.#mayTryAgain = false;
				this.#isTrying = true;
				// Back at once to what was smooth before, and from there on step by step
				if (this.#proven < this.#at) {
					this.#at = this.#proven;
					this.#hasClimbed = true;
					return;
				}
			}
			this.#proven = Math.min(this.#proven, this.#at);
			if (this.#at > this.#best) {
				this.#at--;
				this.#hasClimbed = true;
			} else if (this.#hasClimbed) forGood.remove(this.#key + LIMIT);
		} else if (this.#quick) {
			// Smooth once is enough to begin with it the next time, as many visits are short
			this.#remember();
		}
	}

	get #key() {
		return KEYS[this.#kind][+this.#isPainted];
	}

	/** The step that was enough the last time. Null when there is none, or something that this page never wrote. */
	get #kept() {
		const kept = forGood.get(this.#key);
		return /^\d+$/.test(kept) ? Math.min(this.#steps.length - 1, +kept) : null;
	}

	get #isLimited() {
		return forGood.get(this.#key + LIMIT) !== null;
	}

	/**
	 * Finds the best step to try in this visit as well. A computer that was only busy, or got quicker, climbs as far as it can. One
	 * that has found its limit tries a single step: easy places would let it climb far, and it would stutter at the next hard one.
	 */
	#startAt(step) {
		this.#at = step;
		this.#best = this.#isLimited ? Math.max(0, step - 1) : 0;
		this.#mayTryAgain = !this.#isLimited;
		this.#proven = Infinity;
		this.#hasClimbed = this.#isTrying = false;
		this.#slow = this.#quick = 0;
		this.#noteRest();
	}

	#noteRest() {
		this.#rested = { at: this.#at, best: this.#best, isLimited: this.#isLimited };
	}

	#remember() {
		if (forGood.get(this.#key) !== String(this.#at)) forGood.set(this.#key, this.#at);
	}
}

/** Counts the frames that a screen shows. */
class Pace {
	#since = 0;
	#last = -Infinity;
	#gaps = [];
	/** How many frames a second there would be if all took as long as most of them did in the last look. */
	usual = 0;

	/** There was a frame. Returns now and then how many there are in a second. */
	tick(now) {
		// The page slept, which says nothing about the screen: with that a slow computer would count as smooth
		if (now - this.#last > ASLEEP) {
			this.#since = now;
			this.#gaps = [];
		} else this.#gaps.push(now - this.#last);
		this.#last = now;
		if (now - this.#since < LOOK_EVERY) return null;
		const gaps = this.#gaps.sort((a, b) => a - b), possible = Math.min(ENOUGH, gaps.length * 1000 / (now - this.#since));
		this.usual = Math.min(ENOUGH, 1000 / gaps[gaps.length >> 1]);
		this.#since = now;
		this.#gaps = [];
		return possible;
	}

	stop() {
		this.#last = -Infinity;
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
