// The one panel of the page: the field of the search and a row of buttons, and under them whatever is open. Only one thing is
// open at a time, and the same button, Escape or a click on an empty place of the map closes it.
import { lead } from './lead.js';
import { settings } from './settings.js';

/** A hand that moved further, or stayed longer, did not click. In pixels and milliseconds. */
const STILL = 6, BRIEF = 500;

const box = document.querySelector('#panel');
const openers = [...box.querySelectorAll('[aria-controls]')];
const openerOf = part => openers.find(button => button.getAttribute('aria-controls') === part?.id);
let current = null;

export const panel = {
	/** Called with what is open now, or null. */
	listeners: [],

	open(part) {
		if (part !== current) change(part);
	},

	close() {
		if (!current) return;
		const opener = openerOf(current), hadFocus = box.contains(document.activeElement);
		change(null);
		if (hadFocus) opener?.focus();
	},

	/** Shows the button of a part only while there is something in it. */
	offer(part, isThere) {
		openerOf(part).hidden = !isThere;
		if (!isThere && part === current) this.close();
	},

	/** Adds a part of a module, and its button behind the search. */
	add(name, part) {
		const button = document.createElement('button'), before = openerOf(document.querySelector('#worlds'));
		button.type = 'button';
		button.textContent = name;
		before.before(button);
		this.join(button, part);
	},

	/** Adds a part whose button is somewhere on the page already. */
	join(button, part) {
		part.hidden = true;
		box.append(part);
		button.setAttribute('aria-controls', part.id);
		button.setAttribute('aria-expanded', 'false');
		openers.push(button);
		listen(button);
	},
};

function change(part) {
	if (current) current.hidden = true;
	current = part;
	if (part) part.hidden = false;
	box.classList.toggle('open', part !== null);
	for (const button of openers) button.setAttribute('aria-expanded', button === openerOf(part));
	panel.listeners.forEach(tell => tell(part));
}

function listen(button) {
	const part = document.getElementById(button.getAttribute('aria-controls'));
	button.onclick = () => (part === current ? panel.close() : panel.open(part));
}

openers.filter(({ tagName }) => tagName === 'BUTTON').forEach(listen);
document.querySelector('#worlds').addEventListener('click', event => {
	// Not when the world went into a tab of its own
	if (event.defaultPrevented) panel.close();
});

/** The arrow keys go through what is open. */
box.addEventListener('keydown', event => {
	const steps = { ArrowDown: 1, ArrowUp: -1 }[event.key];
	if (!steps || !current) return;
	// Otherwise the map would move too
	event.stopPropagation();
	event.preventDefault();
	const stops = [openerOf(current), ...current.querySelectorAll('button, a, input')].filter(stop => stop?.offsetParent);
	stops[Math.max(0, stops.indexOf(document.activeElement) + steps)]?.focus();
});

addEventListener('keydown', event => {
	if (event.key !== 'Escape') return;
	if (current) panel.close();
	else lead.stop();
});

/** Its button may be hidden now, and then nobody could close it. */
settings.onChange(() => {
	const opener = openerOf(current);
	if (opener && !opener.offsetParent) panel.close();
});

let hand = null;
addEventListener('pointerdown', event => {
	const isClick = event.isPrimary && event.button === 0 && event.target.id === 'c';
	hand = isClick ? { x: event.clientX, y: event.clientY, since: event.timeStamp } : null;
});
addEventListener('pointerup', event => {
	// Names and markers hear of a click first, and say so when it was theirs
	if (!hand || event.defaultPrevented || event.timeStamp - hand.since > BRIEF) return;
	if (Math.hypot(event.clientX - hand.x, event.clientY - hand.y) < STILL) panel.close();
});

/** On a phone the panel and the coordinates stand on the keyboard, not behind it. */
function makeRoom() {
	const { height, offsetTop, scale } = visualViewport;
	const covered = scale === 1 ? Math.max(0, Math.round(innerHeight - height - offsetTop)) : 0;
	document.documentElement.style.setProperty('--keyboard', `${covered}px`);
}
visualViewport.addEventListener('resize', makeRoom);
visualViewport.addEventListener('scroll', makeRoom);
