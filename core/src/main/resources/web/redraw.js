// The picture is only drawn when something changed. Whoever changes something says so here. Without changes the page
// falls asleep and does nothing at all.
export const redraw = { isNeeded: true, isStirred: false };

/** The page stays awake a little longer than needed: what moves often stops and goes on. */
const AWAKE_MS = 1000;
let onFrame, onSleep, isRunning = false, awakeUntil = 0;

export function touch() {
	redraw.isNeeded = true;
	wake();
}

/** The picture is a little different, and nothing else goes on: it is drawn once, and the page falls asleep again at once. */
export function touchOnce() {
	redraw.isNeeded = true;
	start();
}

/** Only what moves in front of the city looks different now, and the city itself does not: see `view.moving`. */
export function stir() {
	redraw.isStirred = true;
	wake();
}

/** Something may move soon, without a change of the picture yet. */
export function wake() {
	awakeUntil = performance.now() + AWAKE_MS;
	start();
}

function start() {
	if (isRunning || !onFrame) return;
	isRunning = true;
	requestAnimationFrame(loop);
}

/** From now on calls `frame` for each frame, as long as anything goes on, and `sleep` when nothing does any more. */
export function run(frame, sleep) {
	onFrame = frame;
	onSleep = sleep;
	for (const event of ['pointerdown', 'pointermove', 'pointerup', 'wheel', 'keydown', 'keyup', 'resize']) {
		addEventListener(event, wake, { capture: true, passive: true });
	}
	wake();
}

function loop(now) {
	isRunning = redraw.isNeeded || now < awakeUntil;
	if (isRunning) requestAnimationFrame(loop);
	onFrame(now);
	if (!isRunning) onSleep();
}
