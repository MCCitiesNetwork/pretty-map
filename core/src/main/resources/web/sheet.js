// On a phone the panel is a sheet at the bottom that can be pulled up and down, and rests at three heights.
import { panel } from './panel.js';

const isPhone = matchMedia('(max-width: 600px)');
/** Low shows the search and who is online, in pixels. The others are shares of the window. */
const LOW = 112, MIDDLE = .46, HIGH = .92;
/** So much stays free above the middle one for the buttons of the map, in pixels. */
const BUTTONS = 210;
/** Where the sheet rests, from low to high. */
const stops = () => [LOW, Math.max(LOW, Math.min(innerHeight * MIDDLE, innerHeight - BUTTONS)), innerHeight * HIGH];
/** A hand that moved further pulls, in pixels. */
const SLIP = 6;
/** The sheet goes on for as long as it would take a flick to come to rest, in milliseconds. */
const FLICK = 220;

const box = document.querySelector('#panel'), grip = document.querySelector('#grip'), field = document.querySelector('#bar input');
let stop = 0, pull = null, hasPulled = false;

/** How high the sheet is, or will be in a moment. 0 where the panel is no sheet. */
export const heightOfSheet = () => (isPhone.matches ? stops()[stop] : 0);

function show(height) {
	document.documentElement.style.setProperty('--sheet', `${Math.round(height)}px`);
}

function goTo(next) {
	stop = next;
	show(stops()[stop]);
	box.dataset.stop = stop;
	grip.setAttribute('aria-expanded', stop > 0);
}

/** What scrolls keeps the finger, unless it is at its top and the finger goes down. */
const scrollerAt = target => target.closest('#start, #around, #card, #search, #worlds, #measure, #panel > *');

box.addEventListener('pointerdown', event => {
	hasPulled = false;
	if (!isPhone.matches || !event.isPrimary || event.target === field) return;
	const scroller = scrollerAt(event.target);
	if (stop === 2 && scroller && scroller.scrollHeight > scroller.clientHeight) return;
	pull = { id: event.pointerId, y: event.clientY, from: stops()[stop], now: null, since: event.timeStamp };
});
addEventListener('pointermove', event => {
	if (event.pointerId !== pull?.id) return;
	const way = pull.y - event.clientY;
	if (pull.now === null && Math.abs(way) < SLIP) return;
	pull.now = Math.min(innerHeight * HIGH, Math.max(LOW, pull.from + way));
	box.classList.add('pulled');
	show(pull.now);
});

function letGo(event) {
	if (event.pointerId !== pull?.id) return;
	const { now, from, since } = pull;
	pull = null;
	box.classList.remove('pulled');
	if (now === null) return;
	hasPulled = true;
	const wanted = now + (now - from) / Math.max(1, event.timeStamp - since) * FLICK, away = stops().map(height => Math.abs(height - wanted));
	goTo(away.indexOf(Math.min(...away)));
}
addEventListener('pointerup', letGo);
addEventListener('pointercancel', letGo);
// A hand that pulled at a button did not press it
box.addEventListener('click', event => {
	if (!hasPulled || !event.detail) return;
	hasPulled = false;
	event.stopPropagation();
	event.preventDefault();
}, true);

// Whoever cannot pull it gets to all three heights as well
grip.onclick = () => goTo((stop + 1) % 3);
field.addEventListener('focus', () => goTo(2));
panel.listeners.push(open => {
	if (open && stop === 0) goTo(1);
	// What fills the window hides the place that somebody has asked for
	else if (open?.id === 'card' && stop === 2) goTo(1);
	else if (!open && document.activeElement !== field) goTo(0);
});
addEventListener('resize', () => goTo(stop));
goTo(0);
