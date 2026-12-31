// The one panel of the page: the field of the search, and under it either what it starts with, such as the layers, or whatever
// was opened instead. Only one thing is there at a time. Escape, the button in front of its name and the browser's Back lead back from it.
import { lead } from './lead.js';
import { settings } from './settings.js';

/** A hand that moved further, or stayed longer, did not click. In pixels and milliseconds. */
const STILL = 6, BRIEF = 500;

const box = document.querySelector('#panel'), start = document.querySelector('#start'), added = document.querySelector('#added');
const head = document.querySelector('#head'), goBack = head.querySelector('button'), field = document.querySelector('#bar input');
const openers = [...box.querySelectorAll('[aria-controls]')];
const openerOf = part => openers.find(button => button.getAttribute('aria-controls') === part?.id);
/** Parts that have no name of their own: the panel shows it above them. */
const names = new Map([[document.querySelector('#around'), say('in-view', 'In view')]]);
let current = null, before = null;
/** What had the focus before something was opened in place of what the panel starts with. */
let origin = null;

export const panel = {
	/** Called with what is open now, or null. */
	listeners: [],

	/** @param from what the way back leads to. Without one it is what the panel starts with */
	open(part, from = null) {
		before = from;
		if (part === current) return;
		const last = document.activeElement, wasInside = box.contains(last);
		if (!current) origin = start.contains(last) ? last : null;
		change(part);
		if (wasInside && !last.offsetParent) goBack.focus();
	},

	back() {
		const from = before, hadFocus = box.contains(document.activeElement);
		if (!from) return this.close();
		before = null;
		change(from);
		if (hadFocus) (from.querySelector('[data-last]') ?? goBack).focus();
	},

	close() {
		before = null;
		if (!current) return;
		const opener = openerOf(current), hadFocus = box.contains(document.activeElement);
		change(null);
		if (hadFocus) (opener?.offsetParent ? opener : origin)?.focus({ preventScroll: true });
	},

	/** Shows the button of a part only while there is something in it. */
	offer(part, isThere) {
		openerOf(part).hidden = !isThere;
		if (!isThere && part === current) this.close();
	},

	/** Adds a part of a module or of the owner, and its button to what the panel starts with. */
	add(name, part) {
		const button = document.createElement('button');
		button.type = 'button';
		button.textContent = name;
		added.append(button);
		added.hidden = false;
		names.set(part, name);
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

	/** Puts something above all else that the panel starts with. */
	putFirst: element => start.prepend(element),
};

function change(part) {
	if (current) current.hidden = true;
	current = part;
	if (part) part.hidden = false;
	start.hidden = part !== null;
	head.hidden = !names.has(part);
	head.querySelector('strong').textContent = names.get(part) ?? '';
	box.classList.toggle('open', part !== null);
	for (const button of openers) button.setAttribute('aria-expanded', button === openerOf(part));
	panel.listeners.forEach(tell => tell(part));
	keepStep();
}

function listen(button) {
	const part = document.getElementById(button.getAttribute('aria-controls'));
	button.onclick = () => (part === current ? panel.close() : panel.open(part));
}

openers.filter(({ tagName }) => tagName === 'BUTTON').forEach(listen);
goBack.onclick = () => panel.back();
document.querySelector('#worlds').addEventListener('click', event => {
	// Not when the world went into a tab of its own
	if (event.defaultPrevented) panel.close();
});

/** The browser's history has a step of ours while something is open, so that Back closes that and stays on the page. */
let hasStep = false, isLeaving = false;

function keepStep() {
	// Every letter could open and close the search. Its field says how to leave it
	const wantsStep = current !== null && current.id !== 'search';
	if (wantsStep === hasStep || isLeaving || window.embedded) return;
	hasStep = wantsStep;
	if (hasStep) {
		// The step below has to say the same, or going back would lead to an old place
		window.view?.writeAddress();
		history.pushState(null, '');
	} else {
		isLeaving = true;
		history.back();
	}
}

addEventListener('popstate', () => {
	if (!hasStep && !isLeaving) return;
	const isOurs = isLeaving;
	hasStep = isLeaving = false;
	// A link to another place on this page comes here too. view.js reads the address after this
	if (location.hash) return panel.close();
	window.view?.writeAddress();
	if (isOurs) keepStep();
	else panel.back();
});

/** The arrow keys go through what is open. */
box.addEventListener('keydown', event => {
	const steps = { ArrowDown: 1, ArrowUp: -1 }[event.key];
	if (!steps || !current) return;
	// Otherwise the map would move too
	event.stopPropagation();
	event.preventDefault();
	const stops = [current.id === 'search' ? field : openerOf(current), ...current.querySelectorAll('button, a, input')].filter(stop => stop?.offsetParent);
	stops[Math.max(0, stops.indexOf(document.activeElement) + steps)]?.focus();
});

addEventListener('keydown', event => {
	if (event.key !== 'Escape') return;
	if (current) panel.back();
	else lead.stop();
});

/** Its button may be left out now, and then nobody should see it. */
settings.onChange(() => {
	const opener = openerOf(current);
	if (opener && getComputedStyle(opener).display === 'none') panel.close();
});

let hand = null;
addEventListener('pointerdown', event => {
	const isClick = event.isPrimary && event.button === 0 && event.target.id === 'c';
	hand = isClick ? { x: event.clientX, y: event.clientY, since: event.timeStamp } : null;
});
addEventListener('pointerup', event => {
	// Names, markers and the land hear of a click first, and say so when it was theirs
	if (!hand || event.defaultPrevented || event.timeStamp - hand.since > BRIEF) return;
	if (Math.hypot(event.clientX - hand.x, event.clientY - hand.y) < STILL) panel.close();
});

/** On a phone the panel stands on the keyboard, not behind it. */
function makeRoom() {
	const { height, offsetTop, scale } = visualViewport;
	const covered = scale === 1 ? Math.max(0, Math.round(innerHeight - height - offsetTop)) : 0;
	document.documentElement.style.setProperty('--keyboard', `${covered}px`);
}
visualViewport.addEventListener('resize', makeRoom);
visualViewport.addEventListener('scroll', makeRoom);
