// How light the map is: day, night, or as light as it is in the world now. The server says what time it is there once, and
// again when that jumps, and how fast it goes. In between a clock runs here, and the picture changes only while it gets dark or light. The strip with
// the coordinates also shows the time.
import { forGood } from './keep.js';
import { isLeftOut } from './layers.js';
import { parts } from './parts.js';
import { settings } from './settings.js';

const KEY = 'time-of-day', KINDS = { day: say('day', 'Day'), night: say('night', 'Night'), world: say('world-time', 'World time') };
/** The row of these buttons in the list of layers. No layer of markers can have this id. */
export const TIME = { id: ':time', name: say('world-time', 'World time'), order: Infinity, over: true };
const TICK_MS = 50, DAY = 24_000;
/** However fast or slow time goes, the page looks at its clock no more and no less often than this. Browsers know no longer waits than weeks. */
const SHORTEST = 1000, LONGEST = 3_600_000;
/** From when until when it gets dark, and light again, in ticks as in the game. */
const DUSK = [12_040, 13_670], DAWN = [22_330, 23_960];
/** So many pictures until it is dark. Nobody sees the difference between two. */
const STEPS = 40;

/** The day begins at six in the morning. The clock shows every fifth minute, which is about every four seconds. */
const MORNING = 6, HOUR = 1000, MINUTES = 5, SHOWN = HOUR * MINUTES / 60;

const clock = document.querySelector('#clock'), row = document.createElement('div');
const buttons = Object.entries(KINDS).map(([kind, name]) => {
	const button = document.createElement('button');
	button.type = 'button';
	button.textContent = name;
	button.dataset.kind = kind;
	button.addEventListener('click', () => {
		chosen = kind;
		forGood.set(KEY, kind);
		renew();
	});
	return [kind, button];
});
row.id = 'time';
row.setAttribute('role', 'group');
row.setAttribute('aria-label', say('time-of-day', 'Time of day'));
row.append(...buttons.map(([, button]) => button));

let chosen = forGood.get(KEY), told = null, timer, clockTimer, onChange = () => { };
if (!(chosen in KINDS)) chosen = null;

/** Without lamps, as the owner of the server may want it, there is only the day. */
const hasNight = () => view.about.hasNight !== false;
/** Without the buttons nobody could take back what they chose before. */
const canChoose = () => !isLeftOut(TIME) && !['time-of-day', 'layers'].some(part => view.about.hide?.includes(part));
const kindNow = () => !hasNight() ? 'day' : (canChoose() ? chosen : null) ?? view.about.timeOfDay ?? 'day';
/** One of the two clocks stops while a computer sleeps, and the other one goes back when somebody sets it. */
const sinceTold = () => Math.max(performance.now() - told.at, Date.now() - told.date);
const timeNow = () => (told.time + sinceTold() / TICK_MS * told.speed) % DAY;
/** Calls something after so many ticks, unless time stands still or nobody sees the page. */
const after = (ticks, call) => (told.speed > 0 && !document.hidden
	? setTimeout(call, Math.min(LONGEST, Math.max(SHORTEST, Math.ceil(ticks / told.speed) * TICK_MS))) : undefined);
const passed = (time, [from, to]) => Math.min(1, Math.max(0, (time - from) / (to - from)));

/** From 0 for day to 1 for night. */
export function darkness() {
	const kind = kindNow();
	if (kind !== 'world') return kind === 'night' ? 1 : 0;
	if (!told) return 0;
	const time = timeNow();
	return Math.round((passed(time, DUSK) - passed(time, DAWN)) * STEPS) / STEPS;
}

/** How many ticks it stays as light as it is. */
function ticksLeft(time) {
	const next = [DUSK, DAWN].find(([, to]) => time < to);
	if (!next) return DAY - time;
	const [from, to] = next;
	return time < from ? from - time : (to - from) / STEPS;
}

function renew(isByClock) {
	clearTimeout(timer);
	const kind = kindNow();
	row.hidden = !hasNight();
	for (const [each, button] of buttons) button.setAttribute('aria-pressed', each === kind);
	if (kind === 'world' && told) timer = after(ticksLeft(timeNow()), () => renew(true));
	onChange(isByClock);
}

/** 14:05, or 2:05 PM where the owner wants that. */
function inWords(minutes) {
	const [hour, minute] = [minutes / 60 % 24, minutes % 60].map(part => String(Math.floor(part)).padStart(2, '0'));
	if (view.about.clock !== 12) return `${hour}:${minute}`;
	return new Date(Date.UTC(2000, 0, 1, hour, minute)).toLocaleTimeString(view.about.language ?? 'en', { hour: 'numeric', minute: '2-digit', hour12: true, timeZone: 'UTC' });
}

/** Only its text changes, so the picture is not drawn for it. */
function showClock() {
	clearTimeout(clockTimer);
	clock.hidden = !told || view.about.kind !== 'land';
	if (clock.hidden) return;
	const time = timeNow(), step = Math.floor(time / SHOWN + 1e-6), minutes = step * MINUTES + MORNING * 60;
	clock.textContent = inWords(minutes);
	clockTimer = after((step + 1) * SHOWN - time, showClock);
}

/**
 * What stands in the list of layers. `change` is called whenever it may be darker or lighter than before,
 * with true when only the clock went on.
 */
export function timeRow(change) {
	onChange = change;
	parts.on(':time', {
		hear(news, late) {
			told = { ...news, at: performance.now() - late, date: Date.now() - late };
			showClock();
			renew();
		},
		forget() {
			told = null;
			clearTimeout(timer);
			showClock();
		},
	});
	document.addEventListener('visibilitychange', () => {
		if (document.hidden) return;
		showClock();
		renew(true);
	});
	settings.onChange(() => renew());
	renew();
	return row;
}
